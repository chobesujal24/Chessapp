# Stockfish 19 upgrade investigation

Current bundled engine remains Stockfish Multiplatform 0.1.0 / Stockfish 18. It
is not Stockfish 19. Do not remove it or relabel it until replacements have been
integrated and verified on Android.

* Official Stockfish 19 native Android ARM64 and ARMv7 binaries and source:
  https://github.com/official-stockfish/Stockfish/releases/tag/sf_19
  (`edb0d9db6731067ec50ce619ff372b463bc4dd5d`). Official release assets have
  embedded NNUE and are roughly 80 MB compressed per architecture.
* Stockfish.js 19.0.1 offers a separate lighter P_hm network (~1.8 MB for
  single-thread WASM); it is not the official full native Android engine and is
  materially weaker. https://github.com/nmrugg/stockfish.js/tree/v19.0.1
* The existing `fr.axl-lvy:stockfish-multiplatform` v0.1.1 still embeds
  Stockfish 18. Merely changing its version or engine label is not an upgrade.
* Replacing it needs an Android native 19 UCI/JNI transport, a real Lite backend,
  selection/migration, GPLv3 corresponding-source and network notices, secure
  asset acquisition, per-ABI packaging, cancellation and multi-PV validation.
  Test on ARM64, ARMv7 and x86/x86_64 (or clearly disclose unsupported targets),
  including Android W^X/16 KB pages, backgrounding, engine crash/restart,
  Chess960 castling and book/history, move review, and stop/new-position races.
* Android runtime and emulator are unavailable in the current workspace. Host
  WASM tests alone do not establish that either engine works in this app on a
  phone; silently replacing a working JNI engine or claiming a full 19 build
  under those conditions would be misleading.
