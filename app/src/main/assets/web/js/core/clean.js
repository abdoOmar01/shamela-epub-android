// Turns shamela's page markup into the lightest possible XHTML: plain
// paragraphs and headings, nothing else. Output strings are XML-escaped, so
// whatever shamela sends, the EPUB stays well-formed.

const TASHKEEL = /[ؐ-ًؚ-ٰٟۖ-ۜ۟-۪ۨ-ۭ]/g;
// Characters that are not allowed in XML 1.0 documents.
const XML_INVALID = /[\u0000-\u0008\u000B\u000C\u000E-\u001F￾￿]/g;
const BLOCK_TAGS = new Set([
  'p', 'div', 'ul', 'ol', 'li', 'table', 'thead', 'tbody', 'tfoot', 'tr',
  'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'blockquote', 'section', 'article', 'center', 'pre', 'hr',
]);
const SKIP_TAGS = new Set(['script', 'style', 'img', 'svg', 'button', 'input', 'iframe']);
const MAX_HEADING_LENGTH = 120; // letters, after normalizeTitle()
const MAX_HEADING_CHARS = 500; // raw characters (diacritics included); longer blocks are never headings

export function stripTashkeel(s) {
  return s.replace(TASHKEEL, '');
}

export function escapeXml(s) {
  return String(s)
    .replace(XML_INVALID, '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

/**
 * Canonical form used to match a table-of-contents title against a heading in
 * the text: no diacritics, no punctuation/brackets/spaces, unified letter forms.
 */
export function normalizeTitle(s) {
  return stripTashkeel(String(s ?? ''))
    .replace(/[أإآٱ]/g, 'ا')
    .replace(/ى/g, 'ي')
    .replace(/ة/g, 'ه')
    .replace(/ـ/g, '')
    .replace(/[^\p{L}\p{N}]/gu, '');
}

const tag = (el) => (el.localName || el.nodeName || '').toLowerCase();
const hasClass = (el, name) => (` ${el.getAttribute?.('class') ?? ''} `).includes(` ${name} `);

/** Site chrome inside the text: the per-paragraph anchor and "copy" button. */
function isChrome(el) {
  const t = tag(el);
  if (SKIP_TAGS.has(t)) return true;
  if (t === 'a' && hasClass(el, 'btn_tag')) return true;
  if (t === 'span' && hasClass(el, 'anchor')) return true;
  return false;
}

function hasBlockChild(el) {
  for (const ch of el.childNodes) {
    if (ch.nodeType === 1 && BLOCK_TAGS.has(tag(ch))) return true;
  }
  return false;
}

/**
 * shamela colours inline spans. c5 (blue: labels such as «واصطلاحاً:») and c1 (dark red)
 * are emphasis and become bold; c2/c3 (quotations, verses) and c4 (references) stay plain.
 */
const isEmphasis = (el) => tag(el) === 'span' && (hasClass(el, 'c5') || hasClass(el, 'c1'));

/** Inline content of an element as escaped XHTML: text, <b> and <br/>; all other markup dropped. */
function inlineXhtml(el) {
  let out = '';
  let inBold = false;
  const walk = (node) => {
    for (const ch of node.childNodes) {
      if (ch.nodeType === 3) out += escapeXml(ch.nodeValue);
      else if (ch.nodeType === 1) {
        if (isChrome(ch)) continue;
        if (tag(ch) === 'br') out += '<br/>';
        else if (!inBold && isEmphasis(ch)) {
          inBold = true;
          out += '<b>';
          walk(ch);
          out += '</b>';
          inBold = false;
        } else walk(ch);
      }
    }
  };
  walk(el);
  return out
    .replace(/[ \t\r\n ]+/g, ' ')
    .replace(/<b> /g, ' <b>') // keep spaces outside the bold run
    .replace(/ <\/b>/g, '</b> ')
    .replace(/<b>((?:<br\/>)*)<\/b>/g, '$1') // nothing left to embolden
    .replace(/ {2,}/g, ' ')
    .replace(/ ?<br\/> ?/g, '<br/>')
    .replace(/^(?:<br\/>| )+|(?:<br\/>| )+$/g, '');
}

const unbold = (x) => x.replace(/<\/?b>/g, '');

/** Plain text of an escaped inline string (for heading detection). */
const plain = (x) => unbold(x).replace(/<br\/>/g, ' ').replace(/&(amp|lt|gt|quot);/g, ' ');

/**
 * shamela marks editorial headings as a paragraph holding a single coloured
 * span, e.g. <p><span class="c4">[الأحكام]</span></p>.
 */
function isMarkedHeading(p) {
  let only = null;
  for (const ch of p.childNodes) {
    if (ch.nodeType === 3) {
      if (ch.nodeValue.trim()) return false;
    } else if (ch.nodeType === 1) {
      if (isChrome(ch)) continue;
      if (only) return false;
      only = ch;
    }
  }
  return !!only && tag(only) === 'span' && hasClass(only, 'c4');
}

/**
 * Clean one page.
 *   nass       raw HTML of the page from shamela
 *   parseHtml  (html) => Document   (DOMParser in the browser, linkedom in Node)
 *   tocTitles  optional Set of normalizeTitle()d TOC titles that point at this page
 * Returns { blocks: [{x, h, norm}], notes: [x] } where x is escaped inline XHTML (text, <b>, <br/>),
 * h is true for headings and norm is the normalized text of short blocks.
 */
export function cleanPage(nass, { parseHtml, tocTitles = null } = {}) {
  const blocks = [];
  const notes = [];
  if (!nass || !nass.trim()) return { blocks, notes };

  const doc = parseHtml(`<!DOCTYPE html><html><body><div id="root">${nass}</div></body></html>`);
  const root = doc.getElementById ? doc.getElementById('root') : doc.querySelector('#root');
  if (!root) return { blocks, notes };

  const addBlock = (el, inNote) => {
    const x = inlineXhtml(el);
    if (!x) return;
    if (inNote) {
      notes.push(x);
      return;
    }
    const norm = x.length <= MAX_HEADING_CHARS ? normalizeTitle(plain(x)) : '';
    const short = !!norm && norm.length <= MAX_HEADING_LENGTH;
    let h = short && (/^h[1-6]$/.test(tag(el)) || isMarkedHeading(el) || (tocTitles?.has(norm) ?? false));
    // TOC titles are often a shortened form of the real heading ("باب الدين يسر" for a
    // two-line chapter title), so the first block of a page may also match by prefix.
    if (!h && short && !blocks.length && tocTitles) {
      for (const t of tocTitles) {
        if (t.length >= 3 && norm.startsWith(t)) {
          h = true;
          break;
        }
      }
    }
    blocks.push({ x: h ? unbold(x) : x, h, norm: short ? norm : '' });
  };

  const visit = (node, inNote) => {
    let loose = null; // run of text/inline nodes that sit directly in a container
    const flush = () => {
      if (loose) addBlock(loose, inNote);
      loose = null;
    };
    for (const ch of node.childNodes) {
      if (ch.nodeType === 3) {
        if (!ch.nodeValue.trim() && !loose) continue;
        (loose ??= doc.createElement('p')).appendChild(ch.cloneNode(true));
        continue;
      }
      if (ch.nodeType !== 1 || isChrome(ch)) continue;
      const t = tag(ch);
      if (!BLOCK_TAGS.has(t)) {
        (loose ??= doc.createElement('p')).appendChild(ch.cloneNode(true));
        continue;
      }
      flush();
      if (t === 'hr') continue;
      const note = inNote || hasClass(ch, 'hamesh');
      if (hasBlockChild(ch)) visit(ch, note);
      else addBlock(ch, note);
    }
    flush();
  };
  visit(root, false);

  return { blocks, notes };
}
