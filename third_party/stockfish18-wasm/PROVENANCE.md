# Stockfish 18 Lite Single WASM

The Stockfish.js sources in this directory are from tag `v18.0.0`, commit
`31a98753a5d932511693f44775da908377c24513` of
https://github.com/nmrugg/stockfish.js, GPL-3.0-or-later; see `Copying.txt`.
The original build integration (`build.js`, `scripts`, `package.json`) is included.

The corresponding upstream release binaries, also shipped by A.C.A.S at commit
`95c0d0014d6ca1bfcd17ffee37dc9d5e902ec764`, are under
`app/src/main/assets/maia/app/assets/engines/stockfish-18-lite-single/`.
Their SHA-256 values match the published v18.0.0 release asset digests:

- JS: `2278005057f381491f1c9bb3e44c9f5920b3a00bef9759e33cc6582769a1f1fe`
- WASM: `a8fbc05ec6920b56d7485826dcb02c5ffd2826bcbf751cf973046f237a9096f1`

The Lite network specified in `src/lite_nets.h` is `nn-9067e33176e8.nnue`;
upstream's `scripts/net.sh` fetches the network needed for a reproducible build
from the Stockfish network distribution service. The release's WASM embeds its
network. See the upstream repository and license for full corresponding-source
and redistribution requirements.
