// Downloads everything needed for one book: metadata, the full nested table
// of contents, and every page (cleaned as it arrives to keep memory low).
//
// `api` is an object with three async methods (see api.js for the browser one):
//   html(book, page|null)      -> string   landing page or a reading page
//   pages(book, from, to)      -> [{id, nass, part, pageNum, title, nextId} | {id, missing}]
//   toc(book, [ids])           -> {id: "<ul>…</ul>"}

import { cleanPage, normalizeTitle } from './clean.js';
import { PAGE_ORDER_FIXES, applyPageOrderFix } from './fixes.js';

const BATCH = 40; // pages (or TOC nodes) per API call
const PARALLEL = 2; // API calls in flight

const tag = (el) => (el.localName || el.nodeName || '').toLowerCase();
const text = (el) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

function checkAbort(signal) {
  if (signal?.aborted) throw new DOMException('Aborted', 'AbortError');
}

async function pool(items, limit, fn) {
  let next = 0;
  const worker = async () => {
    while (next < items.length) {
      const i = next++;
      await fn(items[i], i);
    }
  };
  await Promise.all(Array.from({ length: Math.min(limit, items.length) }, worker));
}

/** Parse a TOC <ul>: [{title, pageId, expandId, children}] (children null = not loaded yet). */
export function parseTocList(ul) {
  const items = [];
  for (const li of ul.children) {
    if (tag(li) !== 'li') continue;
    let expandId = null;
    let title = null;
    let pageId = null;
    let childUl = null;
    for (const ch of li.children) {
      const t = tag(ch);
      if (t === 'a') {
        const cls = ` ${ch.getAttribute('class') ?? ''} `;
        if (cls.includes(' exp_bu ')) {
          expandId = ch.getAttribute('data-id');
        } else if (title === null) {
          const m = /\/book\/\d+\/(\d+)/.exec(ch.getAttribute('href') ?? '');
          if (m) {
            pageId = Number(m[1]);
            title = text(ch);
          }
        }
      } else if (t === 'ul') {
        childUl = ch;
      }
    }
    if (pageId == null || !title) continue;
    if (!/^\d+$/.test(expandId ?? '')) expandId = null;
    const loaded = childUl ? parseTocList(childUl) : null;
    items.push({ title, pageId, expandId, children: loaded ?? (expandId ? null : []) });
  }
  return items;
}

/** Lines of the "book card" block: text split on <br>. */
function cardLines(el) {
  const lines = [];
  let cur = '';
  const walk = (node) => {
    for (const ch of node.childNodes) {
      if (ch.nodeType === 3) cur += ch.nodeValue;
      else if (ch.nodeType === 1) {
        if (tag(ch) === 'br') {
          lines.push(cur);
          cur = '';
        } else walk(ch);
      }
    }
  };
  if (el) walk(el);
  lines.push(cur);
  return lines.map((l) => l.replace(/\s+/g, ' ').trim()).filter(Boolean);
}

export function parseLanding(doc, bookId) {
  const h1 = text(doc.querySelector('h1'));
  const cardEl = doc.querySelector('.nass h3')?.nextElementSibling ?? null;
  const card = cardEl && tag(cardEl) === 'div' ? cardLines(cardEl) : [];
  const field = (label) => {
    const line = card.find((l) => l.startsWith(label + ':'));
    return line ? line.slice(label.length + 1).trim() : '';
  };
  const authorLink = [...doc.querySelectorAll('a')].find((a) =>
    /\/author\/\d+/.test(a.getAttribute('href') ?? ''),
  );
  const title = field('الكتاب') || h1.replace(/^كتاب\s+/, '') || `كتاب ${bookId}`;
  const shortAuthor = text(authorLink);
  const tocUl = doc.querySelector('.betaka-index ul');
  return {
    meta: {
      id: bookId,
      title,
      author: field('المؤلف') || shortAuthor,
      shortAuthor,
      publisher: field('الناشر'),
      card,
      url: `https://shamela.ws/book/${bookId}`,
    },
    toc: tocUl ? parseTocList(tocUl) : [],
  };
}

/** First and last page ids, read from the «<<» and «>>» buttons of a reading page. */
export function parsePageRange(doc) {
  const idOf = (label) => {
    const a = [...doc.querySelectorAll('a')].find((el) => text(el) === label);
    const m = /\/book\/\d+\/(\d+)/.exec(a?.getAttribute('href') ?? '');
    return m ? Number(m[1]) : null;
  };
  return { first: idOf('<<'), last: idOf('>>') };
}

async function expandToc(toc, bookId, { api, parseHtml, signal, onProgress }) {
  let pending = [];
  const collect = (nodes) => {
    for (const n of nodes) {
      if (n.children === null) pending.push(n);
      else collect(n.children);
    }
  };
  collect(toc);
  let done = 0;
  let total = pending.length;
  while (pending.length) {
    const level = pending;
    pending = [];
    const batches = [];
    for (let i = 0; i < level.length; i += BATCH) batches.push(level.slice(i, i + BATCH));
    await pool(batches, PARALLEL, async (batch) => {
      checkAbort(signal);
      const res = await api.toc(bookId, batch.map((n) => n.expandId), signal);
      for (const node of batch) {
        const html = res[node.expandId] ?? '';
        const doc = parseHtml(`<!DOCTYPE html><html><body><div id="root">${html}</div></body></html>`);
        const ul = doc.querySelector('#root > ul') ?? doc.querySelector('#root ul');
        node.children = ul ? parseTocList(ul) : [];
        collect(node.children);
      }
      done += batch.length;
      total = done + pending.length;
      onProgress?.({ phase: 'toc', done, total: Math.max(total, done) });
    });
  }
}

/** Map of pageId -> Set of normalized TOC titles pointing at it. */
function tocTitlesByPage(toc) {
  const map = new Map();
  const walk = (nodes) => {
    for (const n of nodes) {
      const norm = normalizeTitle(n.title);
      if (norm) {
        if (!map.has(n.pageId)) map.set(n.pageId, new Set());
        map.get(n.pageId).add(norm);
      }
      walk(n.children ?? []);
    }
  };
  walk(toc);
  return map;
}

/** Reading order: follow shamela's nextId chain when it is complete, else sort by id. */
function orderPages(byId) {
  const sorted = [...byId.values()].sort((a, b) => a.id - b.id);
  if (!sorted.length) return sorted;
  const chain = [];
  const seen = new Set();
  let cur = sorted[0];
  while (cur && !seen.has(cur.id)) {
    chain.push(cur);
    seen.add(cur.id);
    cur = cur.nextId == null ? null : byId.get(cur.nextId);
  }
  return chain.length === sorted.length ? chain : sorted;
}

/**
 * Load a whole book.
 * Returns { meta, toc, pages } with pages = [{id, part, pageNum, blocks, notes}] in reading order.
 * onProgress({phase: 'info'|'toc'|'pages', done, total})
 */
export async function loadBook(bookId, { api, parseHtml, signal, onProgress } = {}) {
  onProgress?.({ phase: 'info', done: 0, total: 1 });
  const { meta, toc } = parseLanding(parseHtml(await api.html(bookId, null, signal)), bookId);
  checkAbort(signal);

  await expandToc(toc, bookId, { api, parseHtml, signal, onProgress });
  const titles = tocTitlesByPage(toc);

  // Page id range. Without it (unexpected markup), walk forward until the last page.
  let range = { first: null, last: null };
  try {
    const firstGuess = toc[0]?.pageId ?? 1;
    range = parsePageRange(parseHtml(await api.html(bookId, firstGuess, signal)));
  } catch (e) {
    if (e?.name === 'AbortError') throw e;
  }
  checkAbort(signal);

  const byId = new Map();
  const accept = (raw) => {
    let sawEnd = false;
    for (const p of raw) {
      if (p.missing) continue;
      const { blocks, notes } = cleanPage(p.nass, { parseHtml, tocTitles: titles.get(p.id) });
      byId.set(p.id, { id: p.id, part: p.part, pageNum: p.pageNum, nextId: p.nextId, blocks, notes });
      if (p.nextId == null) sawEnd = true;
    }
    return sawEnd;
  };

  const first = range.first ?? 1;
  if (range.last != null && range.last >= first) {
    const total = range.last - first + 1;
    const batches = [];
    for (let from = first; from <= range.last; from += BATCH) {
      batches.push([from, Math.min(from + BATCH - 1, range.last)]);
    }
    let done = 0;
    onProgress?.({ phase: 'pages', done, total });
    await pool(batches, PARALLEL, async ([from, to]) => {
      checkAbort(signal);
      accept(await api.pages(bookId, from, to, signal));
      done += to - from + 1;
      onProgress?.({ phase: 'pages', done, total });
    });
  } else {
    let emptyRuns = 0;
    for (let from = first; emptyRuns < 3; from += BATCH) {
      checkAbort(signal);
      const before = byId.size;
      const ended = accept(await api.pages(bookId, from, from + BATCH - 1, signal));
      onProgress?.({ phase: 'pages', done: byId.size, total: 0 });
      if (ended) break;
      emptyRuns = byId.size === before ? emptyRuns + 1 : 0;
    }
  }

  const pages = orderPages(byId).map(({ nextId, ...page }) => page);
  if (!pages.length) throw new Error('NO_PAGES');
  applyPageOrderFix(pages, PAGE_ORDER_FIXES[bookId]);
  return { meta, toc, pages };
}
