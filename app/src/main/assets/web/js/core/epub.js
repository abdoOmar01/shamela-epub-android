// Builds EPUB 3 files (with an NCX for older Kindle converters) from a loaded
// book. Everything here is tuned for fast page turns on e-ink:
//   - text split into mid-sized spine files (see chunk.js)
//   - no embedded fonts, a tiny stylesheet, no links in the body
//   - correct Arabic / right-to-left metadata so the reader's Arabic engine is used

import { zipSync, strToU8 } from '../vendor/fflate.js';
import { escapeXml, normalizeTitle, stripTashkeel } from './clean.js';
import { chunkPages, pageSize } from './chunk.js';

const CSS = `h1, h2, h3 { text-align: center; }
h1 { font-size: 1.4em; }
h2 { font-size: 1.25em; }
h3 { font-size: 1.1em; }
p { margin: 0 0 0.6em 0; }
.fn { border-top: 1px solid #888; margin: 0.8em 0 0.4em 0; padding-top: 0.3em; font-size: 0.85em; }
.pg { text-align: center; font-size: 0.8em; color: #666; margin: 0.4em 0 1em 0; }
.card p { text-align: center; }
.brk { page-break-before: always; }
.end { page-break-after: always; }
`;

// A section starts on a new page when it is at least this long (characters, see chunk.js).
// Top-level entries qualify sooner; short sections (a two-line «باب») never take a page of their own.
const BREAK_MIN_TOP = 1500;
const BREAK_MIN_NESTED = 4000;
const BASMALA = normalizeTitle('بسم الله الرحمن الرحيم');

const AR_DIGITS = '٠١٢٣٤٥٦٧٨٩';
const arDigits = (v) => String(v).replace(/\d/g, (d) => AR_DIGITS[d]);

const xhtml = (title, body) => `<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="ar" lang="ar" dir="rtl">
<head><meta charset="utf-8"/><title>${escapeXml(title)}</title><link rel="stylesheet" type="text/css" href="style.css"/></head>
<body>
${body}</body>
</html>
`;

export function safeFilename(name) {
  return (
    String(name)
      .replace(/[\\/:*?"<>|\u0000-\u001F]/g, ' ')
      .replace(/\s+/g, ' ')
      .trim()
      .slice(0, 120) || 'book'
  );
}

/**
 * Split pages into volumes by their `part` value. Leading pages without a part
 * (introductions) join the volume that follows them.
 */
export function splitVolumes(pages) {
  const groups = [];
  for (const page of pages) {
    const part = volumeOf(page);
    const last = groups[groups.length - 1];
    if (last && (part === last.part || !part || !last.part)) {
      last.pages.push(page);
      if (!last.part) last.part = part;
    } else {
      groups.push({ part, pages: [page] });
    }
  }
  return groups;
}

/** Volume number of a page, or '' for front matter (shamela labels it e.g. "المقدمة") and single-volume books. */
const volumeOf = (page) => (/^\d+$/.test(page.part ?? '') ? page.part : '');

export function countVolumes(pages) {
  return new Set(pages.map(volumeOf).filter(Boolean)).size;
}

/** Build one EPUB from a list of pages and the (whole-book) TOC. Returns { bytes, cover }. */
function buildOne({ meta, toc, pages, title, label, identifier, options }) {
  const { pageMarkers = true, noTashkeel = false, breakAfterNotes = false, makeCover = null } = options;
  const tx = noTashkeel ? stripTashkeel : (s) => s;

  // --- Resolve every TOC entry to an anchor inside these pages -------------
  const pageById = new Map(pages.map((p) => [p.id, p]));
  const ids = new Map(); // block -> element id
  const levels = new Map(); // block -> heading level (2 | 3)
  const pageAnchor = new Map(); // page -> id used when the page has no text block
  const tocPages = new Set(); // pages where a TOC entry starts (chunk break candidates)
  const pageTitle = new Map(); // page -> first TOC title starting there
  const sections = []; // resolved TOC entries in reading order: {page, depth, start: block | null}
  let counter = 0;

  const resolve = (node, depth) => {
    const page = pageById.get(node.pageId);
    if (!page) return null;
    const section = { page, depth, start: null };
    sections.push(section);
    tocPages.add(page);
    if (!pageTitle.has(page)) pageTitle.set(page, node.title);
    const norm = normalizeTitle(node.title);
    let block =
      page.blocks.find((b) => b.h && b.norm === norm && !levels.has(b)) ??
      // shortened TOC title: matches the page's opening heading by prefix (see clean.js)
      (norm.length >= 3 && page.blocks[0]?.h && !levels.has(page.blocks[0]) && page.blocks[0].norm.startsWith(norm)
        ? page.blocks[0]
        : undefined);
    if (block) {
      levels.set(block, depth === 0 ? 2 : 3);
      section.start = block;
    } else {
      block = page.blocks[0];
      // No heading of its own. A page that opens with the basmala is still a safe place for
      // a page break; any other first line may be the tail of the previous page's sentence.
      if (block && (block.x === '﷽' || block.norm === BASMALA)) section.start = block;
    }
    if (!block) {
      if (!pageAnchor.has(page)) pageAnchor.set(page, `p${page.id}`);
      return { page, id: pageAnchor.get(page) };
    }
    if (!ids.has(block)) ids.set(block, `t${++counter}`);
    return { page, id: ids.get(block) };
  };

  // Tree of {title, target, children}, dropping entries that fall outside these pages.
  const buildTree = (nodes, depth) => {
    const out = [];
    for (const node of nodes) {
      const target = resolve(node, depth);
      const children = buildTree(node.children ?? [], depth + 1);
      if (target) out.push({ title: node.title, target, children });
      else if (children.length) out.push({ title: node.title, target: children[0].target, children });
    }
    return out;
  };
  const tree = buildTree(toc, 0);

  // --- Spine files ---------------------------------------------------------
  const chunks = chunkPages(pages, (p) => tocPages.has(p));
  const indexOf = new Map(pages.map((p, i) => [p, i]));

  // Headings that start a new page: sections long enough to be a chapter. A section runs
  // to the next TOC entry of the same or a higher level (measured in whole pages).
  const before = [0]; // before[i] = characters in pages[0..i)
  for (const p of pages) before.push(before[before.length - 1] + pageSize(p));
  const breakBefore = new Set();
  sections.forEach((s, i) => {
    if (!s.start) return; // the section begins mid-page with no line of its own
    let end = pages.length;
    for (let j = i + 1; j < sections.length; j++) {
      if (sections[j].depth <= s.depth) {
        end = indexOf.get(sections[j].page);
        break;
      }
    }
    const size = before[Math.max(end, indexOf.get(s.page))] - before[indexOf.get(s.page)];
    if (size >= (s.depth === 0 ? BREAK_MIN_TOP : BREAK_MIN_NESTED)) breakBefore.add(s.start);
  });

  const fileOfPage = new Map();
  const files = {};
  const chunkNames = [];

  chunks.forEach((chunk, i) => {
    const name = `c${String(i + 1).padStart(4, '0')}.xhtml`;
    chunkNames.push(name);
    let body = '';
    let chunkTitle = '';
    let fresh = true; // nothing but headings since the top of a page: a break here would be wasted
    chunk.forEach((page, pageIdx) => {
      fileOfPage.set(page, name);
      chunkTitle ||= pageTitle.get(page) ?? '';
      if (pageAnchor.has(page)) body += `<p id="${pageAnchor.get(page)}"></p>\n`;
      for (const b of page.blocks) {
        const id = ids.has(b) ? ` id="${ids.get(b)}"` : '';
        const lvl = levels.get(b) ?? (b.h ? 3 : 0);
        const opens = breakBefore.has(b);
        const brk = opens && !fresh ? ' class="brk"' : '';
        if (lvl) {
          body += `<h${lvl}${id}${brk}>${tx(b.x)}</h${lvl}>\n`;
          fresh = true;
        } else {
          body += `<p${id}${brk}>${tx(b.x)}</p>\n`;
          fresh = opens; // a chapter's opening line keeps its first heading on the same page
        }
      }
      // shamela often splits one printed page into several segments; mark it once, at its end.
      const next = pages[indexOf.get(page) + 1];
      const endsPrintedPage = !next || next.pageNum !== page.pageNum || next.part !== page.part;
      const marker = pageMarkers && page.pageNum != null && endsPrintedPage;
      // Optional: the next printed page starts on a new screen once this one's footnotes end.
      const end = breakAfterNotes && page.notes.length && pageIdx < chunk.length - 1 ? ' end' : '';
      if (page.notes.length) {
        const cls = marker ? 'fn' : `fn${end}`;
        body += `<div class="${cls}">${page.notes.map((x) => `<p>${tx(x)}</p>`).join('')}</div>\n`;
        fresh = false;
      }
      if (marker) {
        const num = `ص ${arDigits(page.pageNum)}`;
        const label = !page.part ? num : /^\d+$/.test(page.part) ? `ج ${arDigits(page.part)} / ${num}` : `${page.part} / ${num}`;
        body += `<p class="pg${end}">[${label}]</p>\n`;
        fresh = false;
      }
      if (end) fresh = true;
    });
    files[name] = xhtml(chunkTitle || title, body);
  });

  // --- Title page ----------------------------------------------------------
  const cardHtml = (meta.card.length ? meta.card : [title, meta.author].filter(Boolean))
    .map((l) => `<p>${escapeXml(l)}</p>`)
    .join('\n');
  const titlePage = xhtml(
    title,
    `<h1>${escapeXml(title)}</h1>\n<div class="card">\n${cardHtml}\n<p>المصدر: المكتبة الشاملة — ${escapeXml(meta.url)}</p>\n</div>\n`,
  );

  // --- Navigation ----------------------------------------------------------
  const href = (t) => `${fileOfPage.get(t.page)}#${t.id}`;
  const navList = (nodes) =>
    `<ol>${nodes
      .map(
        (n) =>
          `<li><a href="${href(n.target)}">${escapeXml(n.title)}</a>${
            n.children.length ? navList(n.children) : ''
          }</li>`,
      )
      .join('\n')}</ol>`;
  const nav = xhtml(
    title,
    `<nav epub:type="toc" id="toc"><h1>الفهرس</h1>\n<ol><li><a href="title.xhtml">بطاقة الكتاب</a></li>\n${
      tree.length ? navList(tree).slice(4, -5) : ''
    }</ol></nav>\n`,
  );

  let playOrder = 1;
  let maxDepth = 1;
  const ncxPoints = (nodes, depth) => {
    maxDepth = Math.max(maxDepth, depth);
    return nodes
      .map((n) => {
        const order = ++playOrder;
        return `<navPoint id="n${order}" playOrder="${order}"><navLabel><text>${escapeXml(
          n.title,
        )}</text></navLabel><content src="${href(n.target)}"/>${ncxPoints(n.children, depth + 1)}</navPoint>`;
      })
      .join('\n');
  };
  const points = ncxPoints(tree, 1);
  const ncx = `<?xml version="1.0" encoding="utf-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1" xml:lang="ar">
<head><meta name="dtb:uid" content="${escapeXml(identifier)}"/><meta name="dtb:depth" content="${maxDepth}"/><meta name="dtb:totalPageCount" content="0"/><meta name="dtb:maxPageNumber" content="0"/></head>
<docTitle><text>${escapeXml(title)}</text></docTitle>
<navMap>
<navPoint id="n1" playOrder="1"><navLabel><text>بطاقة الكتاب</text></navLabel><content src="title.xhtml"/></navPoint>
${points}
</navMap>
</ncx>
`;

  // --- Package -------------------------------------------------------------
  // Cover image only (no cover page in the spine: readers show the cover themselves).
  let cover = null;
  try {
    cover = makeCover?.({ title: meta.title, author: meta.shortAuthor || meta.author, label }) ?? null;
  } catch {
    cover = null; // a book without a cover is better than no book
  }
  const modified = new Date().toISOString().replace(/\.\d+Z$/, 'Z');
  const opf = `<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid" xml:lang="ar" dir="rtl">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:identifier id="bookid">${escapeXml(identifier)}</dc:identifier>
<dc:title>${escapeXml(title)}</dc:title>
<dc:language>ar</dc:language>
${meta.author ? `<dc:creator>${escapeXml(meta.author)}</dc:creator>\n` : ''}${
    meta.publisher ? `<dc:publisher>${escapeXml(meta.publisher)}</dc:publisher>\n` : ''
  }<dc:source>${escapeXml(meta.url)}</dc:source>
<meta property="dcterms:modified">${modified}</meta>
${cover ? '<meta name="cover" content="cover-img"/>\n' : ''}</metadata>
<manifest>
${cover ? '<item id="cover-img" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/>\n' : ''}<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
<item id="css" href="style.css" media-type="text/css"/>
<item id="title" href="title.xhtml" media-type="application/xhtml+xml"/>
${chunkNames
  .map((n) => `<item id="${n.slice(0, -6)}" href="${n}" media-type="application/xhtml+xml"/>`)
  .join('\n')}
</manifest>
<spine toc="ncx" page-progression-direction="rtl">
<itemref idref="title"/>
${chunkNames.map((n) => `<itemref idref="${n.slice(0, -6)}"/>`).join('\n')}
</spine>
</package>
`;

  const container = `<?xml version="1.0" encoding="utf-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
</container>
`;

  // `mimetype` must be the first entry and stored uncompressed.
  const zip = {
    mimetype: [strToU8('application/epub+zip'), { level: 0 }],
    'META-INF/container.xml': strToU8(container),
    'OEBPS/content.opf': strToU8(opf),
    'OEBPS/nav.xhtml': strToU8(nav),
    'OEBPS/toc.ncx': strToU8(ncx),
    'OEBPS/style.css': strToU8(CSS),
    'OEBPS/title.xhtml': strToU8(titlePage),
  };
  if (cover) zip['OEBPS/cover.jpg'] = [cover, { level: 0 }];
  for (const name of chunkNames) zip[`OEBPS/${name}`] = strToU8(files[name]);
  return { bytes: zipSync(zip, { level: 6 }), cover };
}

/**
 * Build the EPUB(s) for a loaded book.
 * options: {
 *   pageMarkers = true, noTashkeel = false, splitVolumes = false,
 *   breakAfterNotes = false   new page after each printed page's footnotes
 *   makeCover = null          ({title, author, label}) => JPEG bytes | null   (see ../cover.js)
 * }
 * Returns [{ filename, label, bytes, cover, pages }] — one entry, or one per volume when
 * splitting (label is the volume name, empty for a single file; cover is the JPEG or null).
 */
export function buildEpubs(book, options = {}) {
  const { meta, toc, pages } = book;
  const addAuthor = meta.shortAuthor && !meta.title.includes(meta.shortAuthor);
  const base = safeFilename(addAuthor ? `${meta.title} - ${meta.shortAuthor}` : meta.title);
  const volumes = options.splitVolumes && countVolumes(pages) > 1 ? splitVolumes(pages) : null;

  if (!volumes || volumes.length < 2) {
    const built = buildOne({ meta, toc, pages, title: meta.title, label: '', identifier: `urn:shamela:${meta.id}`, options });
    return [{ filename: `${base}.epub`, label: '', pages: pages.length, ...built }];
  }
  return volumes.map((v, i) => {
    const label = v.part ? `ج ${arDigits(v.part)}` : `قسم ${arDigits(i + 1)}`;
    const built = buildOne({
      meta,
      toc,
      pages: v.pages,
      title: `${meta.title} - ${label}`,
      label,
      identifier: `urn:shamela:${meta.id}:${i + 1}`,
      options,
    });
    return { filename: `${base} - ${label}.epub`, label, pages: v.pages.length, ...built };
  });
}
