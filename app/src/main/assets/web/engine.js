// Headless conversion engine for the Android app. Runs inside a WebView owned by
// ConversionService and drives the web app's core modules (copied unchanged into
// js/) the same way public/js/app.js does. Results and progress go to Kotlin
// through window.AndroidBridge (see EngineBridge.kt).

import { httpApi } from './js/core/api.js';
import { loadBook, parseLanding } from './js/core/fetchBook.js';
import { buildEpubs, countVolumes } from './js/core/epub.js';
import { makeCover } from './js/cover.js';
import { openCache } from './js/cache.js';

const bridge = window.AndroidBridge;
const api = httpApi(''); // same origin: /api/* is answered natively by ShamelaProxy
const domParser = new DOMParser();
const parseHtml = (html) => domParser.parseFromString(html, 'text/html');
const cachePromise = openCache(); // null when IndexedDB is unavailable

const CHUNK = 512 * 1024; // bytes per bridge call (base64 grows it by a third)

let controller = null;
let loaded = null; // { id, book, source } — the last book downloaded, kept for re-conversion

/** Base64 without blowing the call stack on large arrays. */
function toBase64(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i += 0x8000) {
    bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  }
  return btoa(bin);
}

function errorCode(e) {
  if (e?.name === 'AbortError') return 'aborted';
  if (e?.status === 404) return 'not_found';
  if (e?.message === 'NO_PAGES') return 'no_pages';
  if (e?.status === 0) return 'offline';
  if (e?.status === 502) return 'unreachable';
  return 'other';
}

/** Tell the app the book's title as soon as its landing page arrives, long before the book is done. */
function announceTitle(inner) {
  return {
    ...inner,
    async html(book, page, signal) {
      const html = await inner.html(book, page, signal);
      if (page == null) {
        try {
          bridge.onTitle(parseLanding(parseHtml(html), book).meta.title ?? '');
        } catch {
          // only for display: loadBook reports real problems
        }
      }
      return html;
    },
  };
}

async function clearBook(bookId) {
  if (loaded?.id === bookId) loaded = null;
  const cache = await cachePromise;
  await cache?.clearBook(bookId);
}

async function getBook(bookId, signal) {
  if (loaded?.id === bookId) return { ...loaded, source: loaded.source === 'network' ? 'memory' : loaded.source };
  loaded = null;
  const cache = await cachePromise;
  const wrapped = cache?.wrap(api);
  await cache?.touch(bookId);
  const book = await loadBook(bookId, {
    api: announceTitle(wrapped?.api ?? api),
    parseHtml,
    signal,
    onProgress: ({ phase, done, total }) => bridge.onProgress(phase, done ?? 0, total ?? 0),
  });
  const { hits = 0, misses = 0 } = wrapped?.stats ?? {};
  loaded = { id: bookId, book, source: !hits ? 'network' : misses ? 'resumed' : 'saved' };
  return loaded;
}

/** `fresh`: forget the saved copy of the book first, so that it is downloaded again. */
async function convert(bookId, opts, fresh) {
  if (controller) {
    bridge.onError('busy', 'a conversion is already running');
    return;
  }
  controller = new AbortController(); // before anything slow, so that a cancel is never missed
  try {
    if (fresh) await clearBook(bookId);
    if (controller.signal.aborted) throw new DOMException('Aborted', 'AbortError');
    const { book, source } = await getBook(bookId, controller.signal);
    bridge.onProgress('build', 0, 0);
    await new Promise((r) => setTimeout(r, 0));
    const files = buildEpubs(book, {
      pageMarkers: !!opts.pageMarkers,
      noTashkeel: !!opts.noTashkeel,
      splitVolumes: !!opts.splitVolumes,
      breakAfterNotes: !!opts.breakAfterNotes,
      makeCover,
    });
    if (controller.signal.aborted) throw new DOMException('Aborted', 'AbortError');
    bridge.onMeta(JSON.stringify({
      id: bookId,
      title: book.meta.title ?? '',
      author: book.meta.author ?? '',
      shortAuthor: book.meta.shortAuthor ?? '',
      source,
      volumes: countVolumes(book.pages),
    }));
    for (const f of files) {
      bridge.onFileBegin(f.filename, f.label ?? '', f.pages ?? 0, f.bytes.length);
      for (let i = 0; i < f.bytes.length; i += CHUNK) {
        bridge.onFileChunk(toBase64(f.bytes.subarray(i, i + CHUNK)));
      }
      if (f.cover) bridge.onCover(toBase64(f.cover));
      bridge.onFileEnd();
    }
    bridge.onDone(files.length);
  } catch (e) {
    console.error(e);
    bridge.onError(errorCode(e), String(e?.message ?? e));
  } finally {
    controller = null;
  }
}

window.engine = {
  convert: (bookId, opts, fresh) => { convert(bookId, opts ?? {}, !!fresh); },
  cancel: () => controller?.abort(),
};

bridge.onReady();
