// Rasterizes the README SVGs to /tmp/preview/*.png for visual verification.
'use strict';
const fs = require('fs');
const path = require('path');
const { Resvg } = require('@resvg/resvg-js');
fs.mkdirSync('/tmp/preview', { recursive: true });
for (const f of ['hero', 'board-eval', 'pipeline']) {
  const svg = fs.readFileSync(path.join(__dirname, '..', `${f}.svg`), 'utf8');
  const r = new Resvg(svg, { fitTo: { mode: 'width', value: 2000 }, font: { loadSystemFonts: true } });
  fs.writeFileSync(`/tmp/preview/${f}.png`, r.render().asPng());
  console.log(f, '->', `/tmp/preview/${f}.png`);
}
