// Groups pages into EPUB spine files. Kindle re-lays-out a whole spine file at
// a time, so files must be neither huge (slow page turns) nor one-per-page
// (thousands of files). Sizes are in characters; Arabic text is ~2 bytes/char.

export const MIN_CHARS = 20_000; // don't break at a heading before the file has this much
export const MAX_CHARS = 60_000; // always break before exceeding this (~120 KB)

export function pageSize(page) {
  let n = 0;
  for (const b of page.blocks) n += b.x.length + 8;
  for (const x of page.notes) n += x.length + 8;
  return n + 40;
}

/**
 * pages    ordered array of cleaned pages
 * isBreak  (page) => true when a new file may start at this page (a TOC entry starts here)
 * Returns an array of chunks, each an array of consecutive pages.
 */
export function chunkPages(pages, isBreak, { minChars = MIN_CHARS, maxChars = MAX_CHARS } = {}) {
  const chunks = [];
  let current = [];
  let size = 0;
  for (const page of pages) {
    const s = pageSize(page);
    if (current.length && (size + s > maxChars || (size >= minChars && isBreak(page)))) {
      chunks.push(current);
      current = [];
      size = 0;
    }
    current.push(page);
    size += s;
  }
  if (current.length) chunks.push(current);
  return chunks;
}
