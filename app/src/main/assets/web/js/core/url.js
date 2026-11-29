/**
 * Extract the numeric book id from a shamela.ws URL or a bare number.
 * Accepts e.g. "https://shamela.ws/book/1681", ".../book/1681/100#p1", "1681".
 * Returns null when no id can be found.
 */
export function parseBookId(input) {
  const s = String(input ?? '').trim();
  if (/^\d{1,9}$/.test(s)) return Number(s);
  const m = /shamela\.ws\/(?:index\.php\/)?book\/(\d{1,9})(?![\d])/i.exec(s);
  return m ? Number(m[1]) : null;
}
