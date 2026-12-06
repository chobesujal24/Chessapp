# Lc0 WebAssembly provenance and corresponding source

The packaged `app/src/main/assets/maia/app/assets/engines/lc0/dist/lc0.js` and
`lc0.wasm` are from Psyyke/A.C.A.S commit
`95c0d0014d6ca1bfcd17ffee37dc9d5e902ec764`, built with Emscripten 4.0.21
from Lc0 revision `fd71a2d921b689c5f479d3227c3806c8e272d9c5` (v0.32.1),
with maximum memory set to 4GB. Lc0 is GPL-3.0-or-later; see `source/COPYING`
and the packaged `dist/LC0-COPYING`.

`source` is the pinned Lc0 source, including the pinned `lczero-common`
submodule revision `b326b154221a6eb91977bdccf11d6f89e8547875`. The upstream
build recipe, patches, bridge, browser backend, package manifest and lockfile
are in `build-integration`; the build script applies its modifications to a
fresh pinned Git checkout and checks the submodule revision. Its original
location and full build instructions are at:
https://github.com/Psyyke/A.C.A.S/tree/95c0d0014d6ca1bfcd17ffee37dc9d5e902ec764/app/assets/engines/lc0

The original Maia 1100–1900 weights are from CSSLab/maia-chess (GPL-3.0),
and Maia 2200 is by CallOn84/LeelaNets (GPL-3.0). The exact files are copied
from the pinned A.C.A.S source under `app/src/main/assets/maia/app/assets/lc0-nets`.
They are human-move policy networks, not guaranteed Elo ratings.
