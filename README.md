<p align="center">
  <img src="docs/assets/hero.svg" alt="A.C.A.S Chess — your board, every engine, real coaching, on-device" width="100%"/>
</p>

<p align="center">
  <a href="https://github.com/chobesujal24/Chessapp/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/chobesujal24/Chessapp?style=for-the-badge&color=14b8a6"/></a>
  <img alt="Platform" src="https://img.shields.io/badge/platform-Android%207.0%2B%20(API%2024)-3DDC84?style=for-the-badge&logo=android&logoColor=white"/>
  <img alt="Engine" src="https://img.shields.io/badge/engine-Stockfish%2019-6366f1?style=for-the-badge"/>
  <img alt="License" src="https://img.shields.io/badge/license-GPL--3.0-f59e0b?style=for-the-badge"/>
  <img alt="Tests" src="https://img.shields.io/badge/tests-41%20Python%20%2B%2071%20Node%20-green?style=for-the-badge"/>
</p>

<h1 align="center">A.C.A.S Mobile</h1>

<p align="center">
  <b>A flagship chess studio for Android — live board sync, a real engine stack, human-like bots and an on-device coach.</b><br/>
  Built in Kotlin + Jetpack Compose. No account, no telemetry, everything runs on your phone.
</p>

<p align="center">
  <a href="#-feature-deck">Features</a> •
  <a href="#%EF%B8%8F-architecture">Architecture</a> •
  <a href="#-quick-start">Quick Start</a> •
  <a href="#-engines--ai">Engines & AI</a> •
  <a href="#-testing">Testing</a> •
  <a href="#-releases--signing">Releases</a> •
  <a href="#-credits--licenses">Credits</a>
</p>

---

## ✨ Feature Deck

<table>
<tr>
<td width="50%" valign="top">

**📡 Live Arena**
Play on chess.com or lichess in the phone browser — A.C.A.S reads the board live (SPA-safe observer, reconnect-aware), shows evaluation, hints and coach commentary with zero layout shake and configurable reveal delay.

**🧠 Fusion α**
The A.C.A.S/Fusion personality blender — Maia policy is mandatory, Stockfish alpha-beta is the tactical backbone, with top-p sampling, tactical safety and 11 personalities. Never raw Stockfish in a trench coat.

</td>
<td width="50%" valign="top">

**🤖 Neural Maia & Bot Roster**
DoppelMaia on-device inference (human-like moves at your level), plus six character bots from 250 to GM 2600 with banter chat bubbles — and a full bot-match studio with clocks, premoves and rematch flow.

**🎓 LFM3 Coach**
Local GGUF coach personas (Dani, Vektor, Viper, Korolev, Elena, David) that comment on your moves, flag blunders and offer retry prompts — all offline.

</td>
</tr>
<tr>
<td width="50%" valign="top">

**♟️ Board Studio & Editor**
A precise visual board editor with undo, paste-FEN, castling/ep/counters and live Stockfish legality diagnostics. 46 board themes (flat, walnut, frost, icy sea…), 8+ piece sets, custom board images with EXIF-safe import.

**🏆 Game Review & Puzzles**
Automatic blunder classification with per-move quality badges, and an offline tactical puzzle bank for pattern training.

</td>
<td width="50%" valign="top">

**🌍 Variants**
Nine variants with rules verified against the lichess `chessops` ground truth: Standard, Chess960, Crazyhouse, Atomic, Three-Check, King of the Hill, Horde, Antichess and Racing Kings.

**🔊 Sound & Craft**
Real Lichess sound sets (open-source, AGPL) plus Kenney CC0 packs, glassmorphism UI across 20 palettes, floating dock navigation, and OTA self-updates with SHA-256 verified manifests.

</td>
</tr>
</table>

<p align="center">
  <img src="docs/assets/showcase-studio.png" alt="Analysis Studio key art" width="48%"/>
  &nbsp;
  <img src="docs/assets/showcase-coach.png" alt="Coach experience key art" width="48%"/>
</p>

---

## 🏗️ Architecture

```mermaid
flowchart TD
    UI["Jetpack Compose UI<br/>Studio · Live Arena · Review · Tools"] --> VM["AcasMainViewModel<br/>coroutine-safe state"]
    VM --> ENG["Engine layer<br/>NativeStockfishClient · FusionStockfishClient<br/>UciPvTracker · UciSearchSettings"]
    VM --> MAIA["Maia / DoppelMaia<br/>WASM worker · MaiaMoveSampler"]
    VM --> LIVE["Live bridge<br/>AcasWebBridgeScripts · observers"]
    VM --> COACH["LFM3 coach<br/>llama.cpp GGUF · EmbeddedNeuralVoice"]
    ENG --> JNI["Stockfish 19 native<br/>Full + Lite NNUE"]
    UI --> DATA["Data layer<br/>DataStore prefs · Room · PGN/Polyglot/FEN"]
    UI --> AUDIO["ChessSoundEngine<br/>SoundPool · Lichess & CC0 packs"]
```

**Kotlin ports are parity-checked against live upstream sources** — the Fusion blender matches `Hakorr/Fusion`'s `blend.js` term-for-term, variant rules match `chessops` (verified numerically), the Polyglot book hashes bit-for-bit against `python-chess`, and the live bridge tracks current chess.com/lichess DOM.

---

## 🚀 Quick Start

**Get the app**
1. Grab the latest `app-release.apk` from [Releases](https://github.com/chobesujal24/Chessapp/releases/latest) and install it (allow unknown sources).
2. Open **Settings → Advanced → Custom Update Manifest URL** and paste the [permanent manifest URL](https://github.com/chobesujal24/Chessapp/releases/latest/download/manifest.json) to receive OTA updates.

**Build from source**
```bash
git clone https://github.com/chobesujal24/Chessapp.git
cd Chessapp
./gradlew :app:assembleDebug      # JDK 17+, Android SDK 36
```

> Full release automation, keystore setup and the update-manifest protocol live in the
> **[📦 Release & Signing Guide](docs/release-signing.md)**.

---

## 🧩 Engines & AI

| Component | What it is | Source of truth |
|---|---|---|
| **Stockfish 19 Full / Lite** | Native JNI engine with NNUE, UCI-compliant | `official-stockfish/Stockfish` sf_19 via `lichess-org/dart-multistockfish` |
| **Fusion α** | Personality blender: Maia policy + SF tactical safety, top-p sampling | `Hakorr/Fusion` (`blend.js`, `options.js`) + `Psyyke/A.C.A.S` |
| **DoppelMaia / Maia 3** | Human-like move prediction & self-play training | `Psyyke/A.C.A.S` (GPL-3.0), Lc0 Maia weights |
| **LFM3 Coach** | Local GGUF chat coach with personas & voice | `ggml-org/llama.cpp`, sherpa-onnx TTS |
| **Polyglot books** | Opening book probe (`.bin` + annotated `.epd`) | Canonical Polyglot Zobrist (verified vs `python-chess`) |

---

## 🧪 Testing

| Suite | Command | Status |
|---|---|---|
| Python regression | `python3 -m unittest discover -s tests -p "test_*.py"` | **41 / 41 OK** |
| Node (Maia · Fusion · bridge · workers) | `node --test <13 CI files>` | **71 / 71 pass** |
| Legacy policy smoke | `node third_party/acas_maia/tests/legacy-policy-smoke.mjs` | ✅ exit 0 |
| Legacy training smoke | `node third_party/acas_maia/tests/legacy-training-smoke.mjs` | ✅ exit 0 (verified Lc0 export) |
| Gradle + device tests | GitHub Actions `android-pr.yml` (assemble, unit tests, instrumentation) | CI-only |

---

## 📦 Releases & Signing

APK releases are built and published automatically from `main` — signed, with a SHA-256-verified
`manifest.json` for in-app OTA updates. Keystore secrets, version-code offsets, the optional CDN
proxy and the phone-side update flow are documented step-by-step in
**[docs/release-signing.md](docs/release-signing.md)**.

---

## 📜 Credits & Licenses

- **Stockfish 19** — GPL-3.0-or-later, `official-stockfish/Stockfish`. Sources in `third_party/stockfish19`.
- **DoppelMaia / A.C.A.S assets** — GPL-3.0, `Psyyke/A.C.A.S`. Sources in `third_party/acas_maia`.
- **Fusion engine contract** — `Hakorr/Fusion` (GPL-3.0).
- **Lichess sound sets** (sfx, 8-bit, piano, sci-fi) — Enigmahack, **AGPLv3+**, per `lichess-org/lila` `COPYING.md`. Unmodified, merely aggregated; see `THIRD_PARTY_NOTICES.md`.
- **Kenney Audio** sound packs — CC0 1.0.
- **llama.cpp** (MIT) · **sherpa-onnx** (Apache-2.0) · **chessops** ground-truth verification (GPL-3.0).

App code: **GPL-3.0** — see `THIRD_PARTY_NOTICES.md` and `docs/licenses/AGPL-3.0.txt` for full provenance.

<p align="center">
  <sub>Built with ♟️ for players who want their own board, their own engines and their own coach — in their pocket.</sub><br/>
  <img src="docs/assets/hero.svg" alt="" width="55%" opacity="0.9"/>
</p>
