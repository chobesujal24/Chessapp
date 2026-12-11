<p align="center">
  <img src="docs/assets/hero.svg" alt="A.C.A.S Chess — animated banner: a chessboard plays 1.e4 e5 2.Nf3 Nc6 3.Bc4 with drawn arrows, gliding pieces, a live eval bar and move readout, beside platform and engine logos" width="100%"/>
</p>

<p align="center">
  <b>A flagship chess studio for Android.</b> Live board sync, a real engine stack,<br/>
  human-like bots, and an on-device coach — Kotlin + Jetpack Compose, no account, no telemetry.
</p>

<p align="center">
  <a href="https://github.com/chobesujal24/Chessapp/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/chobesujal24/Chessapp?style=flat-square&color=2dd4bf&labelColor=0b0e14"/></a>
  <img alt="Android 7.0+" src="https://img.shields.io/badge/android-7.0%2B%20(API%2024)-3DDC84?style=flat-square&labelColor=0b0e14"/>
  <img alt="License GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-a5b4fc?style=flat-square&labelColor=0b0e14"/>
  <a href="https://github.com/chobesujal24/Chessapp/actions/workflows/android-pr.yml"><img alt="CI" src="https://img.shields.io/github/actions/workflow/status/chobesujal24/Chessapp/android-pr.yml?style=flat-square&label=CI&labelColor=0b0e14"/></a>
</p>

---

## Highlights

| | |
|---|---|
| **📡 Live Arena** — play on chess.com or lichess in the phone browser; A.C.A.S reads the board live (SPA-safe observer, reconnect-aware) with evaluation, hints and coach commentary. | **🧠 Fusion α** — the A.C.A.S personality blender: mandatory Maia policy + Stockfish tactical safety, top-p sampling, 11 personalities. Never raw Stockfish in a trench coat. |
| **🤖 Neural Maia & bots** — DoppelMaia on-device inference plus six character bots (250 → GM 2600) with clocks, premoves and chat banter. | **🎓 LFM3 coach** — local GGUF personas that comment on your moves, flag blunders and offer retry prompts — fully offline. |
| **♟️ Board studio** — visual editor with undo, paste-FEN and live legality diagnostics; 46 board themes, 8+ piece sets, EXIF-safe custom images. | **🌍 Variants** — nine rulesets verified against the lichess `chessops` ground truth, including Atomic, Crazyhouse and Racing Kings. |
| **🏆 Review & puzzles** — per-move quality badges with blunder classification, and an offline tactical puzzle bank. | **🔊 Sound & craft** — real open-source Lichess sound sets + CC0 packs, glassmorphism UI, floating dock, SHA-256-verified OTA updates. |

<p align="center">
  <img src="docs/assets/board-eval.svg" alt="Board with evaluation bar and a Fusion alpha suggestion" width="92%"/>
</p>

---

## Architecture

<p align="center">
  <img src="docs/assets/pipeline.svg" alt="Live engine and Fusion alpha pipeline" width="100%"/>
</p>

The UI drives a coroutine-safe state layer over five subsystems — native Stockfish, WASM Maia,
the Fusion blender, the live bridge and the local coach. **Kotlin ports are parity-checked against
live upstream sources**: the blender matches `Hakorr/Fusion`'s `blend.js` term-for-term, variant
rules match `chessops` numerically, Polyglot hashes match `python-chess` bit-for-bit, and the
bridge tracks the current chess.com / lichess DOM.

| Engine layer | Component | Source of truth |
|---|---|---|
| **Stockfish 19 Full / Lite** | Native JNI, UCI, NNUE | `official-stockfish/Stockfish` sf_19 |
| **Fusion α** | Policy + tactical blender | `Hakorr/Fusion` · `Psyyke/A.C.A.S` |
| **Neural Maia / DoppelMaia** | Human-like move prediction | `Psyyke/A.C.A.S` (GPL-3.0), Lc0 Maia weights |
| **LFM3 Coach** | GGUF chat coach + voice | `ggml-org/llama.cpp`, sherpa-onnx |
| **Polyglot books** | `.bin` + annotated `.epd` probes | canonical Zobrist (verified vs `python-chess`) |

---

## Getting started

**Install** — download `app-release.apk` from
[Releases](https://github.com/chobesujal24/Chessapp/releases/latest), install it, then add the
[permanent manifest URL](https://github.com/chobesujal24/Chessapp/releases/latest/download/manifest.json)
under **Settings → Advanced → Custom Update Manifest URL** to receive OTA updates.

**Build from source** — JDK 17+, Android SDK 36:

```bash
git clone https://github.com/chobesujal24/Chessapp.git
cd Chessapp
./gradlew :app:assembleDebug
```

> **📦 Release automation, keystore secrets and the update-manifest protocol** are documented in
> **[docs/release-signing.md](docs/release-signing.md)** — read it before cutting a release.

---

## Testing

| Suite | Status |
|---|---|
| Python regression — `python3 -m unittest discover -s tests -p "test_*.py"` | **41 / 41 OK** |
| Node — Maia · Fusion · bridge · worker trees (13 CI files) | **71 / 71 pass** |
| Legacy policy + training smokes | ✅ exit 0 (verified Lc0 export) |
| Gradle assemble + unit tests + instrumentation | GitHub Actions `android-pr.yml` |

---

## Credits & license

**GPL-3.0** — see `THIRD_PARTY_NOTICES.md` for full provenance.
· Stockfish 19 (GPL-3.0+, `official-stockfish/Stockfish`) · DoppelMaia / A.C.A.S assets (GPL-3.0,
`Psyyke/A.C.A.S`) · Fusion contract (`Hakorr/Fusion`) · Lichess sound sets sfx/8-bit/piano/sci-fi
(Enigmahack, **AGPLv3+**, per `lichess-org/lila` `COPYING.md`) · Kenney Audio (CC0) · llama.cpp (MIT)
· sherpa-onnx (Apache-2.0).

<br/>

<p align="center">
  <sub>Built with ♟️ for players who want their own board, their own engines and their own coach.</sub>
</p>
