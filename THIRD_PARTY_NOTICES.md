# Third-party engine

The app depends on Stockfish Multiplatform 0.1.0, which bundles Stockfish 18 and its NNUE networks. Stockfish and the wrapper are licensed under GNU GPL version 3. Source and license:

- https://github.com/Axl-Lvy/Stockfish-Multiplatform/tree/v0.1.0
- https://github.com/official-stockfish/Stockfish/tree/sf_18
- https://www.gnu.org/licenses/gpl-3.0.html

Redistributors must comply with the applicable GPL terms, including corresponding-source and license-notice requirements. The bundled engine is used for standard chess and Chess960; variants use the configured external engine or the app's Kotlin fallback.

## Embedded local inference and speech

- llama.cpp b11960 (commit 8642541b255bfb5dc39cd351a178be09013a55d6), MIT: https://github.com/ggml-org/llama.cpp/blob/b11960/LICENSE
- sherpa-onnx 1.12.18, Apache-2.0: https://github.com/k2-fsa/sherpa-onnx/tree/v1.12.18 . The official static ONNX Runtime release may contain additional components including espeak-ng (GPL-3.0-or-later) and ONNX Runtime; distributors must inspect the exact AAR's licenses, provide required notices and corresponding source for GPL components, and comply with all applicable licenses.
- Apache Commons Compress 1.27.1, Apache-2.0: https://github.com/apache/commons-compress/blob/rel/commons-compress-1.27.1/LICENSE.txt

Model and voice weights are downloaded separately. Their licenses are independent of the runtime licenses; review each model's terms before use or redistribution. In particular LFM3 uses the LFM Open License, not the MIT llama.cpp license.
