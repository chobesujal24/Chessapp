# A.C.A.S. feature audit

This is a scoped comparison, not a claim of complete feature parity. Upstream changes over time.
Reference: https://github.com/Psyyke/A.C.A.S and https://acaschess.com/app/ (reviewed 2026-12-05).

## Available or partially available in this app

- Engine profiles, MultiPV, depth and time controls; actual capabilities depend on the selected backend. Native Stockfish is used for standard and Chess960, and the local variant search is not Fairy-Stockfish.
- Board arrows and opponent-move guesses, own-turn filtering, reverse-side mode, display delay, and ghost mode. Behavior and supported sites differ from the upstream browser userscript.
- Coach voice, analysis board, game review with variation exploration, and PGN/FEN import/export. Engine lines can now be copied with their FEN for study.
- A repertoire tool exists, but this is not the same as a Polyglot book reader.

## Important gaps / follow-up work

- Upstream supports many WASM engines and desktop-server capabilities; this app does not embed Lc0 or real Maia and its raw UCI WebSocket profile does not speak the upstream A.C.A.S JSON protocol.
- Upstream advertises Polyglot/EPD opening-book and `.pbin` personality imports, node-limited search, dynamic UCI option discovery, detailed move-reveal filters, and desktop screen capture/overlay. These are not established as equivalent app features. Do not label them supported until implemented and tested.
- Real-time sites and variants need device/site-specific testing; an overlay is not proof that board extraction, turn detection, or move quality is correct.
- The upstream Pena assistant has voice input and further conversational tools. This app has text questions and local GGUF output, not those complete upstream capabilities.

Engine assistance may violate online platform or event rules. Use analysis and coaching only where permitted, such as offline or private study.
