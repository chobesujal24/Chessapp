// Builds ../hero.svg and ../board-eval.svg.
// Pieces: canonical Cburnett set (pieces/, GPL-2+, via lichess-org/lila).
// Wordmark: Poppins ExtraBold outlines (fonts/, OFL) with animated metal.
// Starfield: starfield.gif embedded as background tile (data URI).
// Run: npm install && node build.cjs   (renders are checked with render.cjs)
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

// ---------- engine marks (24x24 grid, bold simplified) ----------
function engineMarks() {
  return `
<symbol id="mark-sf" viewBox="0 0 24 24">
  <path fill="${C.indigo}" d="M2.8 12c2.9-5.2 9.3-7.2 14.2-3.7l.8-.8c.5-.5 1.4-.1 1.4.6v7.8c0 .7-.9 1.1-1.4.6l-.8-.8c-4.9 3.5-11.3 1.5-14.2-3.7z"/>
  <circle cx="7.6" cy="11" r="1.45" fill="${C.canvas}"/>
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

function boardPieces(fen, ox, oy, S) {
  let out = '<g>\n';
  for (const p of fenPieces(fen)) {
    out += `<use href="#pc-${p.id}" x="${ox + p.col * S}" y="${oy + p.row * S}" width="${S}" height="${S}"/>\n`;
  }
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

function arrowGroup(ax, ay, bx, by, S, cls) {
  const dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
  const ux = dx / len, uy = dy / len, px = -uy, py = ux;
  const tipX = bx + ux * 0.20 * S, tipY = by + uy * 0.20 * S;
  const headLen = 0.54 * S, halfW = 0.175 * S;
  const baseX = tipX - ux * headLen, baseY = tipY - uy * headLen;
  const lineEndX = baseX - ux * 0.03 * S, lineEndY = baseY - uy * 0.03 * S;
  const startX = ax + ux * 0.44 * S, startY = ay + uy * 0.44 * S;
  const poly = [
    `${tipX.toFixed(2)},${tipY.toFixed(2)}`,
    `${(baseX + px * halfW).toFixed(2)},${(baseY + py * halfW).toFixed(2)}`,
    `${(baseX - px * halfW).toFixed(2)},${(baseY - py * halfW).toFixed(2)}`,
  ].join(' ');
  return `<g class="${cls}">
  <line x1="${startX.toFixed(2)}" y1="${startY.toFixed(2)}" x2="${lineEndX.toFixed(2)}" y2="${lineEndY.toFixed(2)}" stroke="${C.canvas}" stroke-width="${(0.13 * S + 2.6).toFixed(2)}" stroke-linecap="round" fill="none"/>
  <line x1="${startX.toFixed(2)}" y1="${startY.toFixed(2)}" x2="${lineEndX.toFixed(2)}" y2="${lineEndY.toFixed(2)}" stroke="${C.mint}" stroke-width="${(0.13 * S).toFixed(2)}" stroke-linecap="round" fill="none"/>
  <polygon points="${poly}" fill="${C.mint}" stroke="${C.canvas}" stroke-width="2.2" stroke-linejoin="round"/>
</g>\n`;
}

const cx = (ox, S, col) => ox + col * S + S / 2;
const cy = (oy, S, row) => oy + row * S + S / 2;

function sqHi(ox, oy, S, col, row, cls, baseOpacity) {
  return `<rect class="${cls}" x="${ox + col * S + 1.5}" y="${oy + row * S + 1.5}" width="${S - 3}" height="${S - 3}" rx="3" fill="${C.mint}" opacity="${baseOpacity}"/>\n`;
}

// =================== HERO (1240x560) ===================
function buildHero() {
  const S = 44, ox = 830, oy = 104;
  const fen = 'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2';
  const ax = cx(ox, S, 6), ay = cy(oy, S, 7), bx = cx(ox, S, 5), by = cy(oy, S, 5);
  const wm = wordmark();

  const chips = [
    { label: 'Stockfish 19', mark: 'mark-sf' },
    { label: 'Fusion \u03b1', mark: 'mark-fusion' },
    { label: 'Neural Maia', mark: 'mark-maia' },
    { label: 'LFM3 Coach', mark: 'mark-coach' },
  ];
  let chipSvg = '', chipX = 64;
  for (const ch of chips) {
    const w = 66 + ch.label.length * 8.3 + 24;
    chipSvg += `<g>
  <rect x="${chipX}" y="296" width="${w.toFixed(1)}" height="54" rx="14" fill="#10151c" fill-opacity="0.78" stroke="url(#chipEdge)" stroke-width="1"/>
  <use href="#${ch.mark}" x="${chipX + 17}" y="305" width="36" height="36"/>
  <text x="${chipX + 66}" y="329" font-family="${SANS}" font-size="16" font-weight="500" fill="${C.textHi}">${ch.label}</text>
</g>\n`;
    chipX += w + 14;
  }

  return `<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="1240" height="560" viewBox="0 0 1240 560" role="img" aria-label="A.C.A.S Chess - animated starfield banner with a metallic gradient wordmark, engine chips, and a chessboard with a knight developing from g1 to f3">
<title>A.C.A.S Chess - your board, every engine, real coaching, on-device</title>
${pieceDefs()}${engineMarks()}<defs>
  <clipPath id="heroClip"><rect width="1240" height="560"/></clipPath>
  <image id="starTile" href="data:image/gif;base64,${GIF}" width="640" height="640"/>
  <linearGradient id="scrim" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="1240" y2="0">
    <stop offset="0" stop-color="#07090d" stop-opacity="0.94"/>
    <stop offset="0.38" stop-color="#07090d" stop-opacity="0.8"/>
    <stop offset="0.62" stop-color="#07090d" stop-opacity="0.38"/>
    <stop offset="0.86" stop-color="#07090d" stop-opacity="0"/>
  </linearGradient>
  <linearGradient id="chipEdge" gradientUnits="userSpaceOnUse" x1="0" y1="296" x2="0" y2="350">
    <stop offset="0" stop-color="#ffffff" stop-opacity="0.16"/>
    <stop offset="1" stop-color="#ffffff" stop-opacity="0.045"/>
  </linearGradient>
  <filter id="boardShadow" x="-12%" y="-12%" width="124%" height="124%">
    <feDropShadow dx="0" dy="10" stdDeviation="14" flood-color="#000000" flood-opacity="0.55"/>
  </filter>
  ${wm.defs}
</defs>
<style>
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
  .arrA { animation: arrA 4.2s cubic-bezier(.65,0,.35,1) infinite; transform: translate(0px, 0px); opacity: 1; }
  .destA { animation: destA 4.2s ease-in-out infinite; opacity: 0.22; }
  .origA { animation: origA 4.2s ease-in-out infinite; opacity: 0.1; }
  @keyframes arrA {
    0% { transform: translate(5.2px, 10.4px); opacity: 0; }
    14% { opacity: 1; }
    55% { transform: translate(0px, 0px); opacity: 1; }
    80% { transform: translate(0px, 0px); opacity: 1; }
    96%, 100% { transform: translate(0px, 0px); opacity: 0; }
  }
  @keyframes destA {
    0%, 30% { opacity: 0.02; }
    55%, 80% { opacity: 0.22; }
    96%, 100% { opacity: 0.02; }
  }
  @keyframes origA {
    0%, 20% { opacity: 0; }
    50% { opacity: 0.12; }
    80%, 100% { opacity: 0; }
  }
  @media (prefers-reduced-motion: reduce) {
    .wmEnter, .wmWave { animation: none; opacity: 1; transform: none; }
    .wmSheen { animation: none; transform: translate(420px, 0px); }
    .arrA { animation: none; transform: translate(0px, 0px); opacity: 1; }
    .destA { animation: none; opacity: 0.22; }
    .origA { animation: none; opacity: 0.1; }
  }
</style>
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
${chipSvg}<text x="64" y="432" font-family="${MONO}" font-size="13" fill="${C.textLo}">Kotlin &#183; Jetpack Compose &#183; Native Stockfish &#183; Maia &#183; GGUF &#183; on-device</text>
<g filter="url(#boardShadow)">
  <rect x="${ox - 12}" y="${oy - 12}" width="${8 * S + 24}" height="${8 * S + 24}" rx="12" fill="${C.panel}" fill-opacity="0.92" stroke="${C.border}" stroke-width="1"/>
</g>
${boardSquares(ox, oy, S)}${coordsSvg(ox, oy, S)}${sqHi(ox, oy, S, 6, 7, 'origA', 0)}
${sqHi(ox, oy, S, 5, 5, 'destA', 0.02)}
${arrowGroup(ax, ay, bx, by, S, 'arrA')}
${boardPieces(fen, ox, oy, S)}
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
${boardPieces(fen, ox, oy, S)}
<text x="512" y="72" font-family="${MONO}" font-size="10.5" letter-spacing="2.2" fill="${C.textMid}">FUSION &#945; \u00b7 MOVE ANALYSIS</text>
<text x="512" y="110" font-family="${SANS}" font-size="25" font-weight="700" fill="${C.textHi}">Every move, fully explained.</text>
${rowSvg}<line x1="512" y1="368" x2="1128" y2="368" stroke="${C.frame}" stroke-width="1"/>
</svg>\n`;
}

fs.writeFileSync(path.join(__dirname, '..', 'hero.svg'), buildHero());
fs.writeFileSync(path.join(__dirname, '..', 'board-eval.svg'), buildBoardEval());
console.log('built hero.svg + board-eval.svg');
