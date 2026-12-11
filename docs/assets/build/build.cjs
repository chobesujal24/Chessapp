// Builds ../hero.svg and ../board-eval.svg.
// Pieces: canonical Cburnett set (pieces/, GPL-2+, via lichess-org/lila).
// Wordmark: Poppins ExtraBold outlines (fonts/, OFL) with animated metal.
// Starfield: starfield.gif embedded as background tile (data URI).
// Logos: real vendor marks (logos/, MIT/CC0 — see THIRD_PARTY_NOTICES.md).
// Hero animates a short game (1.e4 e5 2.Nf3 Nc6 3.Bc4) from one phase table:
// the same tracks drive the CSS keyframes and the --frame frozen snapshots
// used for the visual verification gate.
// Run: npm install && node build.cjs
//      node build.cjs --frame 4.8   -> /tmp/frames/hero_4p8.svg (frozen)
'use strict';
const fs = require('fs');
const path = require('path');
const opentype = require('opentype.js');

// ---------- palette (system shared with ../pipeline.svg) ----------
const C = {
  canvas: '#0b0e14', panel: '#0d1117', surface: '#161b22',
  border: '#30363d', frame: '#21262d',
  textHi: '#e6edf3', textMid: '#8b949e', textLo: '#6e7b8a',
  mint: '#2dd4bf', mintLight: '#7ee7c7', indigo: '#a5b4fc', amber: '#f2a65a',
  boardLight: '#ced6df', boardDark: '#6f7d8e',
};
const MONO = 'ui-monospace, SFMono-Regular, Menlo, Consolas, monospace';
const SANS = '-apple-system, Segoe UI, Inter, Roboto, Helvetica, Arial, sans-serif';
const GIF = fs.readFileSync(path.join(__dirname, 'starfield.gif')).toString('base64');

function loadFont(file) {
  const buf = fs.readFileSync(path.join(__dirname, 'fonts', file));
  return opentype.parse(buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength));
}

// ---------- wordmark: per-letter Poppins outlines ----------
function wordmark() {
  const font = loadFont('Poppins-ExtraBold.ttf');
  const TEXT = 'A.C.A.S CHESS';
  const SIZE = 78, X0 = 64, Y0 = 224;
  let x = X0;
  const letters = [];
  for (const ch of TEXT) {
    const adv = font.getAdvanceWidth(ch, SIZE);
    if (ch !== ' ') {
      letters.push({ d: font.getPath(ch, x, Y0, SIZE).toPathData(2), i: letters.length });
    }
    x += adv + (ch === ' ' ? 12 : 0);
  }
  const x2 = x + 8;

  const clip = letters.map(l => `<path d="${l.d}"/>`).join('');
  const groups = letters.map(l => `<g class="wmWave" style="animation-delay:${(-l.i * 0.55).toFixed(2)}s"><g class="wmEnter" style="animation-delay:${(l.i * 0.075).toFixed(2)}s">
  <path d="${l.d}" fill="${C.mint}" opacity="0.17" filter="url(#wmGlow)"/>
  <path d="${l.d}" fill="url(#metalFlow)"/>
  <path d="${l.d}" fill="none" stroke="#ffffff" stroke-opacity="0.30" stroke-width="1.2"/>
</g></g>`).join('\n');

  return {
    width: x2,
    defs: `<clipPath id="wmClip">${clip}</clipPath>
  <linearGradient id="metalFlow" gradientUnits="userSpaceOnUse" x1="${X0}" y1="0" x2="${x2}" y2="0">
    <stop offset="0" stop-color="#0d9488"/>
    <stop offset="0.16" stop-color="${C.mint}"/>
    <stop offset="0.32" stop-color="${C.mintLight}"/>
    <stop offset="0.46" stop-color="#67e8f9"/>
    <stop offset="0.62" stop-color="#7dd3fc"/>
    <stop offset="0.78" stop-color="${C.indigo}"/>
    <stop offset="0.92" stop-color="#c7d2fe"/>
    <stop offset="1" stop-color="#8b8ef8"/>
    <animateTransform attributeName="gradientTransform" type="translate"
      values="-26 8; 30 -10; -26 8" keyTimes="0; 0.5; 1" dur="11s"
      calcMode="spline" keySplines="0.45 0 0.55 1; 0.45 0 0.55 1" repeatCount="indefinite"/>
  </linearGradient>
  <linearGradient id="sheenBand" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="190" y2="0">
    <stop offset="0" stop-color="#ffffff" stop-opacity="0"/>
    <stop offset="0.5" stop-color="#ffffff" stop-opacity="0.55"/>
    <stop offset="1" stop-color="#ffffff" stop-opacity="0"/>
  </linearGradient>
  <linearGradient id="letterShade" gradientUnits="userSpaceOnUse" x1="0" y1="146" x2="0" y2="236">
    <stop offset="0" stop-color="#03121a" stop-opacity="0"/>
    <stop offset="0.55" stop-color="#03121a" stop-opacity="0"/>
    <stop offset="1" stop-color="#03121a" stop-opacity="0.55"/>
  </linearGradient>
  <filter id="wmGlow" x="-25%" y="-60%" width="150%" height="220%">
    <feGaussianBlur stdDeviation="6"/>
  </filter>`,
    body: `${groups}
<g clip-path="url(#wmClip)">
  <rect x="${X0 - 20}" y="140" width="${x2 - X0 + 40}" height="104" fill="url(#letterShade)"/>
  <g transform="skewX(-16)"><g class="wmSheen"><rect x="-420" y="118" width="190" height="140" fill="url(#sheenBand)"/></g></g>
</g>`,
  };
}

// ---------- real vendor logos (logos/, wrapped as 24x24 symbols) ----------
function logoSymbols() {
  const specs = [
    { id: 'logo-android', file: 'android.svg' },
    { id: 'logo-kotlin', file: 'kotlin.svg' },
    { id: 'logo-compose', file: 'jetpackcompose.svg', fill: '#4285f4' },
    { id: 'logo-lichess', file: 'lichess.svg', fill: C.textHi },
    { id: 'logo-chesscom', file: 'chessdotcom.svg', fill: '#81b64c' },
    { id: 'logo-onnx', file: 'onnx.svg', fill: '#005ced' },
    { id: 'logo-wasm', file: 'webassembly.svg', fill: '#654ff0' },
    { id: 'logo-ollama', file: 'ollama.svg', fill: C.textHi },
  ];
  let out = '';
  for (const s of specs) {
    const src = fs.readFileSync(path.join(__dirname, 'logos', s.file), 'utf8');
    const open = src.indexOf('>', src.indexOf('<svg')) + 1;
    let inner = src.slice(open, src.lastIndexOf('</svg>')).trim();
    inner = inner.replace(/<title>[\s\S]*?<\/title>/g, '');
    if (s.fill) inner = inner.replace(/<path /g, `<path fill="${s.fill}" `);
    // Respect the source art's own viewBox (devicons are 128-grid, simple-icons 24).
    const vb = (src.match(/viewBox="([^"]+)"/) || [])[1] || '0 0 24 24';
    out += `<symbol id="${s.id}" viewBox="${vb}">${inner}</symbol>\n`;
  }
  return out;
}

// ---------- engine marks (24x24 grid, bold simplified) ----------
function engineMarks() {
  return `
<symbol id="mark-sf" viewBox="0 0 24 24">
  <g transform="matrix(0.03150 0 0 0.03150 -4.45471 -4.87214)" fill="${C.indigo}">
    <path d="M755.15,445.15 Q751.35,441.7 747.35,438.3 C745.4,436.65 743.45,435.05 741.5,433.5 732.85,426.55 723.4,419.85 713.25,413.3 689.55,398.1 664.15,385.55 637,375.7 631.95,373.85 626.9,372.15 621.75,370.5 619.15,369.65 616.2,368.75 613.25,367.85 577.15,357.05 538.2,350.7 496.2,348.7 488.05,348.3 479.65,348.1 470.9,348 469.8,348 468.5,348 467.2,348 457.45,348 447.85,348.2 438.2,348.7 411.75,349.95 386.3,352.95 361.95,357.8 342.8,361.6 324.35,366.5 306.65,372.45 275.95,382.8 247.45,396.4 221.1,413.3 194.05,430.65 172.35,449.45 156.1,469.65 153.25,473.2 150.55,476.75 148.05,480.35 143.6,488.15 141.4,496.85 141.4,506.5 141.4,508.35 141.5,510.2 141.7,512 L141.675,512 L141.7,512 803.75,512 C800.9,505.15 797.5,498.4 793.65,491.8 788.95,483.8 783.5,476 777.2,468.3 773.3,463.5 769,458.7 764.15,453.85 762.55,452.2 760.7,450.35 758.8,448.55 757.6,447.4 756.4,446.3 755.15,445.15z"/>
    <path d="M755.15,579.15 C752.6,581.45 750,583.75 747.35,586 745.4,587.65 743.45,589.25 741.5,590.8 732.85,597.75 723.4,604.45 713.25,611 692.35,624.4 670.1,635.75 646.4,645.1 L702,663 C717.7,666.15 727.9,663.95 732.65,656.4 L768.95,598.4 C771.8,592.8 770.65,583.2 765.4,569.2 763.3,571.4 761.1,573.6 758.8,575.75 757.6,576.9 756.4,578 755.15,579.15z M651.4,707.4 C659.05,704.4 659.7,698.4 653.4,689.4 L624.4,653 C620.85,654.1 617.05,655.3 613.25,656.45 571.5,668.9 525.95,675.5 476.45,676.25 L518.4,706.4 C539.75,722.75 584.05,723.1 651.4,707.4z M903.2,512.1 C903.2,512.05 903.2,512.05 903.2,512 L803.75,512 C803.75,512.05 803.75,512.1 803.8,512.15 801.15,518.65 797.65,525.7 793.65,532.5 788.95,540.5 783.5,548.3 777.2,556 781.55,551.6 785.85,551.6 790.2,556 L853.2,619 C885.75,653.1 902.45,617.5 903.2,512.2 L902.5,512.15 903.2,512.1z"/>
  </g>
</symbol>
<symbol id="mark-fusion" viewBox="0 0 24 24">
  <path d="M5 6c2.6 2.2 4.6 4.4 7 6.6M19 6c-2.6 2.2-4.6 4.4-7 6.6M12 12.6c0 2.4.6 4.4 1.8 6.2" fill="none" stroke="${C.mint}" stroke-width="2.6" stroke-linecap="round"/>
  <circle cx="5" cy="6" r="1.9" fill="${C.mint}"/>
  <circle cx="19" cy="6" r="1.9" fill="${C.mint}"/>
  <circle cx="13.8" cy="18.8" r="1.9" fill="${C.mint}"/>
  <circle cx="12" cy="12.3" r="3.1" fill="${C.mint}"/>
</symbol>
<symbol id="mark-maia" viewBox="0 0 24 24">
  <circle cx="11" cy="6.6" r="3.3" fill="${C.mintLight}"/>
  <path fill="${C.mintLight}" d="M14 11.2c1.5 1.1 2.4 2.7 2.6 4.6.2 1.4 0 2.7-.4 3.9H6.8c-.4-1.2-.6-2.5-.4-3.9.2-1.9 1.1-3.5 2.6-4.6.7-.5 1.5-.8 2.5-.8s1.8.3 2.5.8z"/>
  <path fill="${C.mintLight}" d="M5.6 21h10.8c-.3 1.2-1 1.9-2 2.1H7.6c-1-.2-1.7-.9-2-2.1z"/>
  <circle cx="18.6" cy="4.6" r="1.15" fill="${C.mintLight}"/>
  <circle cx="21" cy="8" r="0.9" fill="${C.mintLight}"/>
</symbol>
<symbol id="mark-coach" viewBox="0 0 24 24">
  <path fill="${C.amber}" fill-rule="evenodd" d="M5 4.8h14a2.6 2.6 0 0 1 2.6 2.6v7.4a2.6 2.6 0 0 1-2.6 2.6h-5.9L8.4 21v-3.6H5A2.6 2.6 0 0 1 2.4 14.8V7.4A2.6 2.6 0 0 1 5 4.8zm7 2.4-.7 2.4-2.4.6 1.8 1.7-.2 2.5 2.5-1.2 2.2 1.4-.4-2.5 1.6-1.9-2.5-.3z"/>
</symbol>
</defs>`;
}

// ---------- board ----------
function fenPieces(fen) {
  const ranks = fen.split(' ')[0].split('/');
  if (ranks.length !== 8) throw new Error('bad fen');
  const out = [];
  ranks.forEach((rank, row) => {
    let col = 0;
    for (const ch of rank) {
      if (ch >= '1' && ch <= '8') { col += Number(ch); continue; }
      out.push({ id: (ch === ch.toUpperCase() ? 'w' : 'b') + ch.toUpperCase(), col, row });
      col++;
    }
    if (col !== 8) throw new Error('bad rank ' + rank);
  });
  return out;
}

function pieceDefs() {
  const ids = ['wK','wQ','wR','wB','wN','wP','bK','bQ','bR','bB','bN','bP'];
  let out = '<defs>\n';
  for (const id of ids) {
    const src = fs.readFileSync(path.join(__dirname, 'pieces', `${id}.svg`), 'utf8');
    const open = src.indexOf('>', src.indexOf('<svg')) + 1;
    const inner = src.slice(open, src.lastIndexOf('</svg>')).trim();
    if (!inner) throw new Error('empty piece extract: ' + id);
    out += `<symbol id="pc-${id}" viewBox="-1 -1 47 47">${inner}</symbol>\n`;
  }
  return out;
}

function boardSquares(ox, oy, S) {
  let out = '<g>\n';
  for (let r = 0; r < 8; r++) for (let c = 0; c < 8; c++) {
    const dark = (r + c) % 2 === 1;
    out += `<rect x="${ox + c * S}" y="${oy + r * S}" width="${S}" height="${S}" fill="${dark ? C.boardDark : C.boardLight}"/>\n`;
  }
  out += `<rect x="${ox}" y="${oy}" width="${8 * S}" height="${8 * S}" fill="none" stroke="${C.border}" stroke-width="1"/>\n`;
  return out + '</g>\n';
}

function coordsSvg(ox, oy, S) {
  const files = 'abcdefgh';
  let out = '<g>\n';
  for (let i = 0; i < 8; i++) {
    out += `<text x="${ox + i * S + S / 2}" y="${oy + 8 * S + 15}" font-family="${MONO}" font-size="10.5" fill="${C.textLo}" text-anchor="middle">${files[i]}</text>\n`;
    out += `<text x="${ox - 9}" y="${oy + i * S + S / 2 + 3.6}" font-family="${MONO}" font-size="10.5" fill="${C.textLo}" text-anchor="end">${8 - i}</text>\n`;
  }
  return out + '</g>\n';
}

// Arrow with draw-on support: head is a separate group; lines carry dash data.
function arrowGroup(ax, ay, bx, by, S, cls, drawData) {
  const dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
  const ux = dx / len, uy = dy / len, px = -uy, py = ux;
  const tipX = bx + ux * 0.20 * S, tipY = by + uy * 0.20 * S;
  const headLen = 0.54 * S, halfW = 0.175 * S;
  const baseX = tipX - ux * headLen, baseY = tipY - uy * headLen;
  const lineEndX = baseX - ux * 0.03 * S, lineEndY = baseY - uy * 0.03 * S;
  const startX = ax + ux * 0.44 * S, startY = ay + uy * 0.44 * S;
  const L = Math.hypot(lineEndX - startX, lineEndY - startY);
  const poly = [
    `${tipX.toFixed(2)},${tipY.toFixed(2)}`,
    `${(baseX + px * halfW).toFixed(2)},${(baseY + py * halfW).toFixed(2)}`,
    `${(baseX - px * halfW).toFixed(2)},${(baseY - py * halfW).toFixed(2)}`,
  ].join(' ');
  const dashSpan = L + 4;
  const dashA = drawData ? ` stroke-dasharray="${L.toFixed(2)} ${dashSpan.toFixed(2)}" stroke-dashoffset="${drawData.off}" class="${drawData.lineCls}"` : '';
  const headAttr = drawData ? ` class="${drawData.headCls}"` : '';
  return `<g class="${cls}">
  <line x1="${startX.toFixed(2)}" y1="${startY.toFixed(2)}" x2="${lineEndX.toFixed(2)}" y2="${lineEndY.toFixed(2)}" stroke="${C.canvas}" stroke-width="${(0.13 * S + 2.6).toFixed(2)}" stroke-linecap="round" fill="none"${dashA}/>
  <line x1="${startX.toFixed(2)}" y1="${startY.toFixed(2)}" x2="${lineEndX.toFixed(2)}" y2="${lineEndY.toFixed(2)}" stroke="${C.mint}" stroke-width="${(0.13 * S).toFixed(2)}" stroke-linecap="round" fill="none"${dashA}/>
  <polygon points="${poly}" fill="${C.mint}" stroke="${C.canvas}" stroke-width="2.2" stroke-linejoin="round"${headAttr}/>
</g>\n`;
}

const cx = (ox, S, col) => ox + col * S + S / 2;

// trimmed line length used by arrowGroup (for dash draw-on offsets)
function arrowLineLen(ax, ay, bx, by, S) {
  const dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
  const ux = dx / len, uy = dy / len;
  const tipX = bx + ux * 0.20 * S, tipY = by + uy * 0.20 * S;
  const headLen = 0.54 * S;
  const baseX = tipX - ux * headLen, baseY = tipY - uy * headLen;
  const lineEndX = baseX - ux * 0.03 * S, lineEndY = baseY - uy * 0.03 * S;
  const startX = ax + ux * 0.44 * S, startY = ay + uy * 0.44 * S;
  return Math.hypot(lineEndX - startX, lineEndY - startY);
}
const cy = (oy, S, row) => oy + row * S + S / 2;

function sqHi(ox, oy, S, col, row, cls, baseOpacity) {
  return `<rect class="${cls}" x="${ox + col * S + 1.5}" y="${oy + row * S + 1.5}" width="${S - 3}" height="${S - 3}" rx="3" fill="${C.mint}" opacity="${baseOpacity}"/>\n`;
}

// =================== game animation engine ===================
// One phase table drives both the live CSS keyframes and the frozen --frame
// snapshots. Each track interpolates between time-stamped keys.
//   transform keys: [t, x, y, ease]   opacity/dash/scale keys: [t, v, ease]
// ease = the timing used to REACH that key from the previous one.
const LOOP = 12; // seconds
const SNAPT = 11.22; // hidden snap-back under the fade dip
const EASES = {
  step: 'step-end',
  glide: 'cubic-bezier(.22,.86,.3,1)',   // chess-app piece glide
  draw: 'cubic-bezier(.6,0,.3,1)',       // arrow draw-on
  soft: 'cubic-bezier(.4,0,.2,1)',
};

// bezier solver for the frozen snapshots (same curves as the CSS)
function bez(x1, y1, x2, y2) {
  const cx = 3 * x1, bx = 3 * (x2 - x1) - cx, ax = 1 - cx - bx;
  const cy = 3 * y1, by = 3 * (y2 - y1) - cy, ay = 1 - cy - by;
  const fx = t => ((ax * t + bx) * t + cx) * t;
  const dfx = t => (3 * ax * t + 2 * bx) * t + cx;
  return x => {
    let t = x;
    for (let i = 0; i < 8; i++) {
      const e = fx(t) - x;
      if (Math.abs(e) < 1e-6) break;
      const d = dfx(t);
      if (Math.abs(d) < 1e-6) break;
      t -= e / d;
    }
    t = Math.min(1, Math.max(0, t));
    return ((ay * t + by) * t + cy) * t;
  };
}
const EASE_FN = {
  step: x => (x >= 1 ? 1 : 0),
  glide: bez(0.22, 0.86, 0.3, 1),
  draw: bez(0.6, 0, 0.3, 1),
  soft: bez(0.4, 0, 0.2, 1),
};

function evalTrack(keys, t) {
  // keys: [[t, ...values, ease?], ...]; ease belongs to the segment STARTING
  // at that key (same semantics as CSS per-keyframe animation-timing-function).
  const norm = keys.map(k => {
    const isStr = typeof k[k.length - 1] === 'string';
    return { t: k[0], v: k.slice(1, k.length - (isStr ? 1 : 0)), e: isStr ? k[k.length - 1] : 'step' };
  });
  if (t <= norm[0].t) return norm[0].v.slice();
  for (let i = 1; i < norm.length; i++) {
    const a = norm[i - 1], b = norm[i];
    if (t <= b.t || i === norm.length - 1) {
      const span = b.t - a.t;
      const u = span <= 0 ? 1 : Math.min(1, Math.max(0, (t - a.t) / span));
      const e = (EASE_FN[a.e] || EASE_FN.step)(u);
      return a.v.map((v, k) => v + (b.v[k] - v) * e);
    }
  }
  return norm[norm.length - 1].v.slice();
}

function cssKeyframes(name, keys, fmt) {
  const pct = t => ((t / LOOP) * 100).toFixed(3).replace(/\.?0+$/, '');
  let body = '';
  keys.forEach((k, i) => {
    const t = k[0];
    const isStr = typeof k[k.length - 1] === 'string';
    const vals = k.slice(1, k.length - (isStr ? 1 : 0));
    const ease = isStr ? k[k.length - 1] : null;
    let style = fmt(vals);
    if (ease && i < keys.length - 1) style += `animation-timing-function:${EASES[ease] || EASES.step};`;
    body += `    ${pct(t)}% { ${style} }\n`;
  });
  return `@keyframes ${name} {\n${body}  }\n`;
}

// The phase table. Board at ox=834, oy=104, S=43 (from buildHero below).
const GAME = (() => {
  const S = 43;
  // glide deltas in px (transform keys: [t, x, y, ease])
  const mv = {
    e4: [[0, 0, 0], [1.25, 0, 0, 'glide'], [1.85, 0, -2 * S, 'step'], [SNAPT - 0.005, 0, -2 * S, 'step'], [SNAPT, 0, 0], [LOOP, 0, 0]],
    e5: [[0, 0, 0], [2.30, 0, 0, 'glide'], [2.90, 0, 2 * S, 'step'], [SNAPT - 0.005, 0, 2 * S, 'step'], [SNAPT, 0, 0], [LOOP, 0, 0]],
    nf3: [[0, 0, 0], [4.20, 0, 0, 'glide'], [4.85, -S, -2 * S, 'step'], [SNAPT - 0.005, -S, -2 * S, 'step'], [SNAPT, 0, 0], [LOOP, 0, 0]],
    nc6: [[0, 0, 0], [5.30, 0, 0, 'glide'], [5.95, S, 2 * S, 'step'], [SNAPT - 0.005, S, 2 * S, 'step'], [SNAPT, 0, 0], [LOOP, 0, 0]],
    bc4: [[0, 0, 0], [7.25, 0, 0, 'glide'], [7.95, -3 * S, -3 * S, 'step'], [SNAPT - 0.005, -3 * S, -3 * S, 'step'], [SNAPT, 0, 0], [LOOP, 0, 0]],
  };
  // arrow group opacity (each fades as the next begins; C holds)
  const arr = {
    a: [[0, 0], [0.35, 0, 'draw'], [0.45, 1, 'step'], [1.95, 1, 'soft'], [2.25, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 0], [LOOP, 0]],
    b: [[0, 0], [3.30, 0, 'draw'], [3.40, 1, 'step'], [4.95, 1, 'soft'], [5.25, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 0], [LOOP, 0]],
    c: [[0, 0], [6.35, 0, 'draw'], [6.45, 1, 'step'], [8.05, 1, 'soft'], [8.35, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 0], [LOOP, 0]],
  };
  // dash draw-on: L px offsets are filled in at build time (line length)
  const dr = {
    a: [[0, 1], [0.35, 1, 'draw'], [1.15, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 1], [LOOP, 1]],
    b: [[0, 1], [3.30, 1, 'draw'], [4.10, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 1], [LOOP, 1]],
    c: [[0, 1], [6.35, 1, 'draw'], [7.15, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 1], [LOOP, 1]],
  };
  // arrow heads
  const hd = {
    a: [[0, 0], [0.85, 0, 'soft'], [1.15, 1, 'step'], [1.95, 1, 'soft'], [2.25, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 0], [LOOP, 0]],
    b: [[0, 0], [3.80, 0, 'soft'], [4.10, 1, 'step'], [4.95, 1, 'soft'], [5.25, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 0], [LOOP, 0]],
    c: [[0, 0], [6.85, 0, 'soft'], [7.15, 1, 'step'], [8.05, 1, 'soft'], [8.35, 0, 'step'], [SNAPT - 0.005, 0, 'step'], [SNAPT, 0], [LOOP, 0]],
  };
  // square highlights: origin flash during glide, dest flash then settle, retire on next move
  const hi = {
    e2o: [[0, 0], [1.25, 0, 'soft'], [1.45, 0.13, 'step'], [1.85, 0.13, 'soft'], [2.30, 0, 'step'], [LOOP, 0]],
    e4d: [[0, 0], [1.70, 0, 'soft'], [1.95, 0.30, 'soft'], [2.45, 0.20, 'step'], [2.95, 0.20, 'soft'], [3.30, 0, 'step'], [LOOP, 0]],
    e7o: [[0, 0], [2.30, 0, 'soft'], [2.50, 0.13, 'step'], [2.90, 0.13, 'soft'], [3.30, 0, 'step'], [LOOP, 0]],
    e5d: [[0, 0], [2.75, 0, 'soft'], [3.00, 0.30, 'soft'], [3.50, 0.20, 'step'], [4.30, 0.20, 'soft'], [4.60, 0, 'step'], [LOOP, 0]],
    g1o: [[0, 0], [4.20, 0, 'soft'], [4.40, 0.13, 'step'], [4.85, 0.13, 'soft'], [5.30, 0, 'step'], [LOOP, 0]],
    f3d: [[0, 0], [4.70, 0, 'soft'], [4.95, 0.30, 'soft'], [5.45, 0.20, 'step'], [5.95, 0.20, 'soft'], [6.35, 0, 'step'], [LOOP, 0]],
    b8o: [[0, 0], [5.30, 0, 'soft'], [5.50, 0.13, 'step'], [5.95, 0.13, 'soft'], [6.35, 0, 'step'], [LOOP, 0]],
    c6d: [[0, 0], [5.80, 0, 'soft'], [6.05, 0.30, 'soft'], [6.55, 0.20, 'step'], [7.35, 0.20, 'soft'], [7.65, 0, 'step'], [LOOP, 0]],
    f1o: [[0, 0], [7.25, 0, 'soft'], [7.45, 0.13, 'step'], [7.95, 0.13, 'soft'], [8.60, 0, 'step'], [LOOP, 0]],
    c4d: [[0, 0], [7.80, 0, 'soft'], [8.05, 0.32, 'soft'], [8.60, 0.22, 'step'], [SNAPT - 0.005, 0.22, 'step'], [SNAPT, 0], [LOOP, 0]],
  };
  // eval bar white share (scaleY anchored bottom)
  const evalS = [[0, 0.50], [1.85, 0.50, 'soft'], [2.20, 0.552, 'soft'], [2.90, 0.552, 'soft'], [3.30, 0.518, 'soft'], [4.85, 0.518, 'soft'], [5.30, 0.543, 'soft'], [5.95, 0.543, 'soft'], [6.40, 0.522, 'soft'], [7.95, 0.522, 'soft'], [8.50, 0.560, 'step'], [SNAPT - 0.005, 0.560, 'step'], [SNAPT, 0.50], [LOOP, 0.50]];
  // eval number labels (one text layer each)
  const evalN = {
    zero: [[0, 1], [2.05, 1, 'soft'], [2.35, 0, 'step'], [SNAPT - 0.355, 0, 'step'], [SNAPT - 0.35, 1, 'step'], [LOOP, 1]],
    n25: [[0, 0], [2.05, 0, 'soft'], [2.35, 1, 'step'], [3.10, 1, 'soft'], [3.40, 0, 'step'], [LOOP, 0]],
    n15: [[0, 0], [3.10, 0, 'soft'], [3.40, 1, 'step'], [5.10, 1, 'soft'], [5.40, 0, 'step'], [LOOP, 0]],
    n35: [[0, 0], [5.10, 0, 'soft'], [5.40, 1, 'step'], [6.20, 1, 'soft'], [6.50, 0, 'step'], [LOOP, 0]],
    n30: [[0, 0], [6.20, 0, 'soft'], [6.50, 1, 'step'], [8.15, 1, 'soft'], [8.45, 0, 'step'], [LOOP, 0]],
    n42: [[0, 0], [8.15, 0, 'soft'], [8.45, 1, 'step'], [SNAPT - 0.355, 1, 'soft'], [SNAPT - 0.35, 0, 'step'], [LOOP, 0]],
  };
  // move pills: appear -> activate -> settle, all retire under the dip
  const pill = {
    p1: [[0, 0], [1.05, 0, 'soft'], [1.30, 1, 'step'], [SNAPT - 0.005, 1, 'step'], [SNAPT, 0], [LOOP, 0]],
    p2: [[0, 0], [2.15, 0, 'soft'], [2.40, 1, 'step'], [SNAPT - 0.005, 1, 'step'], [SNAPT, 0], [LOOP, 0]],
    p3: [[0, 0], [4.05, 0, 'soft'], [4.30, 1, 'step'], [SNAPT - 0.005, 1, 'step'], [SNAPT, 0], [LOOP, 0]],
    p4: [[0, 0], [5.15, 0, 'soft'], [5.40, 1, 'step'], [SNAPT - 0.005, 1, 'step'], [SNAPT, 0], [LOOP, 0]],
    p5: [[0, 0], [7.10, 0, 'soft'], [7.35, 1, 'step'], [SNAPT - 0.005, 1, 'step'], [SNAPT, 0], [LOOP, 0]],
    // active-state glow layers (one per pill), lit while its move plays
    a1: [[0, 0], [1.25, 0, 'soft'], [1.40, 1, 'step'], [1.95, 1, 'soft'], [2.35, 0, 'step'], [LOOP, 0]],
    a2: [[0, 0], [2.30, 0, 'soft'], [2.45, 1, 'step'], [3.00, 1, 'soft'], [3.40, 0, 'step'], [LOOP, 0]],
    a3: [[0, 0], [4.20, 0, 'soft'], [4.35, 1, 'step'], [4.95, 1, 'soft'], [5.35, 0, 'step'], [LOOP, 0]],
    a4: [[0, 0], [5.30, 0, 'soft'], [5.45, 1, 'step'], [6.05, 1, 'soft'], [6.45, 0, 'step'], [LOOP, 0]],
    a5: [[0, 0], [7.25, 0, 'soft'], [7.40, 1, 'step'], [8.10, 1, 'soft'], [8.55, 0, 'step'], [LOOP, 0]],
  };
  // game-layer fade dip (arrows + highlights + moving pieces + pills + eval)
  const dip = [[0, 1], [SNAPT - 0.32, 1, 'soft'], [SNAPT, 0.10, 'step'], [SNAPT + 0.02, 0.10, 'soft'], [LOOP - 0.05, 1]];
  return { mv, arr, dr, hd, hi, evalS, evalN, pill, dip };
})();

// =================== HERO (1240x560) ===================
// animated=true  -> CSS-driven live SVG (GitHub <img> runs the <style>).
// animated=false -> frozen at time t (verified geometry for the vision gate).
function buildHero(t) {
  const animated = t === undefined;
  const S = 43, ox = 834, oy = 104;
  const fen = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR';
  const wm = wordmark();

  // ---- moving pieces: transform track on the <use> ----
  const moving = {
    '4,6': 'mv-e4',    // white e-pawn
    '4,1': 'mv-e5',    // black e-pawn
    '6,7': 'mv-nf3',   // white knight
    '1,0': 'mv-nc6',   // black knight
    '5,7': 'mv-bc4',   // white bishop
  };
  let staticPieces = '', movingPieces = '';
  for (const p of fenPieces(fen)) {
    const key = `${p.col},${p.row}`;
    const cls = moving[key];
    const el = `<use href="#pc-${p.id}" x="${ox + p.col * S}" y="${oy + p.row * S}" width="${S}" height="${S}"/>`;
    if (cls) {
      if (animated) {
        const rest = evalTrack(GAME.mv[cls.slice(3)], 8.6);
        movingPieces += `<g class="${cls}" transform="translate(${rest[0].toFixed(2)},${rest[1].toFixed(2)})">${el}</g>\n`;
      }
      else {
        const v = evalTrack(GAME.mv[cls.slice(3)], t);
        movingPieces += `<g transform="translate(${v[0].toFixed(2)},${v[1].toFixed(2)})">${el}</g>\n`;
      }
    } else staticPieces += el + '\n';
  }

  // ---- arrows with draw-on ----
  const arrows = [['a', 4, 6, 4, 4], ['b', 6, 7, 5, 5], ['c', 5, 7, 2, 4]];
  const Ls = { a: 1, b: 1, c: 1 };
  let arrowSvg = '';
  for (const [k, c1, r1, c2, r2] of arrows) {
    const ax = cx(ox, S, c1), ay = cy(oy, S, r1), bx = cx(ox, S, c2), by = cy(oy, S, r2);
    Ls[k] = arrowLineLen(ax, ay, bx, by, S);
    if (animated) {
      arrowSvg += arrowGroup(ax, ay, bx, by, S, `ar-${k}`, { off: 0, lineCls: `dr-${k}`, headCls: `hd-${k}` });
    } else {
      const offv = evalTrack(GAME.dr[k], t)[0];
      const op = evalTrack(GAME.arr[k], t)[0];
      const hop = evalTrack(GAME.hd[k], t)[0];
      const g = arrowGroup(ax, ay, bx, by, S, '', { off: (offv * (Ls[k] + 2)).toFixed(2), lineCls: '', headCls: '' });
      arrowSvg += g.replace('<g class="">', `<g opacity="${op.toFixed(3)}">`)
        .replace(/<polygon([^>]*)><\/polygon>|<polygon([^>]*)\/>/, (m) => m.replace('<polygon', `<polygon opacity="${hop.toFixed(3)}"`));
    }
  }

  // ---- square highlights ----
  const hiMap = { e2o: [4, 6], e4d: [4, 4], e7o: [4, 1], e5d: [4, 3], g1o: [6, 7], f3d: [5, 5], b8o: [1, 0], c6d: [2, 2], f1o: [5, 7], c4d: [2, 4] };
  let hiSvg = '';
  for (const [cls, [col, row]] of Object.entries(hiMap)) {
    if (animated) hiSvg += sqHi(ox, oy, S, col, row, cls, 0);
    else {
      const v = evalTrack(GAME.hi[cls], t)[0];
      if (v > 0.002) hiSvg += sqHi(ox, oy, S, col, row, '', v);
    }
  }

  // ---- chips with real logos ----
  const chips = [
    [
      { label: 'Android', logo: 'logo-android' },
      { label: 'Kotlin', logo: 'logo-kotlin' },
      { label: 'Jetpack Compose', logo: 'logo-compose' },
      { label: 'Stockfish 19', mark: 'mark-sf' },
    ],
    [
      { label: 'Lichess', logo: 'logo-lichess' },
      { label: 'Chess.com', logo: 'logo-chesscom' },
      { label: 'Neural Maia', mark: 'mark-maia' },
      { label: 'Fusion \u03b1', mark: 'mark-fusion' },
    ],
  ];
  const chipSvgFor = (row, y) => {
    let out = '', chipX = 64;
    for (const ch of row) {
      const w = 62 + ch.label.length * 8.4 + 22;
      const icon = ch.logo ? `<use href="#${ch.logo}" x="${chipX + 15}" y="${y + 9}" width="32" height="32"/>`
        : `<use href="#${ch.mark}" x="${chipX + 17}" y="${y + 11}" width="28" height="28"/>`;
      out += `<g>
  <rect x="${chipX.toFixed(1)}" y="${y}" width="${w.toFixed(1)}" height="50" rx="13" fill="#10151c" fill-opacity="0.78" stroke="url(#chipEdge)" stroke-width="1"/>
  ${icon}
  <text x="${(chipX + 62).toFixed(1)}" y="${y + 31}" font-family="${SANS}" font-size="15.5" font-weight="500" fill="${C.textHi}">${ch.label}</text>
</g>\n`;
      chipX += w + 12;
    }
    return out;
  };
  const chipRow1 = chipSvgFor(chips[0], 298);
  const chipRow2 = chipSvgFor(chips[1], 360);

  // ---- game strip (eval chip + move pills + caption) ----
  const stripY = 484;
  const evalVals = { zero: '+0.00', n25: '+0.25', n15: '+0.15', n35: '+0.35', n30: '+0.30', n42: '+0.42' };
  let evalStack = '';
  for (const [k, v] of Object.entries(evalVals)) {
    if (animated) evalStack += `<text class="evn-${k}" x="128" y="${stripY + 35}" font-family="${MONO}" font-size="19" font-weight="600" fill="${C.mint}" text-anchor="middle" opacity="0">${v}</text>\n`;
    else {
      const op = evalTrack(GAME.evalN[k], t)[0];
      if (op > 0.002) evalStack += `<text x="128" y="${stripY + 35}" font-family="${MONO}" font-size="19" font-weight="600" fill="${C.mint}" text-anchor="middle" opacity="${op.toFixed(3)}">${v}</text>\n`;
    }
  }
  const movePills = [['1. e4', 'p1', 'a1'], ['e5', 'p2', 'a2'], ['2. Nf3', 'p3', 'a3'], ['Nc6', 'p4', 'a4'], ['3. Bc4', 'p5', 'a5']];
  let pillSvg = '';
  let px = 196;
  for (const [label, pc, ac] of movePills) {
    const w = label.length * 9.2 + 30;
    const body = `<rect x="${px.toFixed(1)}" y="${stripY + 11}" width="${w.toFixed(1)}" height="34" rx="10" fill="#10151c" fill-opacity="0.85" stroke="${C.border}" stroke-width="1"/>
  <text x="${(px + w / 2).toFixed(1)}" y="${stripY + 33}" font-family="${MONO}" font-size="14.5" fill="${C.textHi}" text-anchor="middle">${label}</text>`;
    const glow = `<rect x="${(px - 1).toFixed(1)}" y="${stripY + 10}" width="${(w + 2).toFixed(1)}" height="36" rx="11" fill="none" stroke="${C.mint}" stroke-width="1.6" stroke-opacity="0.9"/>`;
    if (animated) {
      pillSvg += `<g class="${pc}">${body}</g>\n<g class="${ac}">${glow}</g>\n`;
    } else {
      const op = evalTrack(GAME.pill[pc], t)[0];
      const aop = evalTrack(GAME.pill[ac], t)[0];
      if (op > 0.002) pillSvg += `<g opacity="${op.toFixed(3)}">${body}</g>\n`;
      if (aop > 0.002) pillSvg += `<g opacity="${aop.toFixed(3)}">${glow}</g>\n`;
    }
    px += w + 12;
  }

  // ---- eval bar (left of board) ----
  const barX = 798, barY = 104, barW = 20, barH = 344;
  const fillH = barH - 4;
  const evalRest = 0.56;
  const evalFill = animated
    ? `<rect class="evFill" x="${barX + 2}" y="${barY + 2}" width="${barW - 4}" height="${fillH}" rx="3" fill="${C.textHi}" transform="matrix(1,0,0,${evalRest},0,${((barY + 2 + fillH) * (1 - evalRest)).toFixed(2)})"/>`
    : (() => {
        const s = evalTrack(GAME.evalS, t)[0];
        const h = fillH * s, y = barY + 2 + fillH - h;
        return `<rect x="${barX + 2}" y="${y.toFixed(2)}" width="${barW - 4}" height="${h.toFixed(2)}" rx="3" fill="${C.textHi}"/>`;
      })();

  // ---- css (animated mode) ----
  const css = animated ? (() => {
    let k = '';
    const tf = v => `transform:translate(${v[0].toFixed(2)}px,${v[1].toFixed(2)}px);`;
    const op = v => `opacity:${v[0].toFixed(3)};`;
    const sc = v => `transform:scaleY(${v[0].toFixed(4)});`;
    const dash = L => v => `stroke-dashoffset:${(v[0] * (L + 2)).toFixed(2)};`;
    for (const [name, track, fmt] of [
      ['k-mv-e4', GAME.mv.e4, tf], ['k-mv-e5', GAME.mv.e5, tf], ['k-mv-nf3', GAME.mv.nf3, tf],
      ['k-mv-nc6', GAME.mv.nc6, tf], ['k-mv-bc4', GAME.mv.bc4, tf],
      ['k-ar-a', GAME.arr.a, op], ['k-ar-b', GAME.arr.b, op], ['k-ar-c', GAME.arr.c, op],
      ['k-dr-a', GAME.dr.a, dash(Ls.a)], ['k-dr-b', GAME.dr.b, dash(Ls.b)], ['k-dr-c', GAME.dr.c, dash(Ls.c)],
      ['k-hd-a', GAME.hd.a, op], ['k-hd-b', GAME.hd.b, op], ['k-hd-c', GAME.hd.c, op],
      ['k-hi-e2o', GAME.hi.e2o, op], ['k-hi-e4d', GAME.hi.e4d, op], ['k-hi-e7o', GAME.hi.e7o, op],
      ['k-hi-e5d', GAME.hi.e5d, op], ['k-hi-g1o', GAME.hi.g1o, op], ['k-hi-f3d', GAME.hi.f3d, op],
      ['k-hi-b8o', GAME.hi.b8o, op], ['k-hi-c6d', GAME.hi.c6d, op], ['k-hi-f1o', GAME.hi.f1o, op],
      ['k-hi-c4d', GAME.hi.c4d, op],
      ['k-evFill', GAME.evalS, sc], ['k-dip', GAME.dip, op],
      ['k-evn-zero', GAME.evalN.zero, op], ['k-evn-n25', GAME.evalN.n25, op], ['k-evn-n15', GAME.evalN.n15, op],
      ['k-evn-n35', GAME.evalN.n35, op], ['k-evn-n30', GAME.evalN.n30, op], ['k-evn-n42', GAME.evalN.n42, op],
      ['k-pill-p1', GAME.pill.p1, op], ['k-pill-p2', GAME.pill.p2, op], ['k-pill-p3', GAME.pill.p3, op],
      ['k-pill-p4', GAME.pill.p4, op], ['k-pill-p5', GAME.pill.p5, op],
      ['k-pill-a1', GAME.pill.a1, op], ['k-pill-a2', GAME.pill.a2, op], ['k-pill-a3', GAME.pill.a3, op],
      ['k-pill-a4', GAME.pill.a4, op], ['k-pill-a5', GAME.pill.a5, op],
    ]) k += cssKeyframes(name, track, fmt);
    // NOTE: no CSS `transform:` in class rules — usvg/rasterizers drop the
    // transform attribute when one is declared. The resting transform lives in
    // the element attribute; browsers animate via the keyframes only.
    const animCls = [
      ['mv-e4', 'k-mv-e4', ''], ['mv-e5', 'k-mv-e5', ''],
      ['mv-nf3', 'k-mv-nf3', ''], ['mv-nc6', 'k-mv-nc6', ''],
      ['mv-bc4', 'k-mv-bc4', ''],
      ['ar-a', 'k-ar-a', 'opacity:0;'], ['ar-b', 'k-ar-b', 'opacity:0;'], ['ar-c', 'k-ar-c', 'opacity:0;'],
      ['hd-a', 'k-hd-a', 'opacity:0;'], ['hd-b', 'k-hd-b', 'opacity:0;'], ['hd-c', 'k-hd-c', 'opacity:0;'],
      ['hi-e2o', 'k-hi-e2o', 'opacity:0;'], ['hi-e4d', 'k-hi-e4d', 'opacity:0;'], ['hi-e7o', 'k-hi-e7o', 'opacity:0;'],
      ['hi-e5d', 'k-hi-e5d', 'opacity:0;'], ['hi-g1o', 'k-hi-g1o', 'opacity:0;'], ['hi-f3d', 'k-hi-f3d', 'opacity:0;'],
      ['hi-b8o', 'k-hi-b8o', 'opacity:0;'], ['hi-c6d', 'k-hi-c6d', 'opacity:0;'], ['hi-f1o', 'k-hi-f1o', 'opacity:0;'],
      ['hi-c4d', 'k-hi-c4d', 'opacity:0;'],
      ['evFill', 'k-evFill', 'transform-box:fill-box;transform-origin:bottom;'],
      ['dip', 'k-dip', 'opacity:1;'],
      ['evn-zero', 'k-evn-zero', 'opacity:0;'], ['evn-n25', 'k-evn-n25', 'opacity:0;'], ['evn-n15', 'k-evn-n15', 'opacity:0;'],
      ['evn-n35', 'k-evn-n35', 'opacity:0;'], ['evn-n30', 'k-evn-n30', 'opacity:0;'], ['evn-n42', 'k-evn-n42', 'opacity:1;'],
      ['pill-p1', 'k-pill-p1', 'opacity:1;'], ['pill-p2', 'k-pill-p2', 'opacity:1;'], ['pill-p3', 'k-pill-p3', 'opacity:1;'],
      ['pill-p4', 'k-pill-p4', 'opacity:1;'], ['pill-p5', 'k-pill-p5', 'opacity:1;'],
      ['pill-a1', 'k-pill-a1', 'opacity:0;'], ['pill-a2', 'k-pill-a2', 'opacity:0;'], ['pill-a3', 'k-pill-a3', 'opacity:0;'],
      ['pill-a4', 'k-pill-a4', 'opacity:0;'], ['pill-a5', 'k-pill-a5', 'opacity:0;'],
    ];
    const rules = animCls.map(([c, kf, base]) => `  .${c} { ${base}animation: ${kf} ${LOOP}s linear infinite; }`).join('\n');
    const drRules = ['a', 'b', 'c'].map(kk => `  .dr-${kk} { stroke-dashoffset:0;animation: k-dr-${kk} ${LOOP}s linear infinite; }`).join('\n');
    const rm = animCls.map(([c, kf, base]) => `    .${c} { animation:none;${base} }`).join('\n') + '\n' +
      ['a', 'b', 'c'].map(kk => `    .dr-${kk} { animation:none;stroke-dashoffset:0; }`).join('\n');
    // note: base styles = the RESTING (final) state, so prefers-reduced-motion
    // and unsupported-animation fallbacks show the completed game.
    return `
  .wmEnter { animation: wmEnter 0.75s cubic-bezier(.2,.7,.2,1) both; }
  .wmWave { animation: wmWave 5.4s ease-in-out infinite; }
  .wmSheen { animation: wmSheen 5.6s cubic-bezier(.6,0,.35,1) infinite; }
  @keyframes wmEnter {
    from { opacity: 0; transform: translateY(16px); }
    to { opacity: 1; transform: translateY(0); }
  }
  @keyframes wmWave {
    0%, 100% { transform: translateY(0); }
    50% { transform: translateY(-3.2px); }
  }
  @keyframes wmSheen {
    0% { transform: translate(0px, 0px); }
    55% { transform: translate(1120px, 0px); }
    100% { transform: translate(1120px, 0px); }
  }
${k}${rules}
${drRules}
  @media (prefers-reduced-motion: reduce) {
    .wmEnter, .wmWave { animation: none; opacity: 1; transform: none; }
    .wmSheen { animation: none; transform: translate(420px, 0px); }
${rm}
  }
`;
  })() : '';

  const dipAttr = animated ? ' class="dip"' : ` opacity="${evalTrack(GAME.dip, t)[0].toFixed(3)}"`;
  const aria = 'A.C.A.S Chess banner: a chessboard plays 1.e4 e5 2.Nf3 Nc6 3.Bc4 with drawn arrows, gliding pieces, a live eval bar and move readout, beside platform chips';

  return `<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="1240" height="560" viewBox="0 0 1240 560" role="img" aria-label="${aria}">
<title>A.C.A.S Chess - your board, every engine, real coaching, on-device</title>
${pieceDefs()}${logoSymbols()}${engineMarks()}<defs>
  <clipPath id="heroClip"><rect width="1240" height="560"/></clipPath>
  <image id="starTile" href="data:image/gif;base64,${GIF}" width="640" height="640"/>
  <linearGradient id="scrim" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="1240" y2="0">
    <stop offset="0" stop-color="#07090d" stop-opacity="0.94"/>
    <stop offset="0.38" stop-color="#07090d" stop-opacity="0.8"/>
    <stop offset="0.62" stop-color="#07090d" stop-opacity="0.38"/>
    <stop offset="0.86" stop-color="#07090d" stop-opacity="0"/>
  </linearGradient>
  <linearGradient id="chipEdge" gradientUnits="userSpaceOnUse" x1="0" y1="298" x2="0" y2="410">
    <stop offset="0" stop-color="#ffffff" stop-opacity="0.16"/>
    <stop offset="1" stop-color="#ffffff" stop-opacity="0.045"/>
  </linearGradient>
  <filter id="boardShadow" x="-12%" y="-12%" width="124%" height="124%">
    <feDropShadow dx="0" dy="10" stdDeviation="14" flood-color="#000000" flood-opacity="0.55"/>
  </filter>
  ${wm.defs}
</defs>
<style>${css}</style>
<rect width="1240" height="560" fill="${C.canvas}"/>
<g clip-path="url(#heroClip)">
  <use href="#starTile" x="0" y="0"/>
  <use href="#starTile" x="0" y="0" transform="translate(1280,0) scale(-1,1)"/>
  <rect width="1240" height="560" fill="${C.canvas}" fill-opacity="0.34"/>
  <rect width="1240" height="560" fill="url(#scrim)"/>
</g>
<rect x="8" y="8" width="1224" height="544" rx="14" fill="none" stroke="${C.frame}" stroke-width="1"/>
<rect x="64" y="104" width="48" height="3" rx="1.5" fill="${C.mint}"/>
${wm.body}
<text x="66" y="266" font-family="${SANS}" font-size="20" fill="${C.textMid}">Your board. Every engine. Real coaching &#8212; on-device.</text>
${chipRow1}${chipRow2}
<g filter="url(#boardShadow)">
  <rect x="${ox - 12}" y="${oy - 12}" width="${8 * S + 24}" height="${8 * S + 24}" rx="12" fill="${C.panel}" fill-opacity="0.92" stroke="${C.border}" stroke-width="1"/>
</g>
${boardSquares(ox, oy, S)}${coordsSvg(ox, oy, S)}
<rect x="${barX}" y="${barY}" width="${barW}" height="${barH}" rx="5" fill="${C.surface}" stroke="${C.border}" stroke-width="1"/>
${evalFill}
<g${dipAttr}>${hiSvg}${arrowSvg}${movingPieces}</g>
${staticPieces}
<rect x="64" y="${stripY}" width="1114" height="54" rx="13" fill="#10151c" fill-opacity="0.72" stroke="url(#chipEdge)" stroke-width="1"/>
<text x="86" y="${stripY + 19}" font-family="${MONO}" font-size="10" letter-spacing="1.8" fill="${C.textMid}">EVAL</text>
${evalStack}
<g${dipAttr}>${pillSvg}</g>
<text x="1156" y="${stripY + 22}" font-family="${SANS}" font-size="13.5" fill="${C.textMid}" text-anchor="end">Italian Game &#183; live demo loop</text>
<text x="1156" y="${stripY + 42}" font-family="${MONO}" font-size="10.5" letter-spacing="1.1" fill="${C.textLo}" text-anchor="end">Kotlin &#183; Compose &#183; Native Stockfish &#183; Maia &#183; GGUF &#183; on-device</text>
</svg>\n`;
}

// =================== BOARD-EVAL (1200x420) ===================
function buildBoardEval() {
  const S = 42, ox = 128, oy = 40;
  const fen = 'r3qrk1/pbpnbpp1/1p3n1p/3p4/3P4/2N1PN2/PP3PPP/R2Q1RK1 w - - 0 11';
  const ax = cx(ox, S, 5), ay = cy(oy, S, 5), bx = cx(ox, S, 4), by = cy(oy, S, 3);
  const trackY = 104, trackH = 272, fillH = 152.3, fillY = 376 - fillH;

  const rows = [
    { y: 128, color: C.indigo, mark: 'mark-sf', label: 'ENGINE \u00b7 STOCKFISH 19', cols: [['Nf3\u2013e5', 0], ['+0.42', 96], ['depth 18', 180], ['1.2M nodes', 274]], mono: true },
    { y: 208, color: C.mintLight, mark: 'mark-maia', label: 'MAIA PRIOR \u00b7 NEURAL', cols: [['Nf3\u2013e5', 0], ['human-like', 96], ['16% play rate', 224]], mono: true },
    { y: 288, color: C.amber, mark: 'mark-coach', label: 'COACH \u00b7 LFM3', cols: null, content: '\u201cClaim the center while his king is loose.\u201d', mono: false },
  ];
  let rowSvg = '';
  for (const r of rows) {
    rowSvg += `<g>
  <line x1="512" y1="${r.y}" x2="1128" y2="${r.y}" stroke="${C.frame}" stroke-width="1"/>
  <use href="#${r.mark}" x="512" y="${r.y + 21}" width="30" height="30"/>
  <text x="558" y="${r.y + 26}" font-family="${MONO}" font-size="10.5" letter-spacing="2" fill="${r.color}">${r.label}</text>
  ${r.cols
    ? `<text y="${r.y + 53}" font-family="${MONO}" font-size="13.5" fill="${C.textHi}">${r.cols.map(([t, x]) => `<tspan x="${558 + x}">${t}</tspan>`).join('')}</text>`
    : `<text x="558" y="${r.y + 53}" font-family="${SANS}" font-size="15" font-style="italic" fill="${C.textHi}">${r.content}</text>`}
</g>\n`;
  }

  return `<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="420" viewBox="0 0 1200 420" role="img" aria-label="Board and eval bar: the engine suggests Nf3 to e5 at plus zero point four two, with Stockfish, Maia and coach readouts">
<title>Every move, fully explained &#8212; Fusion alpha suggestion with eval bar and readouts</title>
${pieceDefs()}${engineMarks()}<style>
  .arrB { animation: arrB 5s cubic-bezier(.65,0,.35,1) infinite; transform: translate(0px, 0px); opacity: 1; }
  .destB { animation: destB 5s ease-in-out infinite; opacity: 0.22; }
  .origB { animation: origB 5s ease-in-out infinite; opacity: 0.1; }
  .evalFill { animation: evalFill 5s cubic-bezier(.4,0,.2,1) infinite; transform: scaleY(1); transform-box: fill-box; transform-origin: bottom; }
  @keyframes arrB {
    0% { transform: translate(-2.2px, -4.3px); opacity: 0; }
    12% { opacity: 1; }
    42% { transform: translate(0px, 0px); opacity: 1; }
    80% { transform: translate(0px, 0px); opacity: 1; }
    94%, 100% { transform: translate(0px, 0px); opacity: 0; }
  }
  @keyframes destB {
    0%, 24% { opacity: 0.02; }
    42%, 80% { opacity: 0.22; }
    94%, 100% { opacity: 0.02; }
  }
  @keyframes origB {
    0%, 16% { opacity: 0; }
    38% { opacity: 0.12; }
    72%, 100% { opacity: 0; }
  }
  @keyframes evalFill {
    0% { transform: scaleY(0.892); }
    38% { transform: scaleY(1); }
    88% { transform: scaleY(1); }
    100% { transform: scaleY(0.892); }
  }
  @media (prefers-reduced-motion: reduce) {
    .arrB { animation: none; transform: translate(0px, 0px); opacity: 1; }
    .destB { animation: none; opacity: 0.22; }
    .origB { animation: none; opacity: 0.1; }
    .evalFill { animation: none; transform: scaleY(1); }
  }
</style>
<rect width="1200" height="420" fill="${C.canvas}"/>
<rect x="8" y="8" width="1184" height="404" rx="14" fill="none" stroke="${C.frame}" stroke-width="1"/>
<text x="68" y="86" font-family="${MONO}" font-size="19" font-weight="600" fill="${C.mint}" text-anchor="middle">+0.42</text>
<rect x="48" y="${trackY}" width="40" height="${trackH}" rx="5" fill="${C.surface}" stroke="${C.border}" stroke-width="1"/>
<rect x="49.5" y="${fillY + 1}" width="37" height="${fillH - 1}" rx="4" fill="${C.textHi}" class="evalFill"/>
${boardSquares(ox, oy, S)}${coordsSvg(ox, oy, S)}${sqHi(ox, oy, S, 5, 5, 'origB', 0)}
${sqHi(ox, oy, S, 4, 3, 'destB', 0.02)}
${arrowGroup(ax, ay, bx, by, S, 'arrB')}
${boardPiecesStatic(fen, ox, oy, S)}
<text x="512" y="72" font-family="${MONO}" font-size="10.5" letter-spacing="2.2" fill="${C.textMid}">FUSION &#945; \u00b7 MOVE ANALYSIS</text>
<text x="512" y="110" font-family="${SANS}" font-size="25" font-weight="700" fill="${C.textHi}">Every move, fully explained.</text>
${rowSvg}<line x1="512" y1="368" x2="1128" y2="368" stroke="${C.frame}" stroke-width="1"/>
</svg>\n`;
}

function boardPiecesStatic(fen, ox, oy, S) {
  let out = '<g>\n';
  for (const p of fenPieces(fen)) {
    out += `<use href="#pc-${p.id}" x="${ox + p.col * S}" y="${oy + p.row * S}" width="${S}" height="${S}"/>\n`;
  }
  return out + '</g>\n';
}

// ---------- output ----------
const argv = process.argv.slice(2);
const frameIdx = argv.indexOf('--frame');
if (frameIdx >= 0) {
  const t = Number(argv[frameIdx + 1]);
  if (!(t >= 0 && t <= LOOP)) throw new Error('--frame needs a time in [0, 12]');
  fs.mkdirSync('/tmp/frames', { recursive: true });
  const name = `hero_${String(t).replace('.', 'p')}.svg`;
  fs.writeFileSync(path.join('/tmp/frames', name), buildHero(t));
  console.log('frozen', t, '->', path.join('/tmp/frames', name));
} else {
  fs.writeFileSync(path.join(__dirname, '..', 'hero.svg'), buildHero());
  fs.writeFileSync(path.join(__dirname, '..', 'board-eval.svg'), buildBoardEval());
  console.log('built hero.svg + board-eval.svg');
}
