# Pre-Release Architecture, UX & Parity Audit — PR #49

Scope: `chobesujal24/Chessapp` PR #49 (head `5f9b68c`, 36 files, +1119/−189) audited on session
branch `arena/10c29aa5-chessapp` (base `71d4a54`). Fixes from this audit are commit `a4eab27`.
Auditor role: Principal Mobile Architect / Product-UX Lead. Date: 2026-12-10.

---

## 1. Executive Verdict & Release Readiness

**Verdict: SHIP-AFTER-FIXES — the blocking fixes are implemented on this branch
(`a4eab27`); the remaining gate is a physical-device pass that cannot run in this environment.**

Rationale:

- The PR's engineering discipline is genuinely high: untrusted WebView input is validated
  (`FenValidation.parse`/`reconcileObservedPosition`), the bridge is origin-allowlisted
  (`WebMessageListener` + `LiveOriginPolicy`), the injection script is idempotent
  (`__ACAS_BRIDGE_INSTALLED__`), and A.C.A.S. parity (`searchmoves`, `Always My Turn`
  precedence, `Only Calculate Own Turn`, `go nodes` / `go depth 100`) is preserved and
  covered by contract tests.
- However, the live toggle layer had a real stale-job class (F1–F4 below): six policy
  toggles cancelled only a subset of the three live jobs (`liveEvalJob`, `liveBarJob`,
  `neuralLiveJob`). Because a toggle does not change the board FEN, every FEN guard in
  `evaluateLiveFen`/`collect` passes for an in-flight job, so a stale Maia prediction or
  eval-bar search could publish over the just-cleared state — precisely under bullet time
  controls where users toggle mid-move. Two more toggles (`setShowPremoveArrow`,
  `setShowOpponentMoveGuess`) gate off-turn searches via `LiveSearchPolicy.shouldSearchLiveTurn`
  but never re-ran the policy at all (F2).
- The custom-board pipeline is correct for PNG/JPEG/WebP + 20 MB + downscale, but EXIF
  orientation was JPEG-only (F5), and ~26 MB of full-board bitmaps were pinned for process
  lifetime next to WebView + native engines (F6).
- PR #49 itself admits no physical-device latency/thermal measurement was taken. That, plus
  an unrun Gradle/instrumented suite, is the only thing still between this branch and release.

Not blocking (roadmap): Game Review calibration gaps (§3) — the review is honest and coherent,
but its Brilliant/accuracy/Elo semantics are not yet tournament-grade.

## 2. Prioritized Findings Matrix

| # | Severity | Area | File / Symbol | User impact | Action |
|---|----------|------|---------------|-------------|--------|
| F1 | **High** | Live state machine | `AcasMainViewModel.setOnlyCalculateOwnTurn`, `setLiveAlwaysMyTurn`, `setLiveOnlyTopMoves`, `setReverseSideMode` (cancelled only `liveEvalJob`); `setMovesOnDemand`, `applyLowLatencyPreset`, `onWebViewBoardPress` illegal path (missed `liveBarJob`) | Under bullet, a toggle mid-search lets a stale neural/bar/main job publish over the cleared state (FEN guards pass — same FEN). Wrong arrows/eval until next move; wasted battery/heat. | **Fixed** — `cancelLiveAnalysisJobs()` cancels all three jobs and clears `liveBarTarget`/`neuralLivePredictionFen`/`neuralLiveRequestedAnchor`; used in every reset/toggle/restart path. |
| F2 | **High** | Live state machine | `AcasMainViewModel.setShowPremoveArrow`, `setShowOpponentMoveGuess`; `LiveSearchPolicy.shouldSearchLiveTurn` | Enabling premove/opponent-guess with "Only Calculate Own Turn" during opponent's turn shows nothing until the next board event; disabling leaves an in-flight off-turn search running. | **Fixed** — both toggles now cancel jobs and restart the live policy (`evaluateLiveFen`) after a bounded settings wait, like the other toggles. |
| F3 | **Medium** | Live state machine | `AcasMainViewModel.setLiveOnlyTopMoves` (`?: return@launch`, `!= enabled) return@launch`) | On a settings-wait timeout or racing write the overlay stayed cleared with no evaluation until the next board event. | **Fixed** — restart always proceeds; `evaluateLiveFen` reads the settings current at launch. |
| F4 | **Medium** | Live state machine | `settings.first { … }` waits in `setMovesOnDemand`, `setOnlyCalculateOwnTurn`, `setLiveAlwaysMyTurn`, `setReverseSideMode` (unbounded) | A failed/slow preference write suspends the restarting coroutine forever (leak), inconsistent with the bounded pattern in `applyLowLatencyPreset`. | **Fixed** — all toggle waits bounded with `withTimeoutOrNull(1_000)`. |
| F5 | **Medium** | Custom board import | `CustomBoardImageImporter.copyToPrivateWebp` (EXIF branch gated on `image/jpeg`) | PNG/WebP with EXIF orientation (e.g. iOS photo exports) import rotated. | **Fixed** — orientation handling applies to all supported MIME types, `runCatching` fallback to no rotation. |
| F6 | **Medium** | Memory hygiene | `BoardTextureAtlas` (`icyBoard`, `fullBoardBitmap`), `AcasMainViewModel.onLowMemoryPressure` | Icy Sea (1600² ≈ 10 MB) + custom (≤2048² ≈ 16 MB) bitmaps held for process lifetime beside WebView and native engines — widens the LMK kill window on 3–4 GB devices. | **Fixed** — `BoardTextureAtlas.evictFullBoardCaches()` called from `onLowMemoryPressure` (also reached via `TRIM_MEMORY_RUNNING_CRITICAL` in `LiveArenaScreen`); lazy re-decode on next draw. |
| V1 | — | Live state machine | `selectLiveSite`, `onWebViewUrlChanged`, `evaluateLiveFen`, `clearedForDisconnect`, `clearedForAnalysisPause`, `onWebViewBoardStatus` | (claimed) demand cleared on site/game change | **Verified healthy** — every transition path nulls `demandSquare`; `evaluateLiveFen` also drops demand when the FEN changes (`demandSquare = if (it.detectedFen == fen) it.demandSquare else null`); board-loss routes through `disconnectLiveSession`. No orphaned demand path found. |
| V2 | — | WebView bridge | `AcasWebBridgeScripts` (`__ACAS_BRIDGE_INSTALLED__`, `attachBoardObserver`, `scheduleScan`) | double-injection / duplicate listeners on SPA navigation | **Verified healthy** — re-injection short-circuits to `__ACAS_SCAN_NOW__()`; board observers disconnect on swap; 16 ms coalescing + trailing scan avoids starvation; 1800 ms fallback respects `document.hidden`. |
| V3 | — | A.C.A.S. parity | `UciSearchSettings.goCommand`, `LiveSearchPolicy.liveSearchPosition`/`shouldSearchLiveTurn`, `MultiEngineCoordinator.evaluatePositionStream(restrictedMoves=…)` | feature parity regressions | **Verified healthy** — `go nodes N [movetime]` replaces depth; else `go movetime M [depth]`; else `go depth 100`; `searchmoves` regex-filtered and passed to native (`NativeStockfishClient:388`), remote WS (`PersistentUciWsClient:545`), Fusion (`FusionStockfishClient:80` + `restrictedMoves`), with no raw-Stockfish fallback for restricted/hypothetical searches. `movesOnDemand` takes precedence over `alwaysMyTurn` (`s.liveAlwaysMyTurn && !s.movesOnDemand`); premove/opponent-guess keep off-turn hints through `offTurnPredictions`. |
| V4 | — | Bullet races | `evaluateLiveFen` job body, `LiveArenaScreen.liveDelayPending`, `onWebViewBoardPress` | stale overlay frames | **Verified healthy** — jobs cancel-before-relaunch and double-guard `detectedFen` + `demandSquare/demandSequence` in `collect`; reveal delay initializes synchronously per position (no stale-hint frame); press events reconcile the observed FEN before any search. |
| V5 | — | Custom board / Icy Sea rendering | `ChessgroundBoardCanvas`, `AcasToolsScreen` previews, `Color.kt` | stretched/blank boards, dark-mode contrast | **Verified healthy** — full-board image drawn once and per-square tints/procedural finish skipped when present (both live canvas and gallery previews); `custom_image` uses Icy Sea palette (light `0xFFDDEBEF`/dark `0xFF5984A0`, contrast ≈ 4:1 for white pieces on dark squares, ≈ 17:1 for black on light); safe `board_*` filename regex; decode failure falls back to procedural painter (never blank). |
| R1 | Low | Game Review | `GameReviewAnalyzer.estimateGameElo`, `computeAggregateAccuracy` | players comparing to chess.com/Lichess numbers | Roadmap §3 — label or drop; do not imply cross-platform comparability. |
| R2 | Low | Game Review | `classifyPly` Brilliant/Great gates | shallow-search "brilliancies" on forced moves | Roadmap §3 — exclude forced moves; matched-depth tier-stability pass. |
| R3 | Low | Architecture | `AcasMainViewModel` (6305 lines), ad-hoc job/anchor fields, source-literal contract tests | velocity: every live feature touches a god object; refactors break literal tests | Roadmap §4 of report — extract `LiveSessionController`; fold job/anchor fields into one `LiveAnalysisSession` with `reset()/cancelAll()` (this audit's helper is the first step). |

## 3. Game Review & UX Roadmap (player-first, opinionated)

**What is genuinely strong (keep):**
- EPL-first classification with documented thresholds; the Lichess-parameterized accuracy
  curve (`103.1668·e^(−4.3544·EPL) − 3.1669 + 1`) and expected-points logistic
  (`0.00368208`) match Lichess' model family.
- Forced-move chain derivation (`deriveForcedMoveEval`) — one engine call per chain.
- Horizon-parity guard: the exact top move never gets phantom EPL from 1-ply depth jitter;
  later-discovered mates don't retroactively "zero" a loss — honest.
- Continuous opening theory (ECO prefixes, transpositions, custom Polyglot/EPD) with the
  theory-exit ply never speed-capped; book-exit accuracy jitter is the classic review bug
  and this code explicitly avoids it.
- Selective MultiPV-2 probes only when Great(!) is arithmetically possible (`needsSecondLine`)
  — cheap, principled, and correct.
- Centipawn backstops (crushing/hopeless positions) prevent "slip in a +7 game = blunder".

**Where a serious player will spot gaps (fix in order):**
1. *Tier-boundary jitter*: before/after scores come from searches at possibly different
   depths/times (QUICK 250 ms → MAXIMUM 8 s; book plies at d16/350 ms). Moves near a tier
   boundary can flip labels between runs. → **Quick win**: re-search both positions at
   matched depth when `|EPL − boundary| < 0.02`.
2. *Brilliant on forced lines*: `isMaterialSacrifice` + `EPL ≤ 0.02` can mint !! where the
   "sacrifice" is the only move. → **Quick win**: pass `isForcedMove` into `classifyPly`
   (single legal reply, or single PV-1 continuation).
3. *Accuracy semantics*: the volatility-weighted arithmetic+harmonic blend is defensible but
   bespoke. → **Quick win**: copy audit — label as "expected-points accuracy", 1 decimal.
4. *Estimated Elo*: banded heuristic, 30 % opponent blend, explicitly uncalibrated — and
   (verified) not rendered in the review workspace. → **Quick win**: either surface as
   "Estimated ≈ NNN" chip or remove the compute.
5. *No criticality escalation / tablebase awareness / draw-claim nuance*. → **Deep work**:
   criticality sampling (double the budget on swingy plies), win-rate calibration against a
   rated corpus (isotonic/Platt over Stockfish+Maia self-play), Maia-fusion win probability
   for "human-likeness" scoring, tablebase-aware endgame labels, and a side-by-side
   confusion study against chess.com/Lichess reviews of the same 20 games before any
   "Game Rating" claim ships.

## 4. Changes Made & Verification Log

**Commits on `arena/10c29aa5-chessapp`:**
- `5c162da` — PR #49 head `5f9b68c` imported verbatim (audit base).
- `a4eab27` — audit fixes (cherry-pickable):
  - `app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt` — `cancelLiveAnalysisJobs()`
    helper; consistent use in `selectLiveSite`, `onWebViewUrlChanged`, `updateLiveAnalysisPause`,
    `disconnectLiveSession`, `evaluateLiveFen`, `onWebViewBoardPress`, and all eight live
    toggle setters (F1–F4); `setShowPremoveArrow`/`setShowOpponentMoveGuess` policy restart (F2);
    `setLiveOnlyTopMoves` always-restart (F3); bounded settings waits (F4);
    `onLowMemoryPressure` evicts board textures (F6).
  - `app/src/main/java/com/example/viewmodel/CustomBoardImageImporter.kt` — EXIF orientation
    for PNG/WebP, not just JPEG (F5).
  - `app/src/main/java/com/example/ui/BoardTextureAtlas.kt` — `evictFullBoardCaches()` (F6).
  - `tests/test_live_board_pipeline.py` — +5 tests (helper cancels all jobs; bounded waits;
    premove/opponent-guess restart; format-wide EXIF; texture eviction); 2 updated to the
    helper contract.
  - `tests/test_live_pause_integration.py` — pause test updated to the helper contract.

**Exact test results (run in this environment):**
- `python3 -m unittest discover -s tests -p "test_*.py" -v` → **Ran 41 tests, OK**
  (before fixes: Ran 36 tests, OK — matching PR #49's claim).
- `node tests/live-bridge-scheduling.test.mjs` → **8 tests, 8 pass, 0 fail**.
- `node tests/maia-worker-tree.test.mjs` → **1 test, 1 pass, 0 fail**.
- Gradle/Kotlin (`./gradlew test`, androidTest): **NOT RUN — no JDK, Android SDK, or Gradle
  distribution in this sandbox** (`java: command not found`; wrapper needs
  `services.gradle.org`). `app/src/test` (LiveSearchPolicyTest, UciSearchSettingsTest,
  FusionAlphaBlendTest, Tier2FeaturesTest, StockfishMigrationTest) and the 3 androidTest
  files must be run by CI or a dev machine before release. No check pass is claimed for them.

**Remaining manual on-device checks (release gate):**
1. Bullet toggle matrix on a real device: toggle each live control mid-move (especially
   `Only Calculate Own Turn`, `Always My Turn`, `Moves On Demand`, premove, opponent guess)
   and verify no stale arrow/bar ever flashes and the overlay never strands blank.
2. Custom board import: iOS-exported JPEG with EXIF 6/8, PNG, WebP, >20 MB rejection,
   3:2 and 2:3 images (stretched per current spec), reset, then re-import.
3. Icy Sea on OLED at low brightness (frost texture vs. piece contrast), dark-mode gallery.
4. Memory: split-screen WebView + live match on a 3–4 GB device, watch LMK/ANR before and
   after the texture-eviction fix.
5. Game review of one 40-move rapid game, side by side with chess.com Game Review — calibrate
   tier expectations against §3.
6. Latency/thermal soak (30 min bullet, Lite Shield on/off) — PR #49 explicitly skipped this.
