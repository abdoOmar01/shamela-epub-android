// Browser-side client for the /api/* proxy, with retries for flaky networks.

export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

const sleep = (ms, signal) =>
  new Promise((resolve, reject) => {
    const t = setTimeout(resolve, ms);
    signal?.addEventListener('abort', () => {
      clearTimeout(t);
      reject(new DOMException('Aborted', 'AbortError'));
    }, { once: true });
  });

export function httpApi(base = '') {
  async function get(path, signal) {
    let lastErr;
    for (let attempt = 0; attempt < 4; attempt++) {
      if (attempt) await sleep(500 * 2 ** attempt, signal);
      let res;
      try {
        res = await fetch(base + path, { signal });
      } catch (e) {
        if (e?.name === 'AbortError') throw e;
        lastErr = new ApiError(0, e.message);
        continue;
      }
      if (res.ok) return res;
      let message = `HTTP ${res.status}`;
      try {
        message = (await res.json()).error ?? message;
      } catch {}
      lastErr = new ApiError(res.status, message);
      if (res.status < 500 && res.status !== 429) break; // our fault or not found: don't retry
    }
    throw lastErr;
  }

  return {
    async html(book, page, signal) {
      const q = page == null ? `book=${book}` : `book=${book}&page=${page}`;
      return (await get(`/api/html?${q}`, signal)).text();
    },
    async pages(book, from, to, signal) {
      return (await (await get(`/api/pages?book=${book}&from=${from}&to=${to}`, signal)).json()).pages;
    },
    async toc(book, ids, signal) {
      return (await (await get(`/api/toc?book=${book}&ids=${ids.join(',')}`, signal)).json()).children;
    },
  };
}
