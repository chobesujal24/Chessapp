# A.C.A.S. feature audit

This is a scoped comparison, not a claim of complete feature parity. Upstream changes over time.
Reference: https://github.com/Psyyke/A.C.A.S and https://acaschess.com/app/ (reviewed 2026-12-05).

## Available or partially available in this app

- Engine profiles, MultiPV, depth and time controls; actual capabilities depend on the selected backend. Native Stockfish is used for standard and Chess960, and the local variant search is not Fairy-Stockfish.
- Board arrows and opponent-move guesses, own-turn filtering, reverse-side mode, display delay, and ghost mode. Behavior and supported sites differ from the upstream browser userscript.
- Coach voice, analysis board, game review with variation exploration, and PGN/FEN import/export. Engine lines can now be copied with their FEN for study.
- A repertoire tool exists, but this is not the same as a Polyglot book reader.

## Important gaps / follow-up work

- Upstream supports many WASM engines and desktop-server capabilities; the app has a limited Lc0 converter and original Maia policy inference rather than the complete upstream Lc0 engine UI, and supports an imported or downloaded Maia 3 network and its raw UCI WebSocket profile does not speak the upstream A.C.A.S JSON protocol.
- Upstream advertises Polyglot/EPD opening-book and `.pbin` personality imports, node-limited search, dynamic UCI option discovery, detailed move-reveal filters, and desktop screen capture/overlay. These are not established as equivalent app features. Do not label them supported until implemented and tested.
- Real-time sites and variants need device/site-specific testing; an overlay is not proof that board extraction, turn detection, or move quality is correct.
- The upstream Pena assistant has voice input and further conversational tools. This app has text questions and local GGUF output, not those complete upstream capabilities.

Engine assistance may violate online platform or event rules. Use analysis and coaching only where permitted, such as offline or private study.

### Engine and update behavior

Engine profiles form a priority/fallback chain, not independent simultaneous analyses: raw UCI WebSocket, Lichess cloud cache, supported native Stockfish, then Kotlin search. Disabling all profiles still permits the Kotlin fallback. MultiPV arrows represent alternatives from the selected source, not separate engines. The human-style profile enables an additional heuristic prediction; it is not a Maia neural network and its rating/confidence are not calibrated. DoppelMaia's older style settings influence the heuristic, but do not alter Stockfish's principal variation. When an imported base or trained neural Maia 3 model is selected it replaces that heuristic prediction, subject to standard-chess and runtime availability. The neural prediction can target the current side to move or, when available, the reply after the leading move; the heuristic retains its original behavior. On the Studio overlays sheet, Human prediction and Opp Guess independently control their respective arrows; identical predictions are drawn once. Live uses the same arrow selection. Ghost mode suppresses overlays and freshness checks suppress stale board evaluations. Website detection and rendering remain dependent on the site's DOM and have not been device-verified.

The release workflow uses intentionally authored `release-notes.txt` (one user-facing note per line), or an empty changelog when absent. It never derives notes from Git subjects. The app additionally filters common Git metadata from old manifests. APK updates require a valid SHA-256 from the manifest before being offered for installation; this checks integrity against the manifest, not authenticity of a compromised manifest. OTA assets retain their existing optional-checksum behavior. Missing content length is shown as indeterminate progress.

### DoppelMaia game-based style learning

Upstream's [DoppelMaia](https://acaschess.com/tools/doppelmaia/) imports player games and trains a Maia 3 model or adapter, with game-level validation and export to ONNX or Lc0 (depending on model). Its original Maia training uses a compatible Lc0 base network; full Maia 3 training needs WebGPU. Maia 3 base import and legal-move inference, plus a tiny CPU-adapter training/save/inference run, passed Android x86_64 emulator tests; WebGPU full-transformer training, real game-service connections, and real-device performance have not been verified. Original Maia/Lc0 imitation training and bundled weights are included experimentally and passed host CPU smoke tests, but require a WebView with the newer cross-origin isolation allowlist for Android; Maia 3 opening, pawn-shape and editable personality objectives are exposed. Some upstream data, report and engine controls and Maia 2 remain unsupported. The Maia 3 base model must be downloaded explicitly or imported; it can be used directly for predictions or as the basis of training.

The separate, older heuristic style editor fits two smoothed preferences from explicitly selected-player legal PGN moves: capture and check choices relative to positions where those moves were available. It only changes aggression and tactical sharpness in the existing profile; it is not a neural model or an accuracy-validated imitation. It rejects unsupported variants and invalid games, deduplicates move sequences, requires two games/20 moves, and limits inputs to 200 games/2 MB. Other profile parameters are left to the user. The original games are not stored or uploaded by this flow. Comparisons to upstream's held-out neural-model results would be inappropriate.

Studio and Live evaluation bars now use an independent Stockfish 19 Full search (2-second budget, no depth cap), while AI Lab controls arrow analysis. Game Review uses Stockfish 19 Full with selectable Fast/Balanced/Thorough/Deep per-position budgets (0.4/1.5/5/15 seconds), two requested lines and no depth cap. Gap-based Great labels require two comparable completed lines; review stops if the native engine is unavailable. Fusion ranks matching local Stockfish lines with Maia probabilities and is not used with cloud, external or Kotlin fallback results. Search depth is device-dependent.
