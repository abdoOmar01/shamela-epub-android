// Remembers downloaded books in the browser (IndexedDB), so that a failed or
// interrupted download resumes where it stopped and converting the same book
// again needs no network. Raw API responses are stored, not the cleaned text,
// so improvements to the converter apply to remembered books too.

const DB_NAME = 'shamela-epub';
const DB_VERSION = 1;
const MAX_BOOKS = 5;
const MAX_AGE_MS = 30 * 24 * 60 * 60 * 1000;

const done = (req) =>
  new Promise((resolve, reject) => {
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });

const finished = (tx) =>
  new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = tx.onabort = () => reject(tx.error);
  });

function openDb() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      db.createObjectStore('responses', { keyPath: 'key' }).createIndex('book', 'book');
      db.createObjectStore('books', { keyPath: 'id' });
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
    req.onblocked = () => reject(new Error('blocked'));
  });
}

/**
 * Open the cache. Resolves to null when IndexedDB is unavailable (e.g. some
 * private-browsing modes) — the app then simply works without it.
 */
export async function openCache() {
  let db;
  try {
    db = await openDb();
  } catch {
    return null;
  }

  async function clearBook(book) {
    const tx = db.transaction(['responses', 'books'], 'readwrite');
    const index = tx.objectStore('responses').index('book');
    const keys = await done(index.getAllKeys(IDBKeyRange.only(book)));
    for (const key of keys) tx.objectStore('responses').delete(key);
    tx.objectStore('books').delete(book);
    await finished(tx);
  }

  /** Mark a book as used now, then drop old and least-recently-used books. */
  async function touch(book) {
    const now = Date.now();
    const tx = db.transaction('books', 'readwrite');
    tx.objectStore('books').put({ id: book, used: now });
    const all = await done(tx.objectStore('books').getAll());
    await finished(tx);
    const sorted = all.filter((b) => b.id !== book).sort((a, b) => b.used - a.used);
    const stale = sorted.filter((b, i) => i >= MAX_BOOKS - 1 || now - b.used > MAX_AGE_MS);
    for (const b of stale) await clearBook(b.id);
  }

  async function get(key) {
    const row = await done(db.transaction('responses').objectStore('responses').get(key));
    return row?.value;
  }

  async function put(book, key, value) {
    const tx = db.transaction('responses', 'readwrite');
    tx.objectStore('responses').put({ key, book, value });
    await finished(tx);
  }

  /**
   * Wrap an API client (see core/api.js). Returns { api, stats } where stats counts
   * how many calls were answered from the cache (hits) and from the network (misses).
   */
  function wrap(api) {
    const stats = { hits: 0, misses: 0 };
    const through = async (book, key, fetcher) => {
      try {
        const hit = await get(key);
        if (hit !== undefined) {
          stats.hits++;
          return hit;
        }
      } catch {
        // unreadable cache entry: fall through to the network
      }
      const value = await fetcher();
      stats.misses++;
      put(book, key, value).catch(() => {}); // storage full or blocked: carry on uncached
      return value;
    };
    return {
      stats,
      api: {
        html: (book, page, signal) =>
          through(book, `${book}:html:${page ?? ''}`, () => api.html(book, page, signal)),
        pages: (book, from, to, signal) =>
          through(book, `${book}:pages:${from}-${to}`, () => api.pages(book, from, to, signal)),
        toc: (book, ids, signal) =>
          through(book, `${book}:toc:${ids.join(',')}`, () => api.toc(book, ids, signal)),
      },
    };
  }

  return {
    wrap,
    clearBook: (book) => clearBook(book).catch(() => {}),
    touch: (book) => touch(book).catch(() => {}),
  };
}
