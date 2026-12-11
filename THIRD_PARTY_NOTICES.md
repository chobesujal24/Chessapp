# Board texture

The current frost texture `app/src/main/res/drawable-nodpi/btex_frost.webp`
comes from the AI-generated `assets/board_frost_generated.png`, resized and
edge-blended by `scripts/generate_board_textures.py`. It is an approximation,
not Chess.com artwork.

The previously used source image `assets/board_snow004_cc0.jpg` is ambientCG
**Snow004**, dedicated to the public domain under
[CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/):
https://ambientcg.com/view?id=Snow004 and https://docs.ambientcg.com/license/ .
The source image `assets/board_snow004_cc0.jpg` was obtained from the
[ambientCG material mirror](https://github.com/zuujis-cc0/ambientcg-materials-snow/blob/9de9ccb203c4b4712b57ae6e6a45efa96f99e900/Snow004/1K-JPG/Snow004_1K-JPG_Color.jpg)
(SHA-256 `b60fcabb3f85a85235ed6b9dbea96f4ec4af6ede8ff5db8c3dff9c2a58102217`).
This prior source is retained for reproducibility and is not used by the current frost generator.

# Third-party engine

The app bundles native Stockfish 19 Full and Stockfish 19 Lite based on lichess-org/dart-multistockfish commit `94b39d644267e0c5599569d8f7a0dae37d3f2c9f`. Stockfish is GPL-3.0-or-later. Both modified engine sources and the Lite P_hm NNUE are in `third_party/stockfish19`; the full NNUE is fetched at build time and packaged in the APK. The GPL text is also packaged as `stockfish/COPYING.txt`.

- Corresponding modified source and build integration: this repository, `third_party/stockfish19` and `app/src/main/cpp`.
- Upstream adapter and modifications: https://github.com/lichess-org/dart-multistockfish/tree/94b39d644267e0c5599569d8f7a0dae37d3f2c9f
- Upstream Stockfish 19: https://github.com/official-stockfish/Stockfish/tree/sf_19
- Full NNUE `nn-1a298aa575a0.nnue` SHA-256 `1a298aa575a085434d29027978dc36867fe9c5bcea9376654b7a8eba1e52dfc2`: https://tests.stockfishchess.org/api/nn/nn-1a298aa575a0.nnue
- Lite NNUE `nn-61e7af4bb97d.nnue` SHA-256 `61e7af4bb97d51eeeb25d322916f86513b5cd3a827ce189c98c6e31946f99e5b`; the P_hm patch is documented in `third_party/stockfish19/LITE-UPDATING.md`.
- GPL text: https://www.gnu.org/licenses/gpl-3.0.html

Redistributors must comply with all GPL requirements, including providing corresponding source, network weights and license notices. The app's JNI integration and one local failure-handling change are described in `third_party/stockfish19/README.md`. Android device behavior and resource limits must be verified independently.

## Embedded local inference and speech

- llama.cpp b11960 (commit 8642541b255bfb5dc39cd351a178be09013a55d6), MIT: https://github.com/ggml-org/llama.cpp/blob/b11960/LICENSE
- sherpa-onnx 1.12.18, Apache-2.0: https://github.com/k2-fsa/sherpa-onnx/tree/v1.12.18 . The official static ONNX Runtime release may contain additional components including espeak-ng (GPL-3.0-or-later) and ONNX Runtime; distributors must inspect the exact AAR's licenses, provide required notices and corresponding source for GPL components, and comply with all applicable licenses.
- Apache Commons Compress 1.27.1, Apache-2.0: https://github.com/apache/commons-compress/blob/rel/commons-compress-1.27.1/LICENSE.txt

Model and voice weights are downloaded separately. Their licenses are independent of the runtime licenses; review each model's terms before use or redistribution. In particular LFM3 uses the LFM Open License, not the MIT llama.cpp license.

## DoppelMaia and Maia 3 runtime

The Android assets under `app/src/main/assets/maia` include modified DoppelMaia and Maia 3 JavaScript from Psyyke/A.C.A.S at commit `95c0d0014d6ca1bfcd17ffee37dc9d5e902ec764`, GPL-3.0: https://github.com/Psyyke/A.C.A.S/tree/95c0d0014d6ca1bfcd17ffee37dc9d5e902ec764 . The GPL text is packaged as `maia/ACAS-GPL-3.0.txt`; the original selected sources are in `third_party/acas_maia`. Modifications and the Android host code are in this repository. Redistributions must meet all applicable corresponding-source and notice requirements.

# Sound packs

## Lichess sound sets (sfx, nes, piano, futuristic)

The app bundles 32 Ogg Vorbis sound files in `app/src/main/res/raw/` named
`sfx_*`, `nes_*`, `piano_*` and `futuristic_*`. They come from the Lichess
project's `public/sound/{sfx,nes,piano,futuristic}` sets:

- Source: https://github.com/lichess-org/lila (files under `public/sound/`)
- Author: [Enigmahack](https://github.com/Enigmahack)
- License: **AGPL-3.0-or-later**, per lila's `COPYING.md` ("Exceptions (free)"
  table). The full license text is packaged as `docs/licenses/AGPL-3.0.txt`.
- Files are redistributed **unmodified**, as separate works merely aggregated
  with this application (AGPL §5). The corresponding source of each sound is
  the sound file itself.

Event mapping: `Move→move`, `Capture→capture`, `Castles→castle`, `Check→check`,
`Confirmation→promotion`, `Checkmate→game_end`, `Berserk→brilliant`,
`Error→illegal`. The source sets ship no `Castles` sample, so `*_castle.ogg`
reuses each set's `Move` sample.

**Deliberately not bundled:** Lichess's default `standard` sound set and the
`thud`, `woodland`, `instrument`, `robot`, `other` sets fall under the
"The other sounds in public/sound" bullet of lila `COPYING.md`'s
**"Exceptions (non-free)"** section — they are not open source and must not be
redistributed. The `lisp` set is CC BY-NC-SA 4.0 (NonCommercial) and is also
not bundled. If any of these sets are desired later, they need a separate
permission from their authors.

## Kenney-derived WAV packs (wood_classic, tournament_crisp, soft_studio)

Generated by `scripts/generate_move_sounds.py` from
[Kenney Audio](https://kenney.nl) (CC0 1.0), vendored in
`third_party/kenney-audio` (see `third_party/kenney-audio/README.md`).
Run `python3 scripts/generate_move_sounds.py --verify` to reproduce and
byte-verify the WAVs in `app/src/main/res/raw/`.

- chess.js: BSD-2-Clause; copyright and full notice appear in `maia/app/assets/engines/libraries/chessjs/chess.js`.
- ONNX Runtime Web 1.31.1: MIT; license and third-party notices in `maia/app/assets/engines/lc0/dist/` (source: https://github.com/microsoft/onnxruntime).
- TensorFlow.js WebGPU: Apache-2.0 and bundled dependency notices in `maia/tools/doppelmaia/training-runtime/` (source: https://github.com/tensorflow/tfjs).

- Lc0 v0.32.1 WebAssembly converter from A.C.A.S: GPL-3.0-or-later. Corresponding source, submodule and the upstream build integration are under `third_party/lc0-web`; the GPL text is also packaged in `maia/app/assets/engines/lc0/dist/LC0-COPYING`.
- Bundled original Maia 1100–1900 weights: CSSLab/maia-chess, GPL-3.0, https://github.com/CSSLab/maia-chess . Maia 2200 is by CallOn84/LeelaNets, GPL-3.0, https://github.com/CallOn84/LeelaNets . Exact weights are from A.C.A.S at the pinned revision.

The Maia 3 base weights are not packaged; the user may import them or explicitly download the pinned A.C.A.S ONNX. Its use and redistribution terms are independent of the runtime. The original Maia 3 code and models are published by CSSLab under AGPL-3.0: https://github.com/CSSLab/maia3 . Review all applicable licenses and corresponding-source obligations before distribution.

## Fusion α port (work in progress)

The Fusion α Kotlin blend and personality feature code is derived from
[Psyyke/A.C.A.S](https://github.com/Psyyke/A.C.A.S) and
[Hakorr/Fusion](https://github.com/Hakorr/Fusion), licensed under GPL-3.0.
The modified code is in `app/src/main/java/com/example/chess/FusionBlender.kt`
and `FusionMoveFeatures.kt`. The GPL-3.0 license text is packaged as
`maia/ACAS-GPL-3.0.txt`. Distributors must comply with applicable license,
notice, and corresponding-source requirements.

The bundled Stockfish 18 Lite Single WebAssembly engine is Stockfish.js v18.0.0,
GPL-3.0-or-later. Its binary hashes, exact upstream source, build files and Lite
network provenance are documented in `third_party/stockfish18-wasm/PROVENANCE.md`;
the GPL text is in `third_party/stockfish18-wasm/Copying.txt`. Fusion uses these
assets through a dedicated WebView worker; Android device validation is pending.

# README artwork

## Cburnett chess piece vectors (docs/assets/hero.svg, docs/assets/board-eval.svg)

The chess piece geometry embedded in the README banner and analysis diagram is
the canonical Cburnett SVG chess piece set by Colin M.L. Burnett, taken from the
Wikimedia Commons standard chess pieces as vendored by `lichess-org/lila`
(`public/piece/cburnett/`, GPL-2.0-or-later). It is used here under the GPL-2+
terms, which are compatible with this repository's GPL-3.0 license. Piece fills
and strokes are unmodified; pieces are placed via `<symbol>`/`<use>` embedding.

## Starfield background GIF (docs/assets/hero.svg)

The animated starfield embedded in the README banner is the project-supplied
`giphy.gif` (480x480, 27 frames, PI-SLICES), used as a background layer via a
data URI. The source watermark region is cropped out by the layout clip; the
gif itself is unmodified and unredistributed outside the hero SVG.

## Poppins ExtraBold (docs/assets/hero.svg wordmark outlines)

The A.C.A.S CHESS wordmark is drawn as outlines from Poppins ExtraBold
(Copyright 2020 The Poppins Project Authors, SIL Open Font License 1.1;
license text in `docs/assets/build/fonts/OFL.txt`). Only the glyph outlines
for the wordmark string are embedded; the font file itself is used by the
asset builder and is redistributed under the OFL terms.

## Vendor logo marks (docs/assets/build/logos/)

The hero chip logos are unmodified vector marks from two open collections,
stored under `docs/assets/build/logos/`:

- `android.svg`, `kotlin.svg` — from **devicon** (https://github.com/devicons/devicon),
  MIT License, Copyright (c) 2015 Gil Barbara.
- `jetpackcompose.svg`, `lichess.svg`, `chessdotcom.svg`, `onnx.svg`,
  `webassembly.svg`, `ollama.svg` — from **Simple Icons**
  (https://github.com/simple-icons/simple-icons), CC0 1.0 Universal
  (public domain dedication). Brand names and marks belong to their
  respective owners; their use here is descriptive (identifying the
  platforms and formats the app supports).

The Stockfish chip uses the Stockfish project's fish logo silhouette
(flat single-colour rendering of the artwork from the macOS Stockfish app
icon SVG, distributed in the `lucky-yoolk/icons-flat-osx` collection). It is
reproduced here only to identify the Stockfish engine the app bundles;
Stockfish is GPL-3.0-or-later and the name and mark belong to the Stockfish
project. Neural Maia, Fusion α and the LFM3 Coach use the project's own
simplified marks (`engineMarks()` in the asset builder); no official vector
mark was available for them in the sources above.

## README asset pipeline (docs/assets/build/)

`docs/assets/build/` contains the generator for `hero.svg` and
`board-eval.svg`: `build.cjs` composes the Cburnett pieces (`pieces/`),
Poppins outlines (`fonts/`), vendor logos (`logos/`) and the starfield gif
(`starfield.gif`) into the final SVGs. The hero's game animation (1.e4 e5
2.Nf3 Nc6 3.Bc4) is driven by one phase table that emits both the CSS
keyframes and frozen snapshots (`node build.cjs --frame <t>`), which
`render.cjs` rasterizes to PNG for the visual verification gate. The gif is
the project-supplied `giphy.gif` (PI-SLICES), used as an embedded background
layer with its watermark region cropped by the layout clip.
