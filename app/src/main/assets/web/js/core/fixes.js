// Corrections for books whose pages are out of order on shamela.ws itself
// (the site shows them in the same wrong order). The converter otherwise keeps
// the site's order exactly.
//
// Each entry is a list of runs; a run lists page ids in their correct reading
// order. The pages are rearranged within the slots they already occupy, and the
// printed page numbers stay with the slots, because shamela numbers pages by
// position — so the numbers still count upwards after the fix.
export const PAGE_ORDER_FIXES = {
  // القول المفيد على كتاب التوحيد: ids 2–4 belong after id 7. Each join reads on
  // mid-sentence: 1→5 «…من الخلل. | ولما ظهرت طبعته الأولى», 7→2 «ملك محدود لا | يشمل إلا
  // شيئا يسيرا», 4→8 «فإن سيطر | أحدهما على الآخر».
  7339: [[1, 5, 6, 7, 2, 3, 4, 8]],
};

/** Reorder `pages` (in place) according to the runs for one book. Unknown ids leave a run untouched. */
export function applyPageOrderFix(pages, runs) {
  for (const run of runs ?? []) {
    const from = run.map((id) => pages.findIndex((p) => p.id === id));
    if (from.includes(-1) || new Set(from).size !== run.length) continue;
    const slots = [...from].sort((a, b) => a - b);
    const labels = slots.map((i) => ({ part: pages[i].part, pageNum: pages[i].pageNum }));
    const moved = from.map((i) => pages[i]);
    slots.forEach((slot, k) => {
      pages[slot] = { ...moved[k], ...labels[k] };
    });
  }
  return pages;
}
