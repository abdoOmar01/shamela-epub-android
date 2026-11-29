// Draws a simple typographic cover (browser only). High contrast and no
// gradients, so it also looks right on a greyscale e-ink library screen.

// 3:4, the shape of Kindle screens, so the cover fills the lock screen without side bars.
const W = 1200;
const H = 1600;
const FONT = '"Amiri", "Noto Naskh Arabic", "Traditional Arabic", "Segoe UI", Tahoma, serif';
const INK = '#1c2420';
const ACCENT = '#1f6f54';
const PAPER = '#f4efe3';

/** Greedy word wrap for the current ctx.font. */
function wrap(ctx, text, maxWidth) {
  const lines = [];
  let line = '';
  for (const word of String(text).split(/\s+/).filter(Boolean)) {
    const next = line ? `${line} ${word}` : word;
    if (line && ctx.measureText(next).width > maxWidth) {
      lines.push(line);
      line = word;
    } else line = next;
  }
  if (line) lines.push(line);
  return lines;
}

/** Largest size from `sizes` at which `text` fits in maxLines lines; returns {size, lines}. */
function fit(ctx, text, weight, sizes, maxWidth, maxLines) {
  let best = null;
  for (const size of sizes) {
    ctx.font = `${weight} ${size}px ${FONT}`;
    const lines = wrap(ctx, text, maxWidth);
    best = { size, lines };
    if (lines.length <= maxLines && lines.every((l) => ctx.measureText(l).width <= maxWidth)) break;
  }
  if (best.lines.length > maxLines) {
    best.lines = best.lines.slice(0, maxLines);
    best.lines[maxLines - 1] += '…';
  }
  return best;
}

/** Draw wrapped lines centred on centerY. */
function drawLines(ctx, { size, lines }, weight, centerY, lineHeight) {
  ctx.font = `${weight} ${size}px ${FONT}`;
  const step = size * lineHeight;
  let y = centerY - ((lines.length - 1) * step) / 2;
  for (const line of lines) {
    ctx.fillText(line, W / 2, y);
    y += step;
  }
}

/**
 * makeCover({ title, author, label }) -> Uint8Array (JPEG) | null
 * `label` is the volume name when a book is split into several files.
 */
export function makeCover({ title, author = '', label = '' }) {
  const canvas = document.createElement('canvas');
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;

  ctx.fillStyle = PAPER;
  ctx.fillRect(0, 0, W, H);
  ctx.strokeStyle = ACCENT;
  ctx.lineWidth = 12;
  ctx.strokeRect(54, 54, W - 108, H - 108);
  ctx.lineWidth = 3;
  ctx.strokeRect(84, 84, W - 168, H - 168);

  ctx.direction = 'rtl';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  const maxWidth = W - 300;

  // Title, volume label, ornament and author form one block, centred in the space above
  // the footer. The title shrinks until the whole block fits.
  const LINE = 1.45;
  const top = 170;
  const bottom = H - 290;
  const LABEL_H = label ? 150 : 0;
  const ORNAMENT_H = 120;
  const authorFit = author ? fit(ctx, author, 400, [96, 84, 72, 62], maxWidth, 2) : null;
  const authorH = authorFit ? authorFit.lines.length * authorFit.size * LINE : 0;
  const height = (t) => t.lines.length * t.size * LINE + LABEL_H + ORNAMENT_H + authorH;
  let titleFit;
  for (const size of [150, 132, 116, 100, 88, 76, 66]) {
    titleFit = fit(ctx, title, 700, [size], maxWidth, 5);
    if (titleFit.lines.length <= 5 && height(titleFit) <= bottom - top) break;
  }

  let y = top + Math.max(0, bottom - top - height(titleFit)) * 0.42; // a little above centre
  const block = (fitted, weight) => {
    const h = fitted.lines.length * fitted.size * LINE;
    drawLines(ctx, fitted, weight, y + h / 2, LINE);
    y += h;
  };

  ctx.fillStyle = INK;
  block(titleFit, 700);
  if (label) {
    ctx.fillStyle = ACCENT;
    ctx.font = `700 78px ${FONT}`;
    ctx.fillText(label, W / 2, y + LABEL_H / 2);
    y += LABEL_H;
  }

  // ornament: a short rule with a diamond
  ctx.fillStyle = ACCENT;
  const mid = y + ORNAMENT_H / 2;
  ctx.fillRect(W / 2 - 170, mid - 2, 340, 4);
  ctx.save();
  ctx.translate(W / 2, mid);
  ctx.rotate(Math.PI / 4);
  ctx.fillRect(-14, -14, 28, 28);
  ctx.restore();
  y += ORNAMENT_H;

  if (authorFit) {
    ctx.fillStyle = INK;
    block(authorFit, 400);
  }

  ctx.fillStyle = ACCENT;
  ctx.font = `400 54px ${FONT}`;
  ctx.fillText('المكتبة الشاملة', W / 2, H - 180);

  const b64 = canvas.toDataURL('image/jpeg', 0.85).split(',')[1];
  if (!b64) return null;
  const bin = atob(b64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}
