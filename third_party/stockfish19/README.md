# Stockfish 19 source and modifications

The `full` and `lite` directories are derived from lichess-org/dart-multistockfish
commit `94b39d644267e0c5599569d8f7a0dae37d3f2c9f`, GPL-3.0-or-later:
https://github.com/lichess-org/dart-multistockfish/tree/94b39d644267e0c5599569d8f7a0dae37d3f2c9f
They contain its Stockfish 19 sources, private I/O and shim. The Lite source uses
the P_hm feature patch and included `nn-61e7af4bb97d.nnue`; Full uses
`nn-1a298aa575a0.nnue`, retrieved and SHA-256 checked by `app/build.gradle.kts`.
The upstream patch descriptions are copied in FULL-UPDATING.md and LITE-UPDATING.md.

Local changes: each `src/nnue/network.cpp` throws instead of calling `exit()`
when the network is unavailable. The shim catches this exception so that the
failure need not terminate the host process. JNI integration is in
`app/src/main/cpp/stockfish_jni.cpp`, builds in `CMakeLists.txt`, and the Kotlin
UCI host is `NativeStockfishClient.kt`. Other upstream fatal exits have not been
removed; resource exhaustion and device-specific native failures still need
careful testing. GPLv3 is in `LICENSE` and bundled in the app assets.
