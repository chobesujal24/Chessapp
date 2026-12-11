// Rasterizes the README SVGs to /tmp/preview/*.png for visual verification.
// Extra args: svg paths (e.g. /tmp/frames/hero_4p8.svg) to rasterize as well.
'use strict';
const fs = require('fs');
const path = require('path');
const { Resvg } = require('@resvg/resvg-js');
fs.mkdirSync('/tmp/preview', { recursive: true });
const jobs = ['hero', 'board-eval', 'pipeline'].map(f => [path.join(__dirname, '..', `${f}.svg`), f]);
for (const p of process.argv.slice(2)) jobs.push([p, path.basename(p).replace(/\.svg$/, '')]);
for (const [file, name] of jobs) {
  const svg = fs.readFileSync(file, 'utf8');
  const r = new Resvg(svg, { fitTo: { mode: 'width', value: 2000 }, font: { loadSystemFonts: true } });
  fs.writeFileSync(`/tmp/preview/${name}.png`, r.render().asPng());
  console.log(name, '->', `/tmp/preview/${name}.png`);
}
