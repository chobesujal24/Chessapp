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
