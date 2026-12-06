# A.C.A.S Mobile — Full Repository Audit & Remediation Plan

| Item | Value |
|---|---|
| Repo | `chobesujal24/Chessapp` |
| Branch audited | `arena/576bc51f-chessapp` |
| Base commit | `63cd69c` (merge of PR #19) |
| Audit date | 2026-12-06 |
| Mode | Audit (read-only) **plus** implementation of the fixes below. Every change is listed in §9 with its file. |
| Size | 74 Kotlin files / 33.4k LOC, 157 LOC C++, 9.2 MB vendored C++, 79 MB assets, 913 tracked files |
| Test inventory | 28 unit-test files / 89 `@Test`, 9 androidTest files / 10 `@Test`, 7 Python tests, 43 Node tests, 11 Node smoke/CI scripts |

---

## 0. What I actually executed (evidence, not opinion)

Run in the sandbox on the checked-out tree:

| Check | Result |
|---|---|
| `python3 -m unittest discover -s tests` | **PASS** — 7/7 |
| `node --test` (the exact 8 suites CI runs) | **PASS** — 43/43 |
| `legacy-policy-smoke.mjs` | **PASS** (e2e4/e7e5 legal predictions) |
| `legacy-training-smoke.mjs` | **PASS** (1.26 MB verified Lc0 export) |
| `tests/stockfish_native_smoke.sh` (Lite) | **PASS** — "handshake, MultiPV, stop/restart and Chess960 passed" |
| `tests/stockfish_native_smoke.sh <full nnue>` | **NOT RUN** — needs the 98 MB `nn-1a298aa575a0.nnue` (build-time fetch). See task P0-6. |
| `:app:assembleDebug` / `testDebugUnitTest` | **NOT RUN** — sandbox has no JDK, Android SDK, or NDK (`java: command not found`). Every build-config item below is therefore flagged **[verify]**. |
| `android-assets-smoke.mjs` (not in CI) | Fails without `MAIA_MODEL_PATH` — expected, documented. |

**Consequence for the plan:** the Kotlin/native/Gradle findings are static-analysis (code-read) findings with file:line evidence. They must be *confirmed* by the first three tasks in Phase 0 before any are treated as fact.

---

## 1. Executive summary

The architecture is genuinely good for a project this size: a strict priority-chain engine coordinator (WS → Lichess cache → native Stockfish → Kotlin), honest fallback labelling, checksum-pinned native assets, cancelled-safe coroutines, a signed release pipeline, and a real regression suite for chess rules.

The problems are concentrated in five places:

| # | Area | Character of the problem | Count |
|---|---|---|---|
| 1 | **Build & release integrity** | Dependency version matrix (Kotlin/KSP/Compose BOM) is internally inconsistent; PR CI and release CI use different JDKs; local debug build needs a keystore that is gitignored. | 6 |
| 2 | **Engine lifecycle & hot paths** | Cancel/stop races in the native UCI shim, regex compilation per `info` line, 1.1 MB search context allocated per snapshot, double evaluation per live move, O(n²) history reconstruction. | 11 |
| 3 | **Untrusted WebView → trusted JVM bridge** | `AcasCommLink` is reachable from any page the Live WebView navigates to, with no origin check and no input throttling/validation. | 4 |
| 4 | **Resource footprint** | Default `Hash 256 MB × Threads 4` + 98 MB network copy + 79 MB assets + a 59 MB lc0/ORT dist of which ~29 MB is provably dead and one required file is missing. | 6 |
| 5 | **Consistency & compliance** | Three different move-quality heuristics, two different "local fallback" sentinel strings, 180 unlocalised strings, no root `LICENSE` for a GPL-3.0 combined work, Chess.com artwork hotlinking that contradicts the README. | 8 |

**Release-blocking (P0): 6. High (P1): 15. Medium (P2): 21. Low (P3): 17.**

The single most surprising finding: **`ort.wasm.bundle.min.js` (used by the original-Maia path via `Maia3/maia.js`) requests `ort-wasm-simd-threaded.wasm`, which does not exist anywhere in the APK**, while a 29.5 MB `ort-wasm-simd-threaded.jsep.wasm` that no JavaScript file references is shipped instead. Detail in P0-5.

---

## 2. P0 — Release blockers (fix before the next published APK)

### P0-1 · Kotlin ↔ KSP ↔ Compose BOM version matrix **[verify]**
`gradle/libs.versions.toml`: `kotlin = "2.4.21"` (L11), `googleDevtoolsKsp = "2.3.14"` (L13), `composeBom = "2024.09.00"` (L12), `roomCompiler = 2.7.0` (L18), AGP `9.1.1` (L2), Gradle `9.3.1`.

- KSP is published per Kotlin *minor*; a KSP built for Kotlin 2.3 against a 2.4 compiler is a hard failure ("ksp-x.y.z is too old for kotlin-a.b.c"), and Room codegen is the only KSP processor configured (`app/build.gradle.kts` L298 `"ksp"(libs.androidx.room.compiler)`), so the failure is unavoidable, not optional.
- Compose BOM 2024.09 resolves `androidx.compose.ui` 1.7.x / material3 1.3.x, ~18 months older than the Kotlin/AGP/Gradle set. Even when it compiles, `Modifier.composed` (used in `ui/debug/RecompositionDebugOverlay.kt:192`) is deprecated and there is no benefit to the old pin.
- **Action:** run `:app:assembleDebug` on a machine with JDK 21 + SDK 36.1 first (Phase 0). Then pin a mutually consistent quadruple (Kotlin ↔ KSP ↔ Compose BOM ↔ Room) and add a `dependencyUpdates`/Renovate pin so drift is visible.
- **Exit criteria:** cold-cache `assembleDebug` + `testDebugUnitTest` green on a clean checkout.

### P0-2 · Missing root `LICENSE` for a GPL-3.0 combined work
`ls LICENSE*` → nothing at repo root. `THIRD_PARTY_NOTICES.md` documents Stockfish 19 (GPL-3.0), A.C.A.S/DoppelMaia assets (GPL-3.0, `app/src/main/assets/maia/ACAS-GPL-3.0.txt`), Lc0 Web (GPL-3.0), Maia weights (GPL-3.0), llama.cpp (MIT), sherpa-onnx (Apache-2.0, but its static ONNX Runtime build may pull GPL espeak-ng — the notice itself says distributors must inspect the exact AAR).

- Linking Stockfish + A.C.A.S GPL-3.0 code into one APK makes the distributed binary a GPL-3.0 work. Shipping notices inside `assets/` is not a substitute for a project `LICENSE` and an offer of corresponding source.
- **Action:** add root `LICENSE` (GPL-3.0), a short "Corresponding source" section in `README`, and a release-asset link to the exact tag's source tarball. Un-comment/verify the espeak-ng obligation for the sherpa AAR (P2-17).
- **Exit criteria:** legal checklist in §8 signed off; release body links source.

### P0-3 · Original-Maia ONNX runtime requests a WASM file that is not packaged
Verified by grepping the actual bundles:

- `app/src/main/assets/maia/app/assets/engines/libraries/onnxruntime-web/ort.wasm.bundle.min.js` references `ort-wasm-simd-threaded.wasm` (4 hits) and `ort-wasm-simd-threaded.mjs`.
- `app/src/main/assets/maia/app/assets/engines/Maia3/maia.js` and `maiaWorker.js:16` import that bundle, and set `ort.env.wasm.wasmPaths` **only** when a personal model id is present or provider is `webgpu` (`maiaWorker.js:126-128`).
- Actual wasm present: only `lc0/dist/ort-wasm-simd-threaded.asyncify.wasm` (28.7 MB) and `lc0/dist/ort-wasm-simd-threaded.jsep.wasm` (29.5 MB). **Neither is named `ort-wasm-simd-threaded.wasm`.**
- `ort-wasm-simd-threaded.jsep.wasm` is referenced **only by its own `.mjs` shim** — no app script imports the jsep shim.

- **Impact:** the "Original Maia policy inference" path (and any bundled-model inference that falls back to the wasm-only bundle) fails at session creation; the 29.5 MB jsep wasm ships in every APK for nothing.
- **Action:** (a) decide which ORT build the Maia pages use; (b) if it is the `.wasm.bundle`, ship its matching `.wasm` and `.mjs`, and pass `wasmPaths` unconditionally in `maiaWorker.js`/`maia.js`; (c) otherwise delete `jsep.*`; (d) add a CI asset-manifest test that resolves every `new URL('...wasm', import.meta.url)` and `ort-wasm-*.wasm` literal against the asset tree.
- **Exit criteria:** new test `assets-runtime-paths.test.mjs` green; APK shrinks by ~29 MB or the feature demonstrably loads.

### P0-4 · Local debug build cannot sign on a fresh clone
`app/build.gradle.kts:56-62`: debug `storeFile = file("${rootDir}/debug.keystore")`; `.gitignore` lists `debug.keystore`. Both CI workflows create it with `keytool` before building; a developer cloning the repo cannot run `assembleDebug` without knowing that.

- **Action:** generate the debug keystore if absent, or fall back to `~/.android/debug.keystore` (AGP default), or add a documented `scripts/create_debug_keystore.sh` invoked from a Gradle `doFirst`. Document it in README "Building".
- **Exit criteria:** `rm -rf ~/.gradle app/build && ./gradlew assembleDebug` succeeds on a fresh clone.

### P0-5 · UCI cancel/stop race in the native Stockfish client
`app/src/main/java/com/example/chess/NativeStockfishClient.kt`

- One process-wide `session` guarded only by the single-thread executor (L31-33, L36).
- `searchStream` sends `go` (L109) and then polls for up to **40 s regardless of `moveTimeMs`** (L111). `stop` is only sent from `awaitClose` (L136-141) if `active` still points at the engine.
- After a `stop`, the engine still emits its `bestmove`; the reader thread pushes it into the shared queue. The *next* `Session.await("readyok")` (L163) or the next search's poll loop can therefore consume the **previous** search's `bestmove` — `Session.await` only matches the exact expected string, but the next search's `while` loop at L113 accepts any line starting with `bestmove ` and returns it as the new position's result.
- `Session.shutdown()` joins two threads with **5 s each while it is running on the same single-thread executor** that must serve all searches, so a `close()`/profile-switch can block every subsequent query for 10 s.
- `if (!StockfishNative.available …) return@execute` leaves the `channelFlow` to close with **no emission**, and the caller then treats it as success (see P1-5).

- **Action:** introduce a monotonic `searchId`; discard any `bestmove` whose id ≠ current; make `stop` synchronous on the executor (`send("stop"); drainUntil("bestmove")`) before `search()` returns; derive the poll deadline from `profile.moveTimeMs + margin` instead of a 40 s constant; make `shutdown()` best-effort with a hard `destroy` path.
- **Verification:** new instrumented test that cancels a 5 s search after 300 ms and asserts the next search's `bestmove` belongs to the new position (repeat ×50).

### P0-6 · Release CI is very likely to time out / cannot be reproduced locally
`.github/workflows/release-apk.yml`: `timeout-minutes: 45` (L20) must cover SDK install, NDK 29 + CMake 3.22.1, a full `llama.cpp` FetchContent build, a **98 MB NNUE download**, 4-ABI splits, and signing. PR CI uses Java 21 (`android-pr.yml` L21) while release uses Java 17 (`release-apk.yml` L28).

- **Action:** align JDKs (both 21), raise the release timeout to 90 min, cache `~/.gradle` and the prepared `sherpa`/`nnue` artifacts keyed by SHA, and add `assembleRelease` (unsigned, debug-signed) to PR CI so the release path is exercised *before* merge.
- **Exit criteria:** one green `workflow_dispatch` release run and one green PR run building both variants.

---

## 3. P1 — High severity (correctness / security / cost)

### P1-1 · Live WebView JS bridge is reachable from any navigated page
`ui/LiveArenaScreen.kt:221-241` (`AcasCommLinkJsBridge`), `:759` (`addJavascriptInterface(..., "AcasCommLink")`), `:782-786` (`shouldOverrideUrlLoading = false`).

- Any link the user taps inside the Live WebView, any redirect, any iframe on an allow-listed chess host, and any compromised third-party script can call `AcasCommLink.onBoardState(fen, orient, host)` / `onBoardStatus(...)` / `onGameFinished(json)`.
- `onBoardState` → `viewModel.onWebViewBoardState` → `evaluateLiveFen` → cancels and restarts engine jobs **per call**. The target FEN is **not validated** (unlike `loadFenIntoStudio`, which uses `FenValidation.parse`). A hostile page can (a) pin the CPU/GPU in native Stockfish at arbitrary rate, (b) flicker/spoof arrows and voiced coach alerts, (c) fabricate a "finished game" that lands in Game Review.
- `isBlockedHeavyAsset` (L189-198) filters *sub-resources*, not top-level navigation, and only for a short list of ad hosts.

- **Action (all four):**
  1. `shouldOverrideUrlLoading`: `return request.isForMainFrame && !isAllowedChessHost(request.url)` (block everything off-allowlist); keep user navigation via `Intent` + `startActivity`.
  2. Gate the bridge on `webView.url` host ∈ allowlist **inside** the bridge methods (fail closed).
  3. Validate FEN with `FenValidation.parse(fen, STANDARD)` and drop malformed input.
  4. Throttle: coalesce to the latest FEN at ≤ 4 Hz and ignore repeats (the ViewModel already de-duplicates identical FENs, but not floods).
- **Verification:** instrumented test that navigates to a `data:`/external URL and asserts the interface rejects; unit test for the throttle.

### P1-2 · `UciPvTracker` compiles a regular expression on every `info` line
`chess/UciPvTracker.kt:8`: `if (Regex("\\b(?:lowerbound|upperbound)\\b").containsMatchIn(raw)) return false`.

- Called for **every** `info … pv …` line — thousands per second at depth 20+ on the WS and native paths. Each call allocates a `Pattern` + `Matcher`.
- `PersistentUciWsClient.parseUciInfoLine` adds 5 more `Regex` uses plus `split(Regex("\\s+"))` per line (L88-95, L490).

- **Action:** hoist to `private val BOUNDS = Regex(...)`; replace `split(Regex("\\s+"))` with a manual token scan (or `String.split(' ')` + filter empties). Target: zero regex compilation on the streaming path.
- **Gain:** measurable per-line CPU and GC reduction; easiest win in the codebase.

### P1-3 · ~1.1 MB `SearchContext` allocated per emitted snapshot and per evaluation
`chess/MultiEngineCoordinator.kt:51-52, 113-130` — TT arrays are `65536 × (8+4+1+1+4) ≈ 1.1 MB` plus a `HashMap` and `IntArray(4096)`.

Constructed at L399 (`lightCtx` in the WS branch), L444 (Lichess), L462 (**inside the native collect block, i.e. once per streamed snapshot**), L484 (main search), L886 (`predictMaiaHumanMove`).

- With Live evaluating ~1 FEN/tick plus Studio bar plus AI Lab arrows, this is multiple MB/s of large short-lived arrays — a classic cause of jank and `OutOfMemoryError` on 3 GB devices (the manifest requests `largeHeap`).
- **Action:** allocate `SearchContext` once per coordinator and `reset()` it (arrays cleared/zeroed lazily), or make the TT arrays `lazy` so the Lichess/WS snapshot path never touches them; never construct it inside a `collect` block.

### P1-4 · Every live move runs two full engine searches
`viewmodel/AcasMainViewModel.kt:666` (`evaluateLiveBar(pos, historySnapshot)`) then `:673-684` (`evaluatePositionStream(...)` with the full profile list).

- `evaluateLiveBar` uses `barProfile` (native Full, 2000 ms, L505-513); the second call, when native Full is enabled, runs the **same engine** again for the arrow analysis. On the single-threaded UCI executor the two serialize: ~2 s + ~1.8 s per detected FEN. On a live board refresh this is continuous battery drain and lag, and the bar can visibly lag the arrows.
- **Action:** derive `barEvaluation` from the single search volume (one `go`, one stream, split into bar + MultiPV), or skip the bar search when the arrow profile already resolves to native Full; add a unit test asserting one engine `go` per FEN.
- **Gain:** ~50 % fewer engine searches during Live use.

### P1-5 · Silent "no result" paths are reported as success
- `NativeStockfishClient.searchStream` returns without emitting when `context == null` or `StockfishNative.available == false` (L65-67) and swallows **all** exceptions at L134-138 (`catch (_: Exception)`, `catch (_: LinkageError)`), closing the channel cleanly.
- `MultiEngineCoordinator.evaluatePositionStream` then falls through to the Kotlin search — good — but `MultiEngineCoordinator.evaluatePosition` returns a **fabricated neutral `EngineEvaluation`** (`scoreCpWhite = 0`, `activeEngineNames = profiles.filter{enabled}.map{name}`) when the stream is empty (L657-665). That object *claims* the requested engines are active. `GameReviewAnalyzer.evaluateReviewPosition` guards with `require(activeEngineNames.any { FULL_NAME || "Local rules" })` — but a fabricated object for a user-named native profile can pass that check in other callers (e.g. `EnginesModelsScreen` labelling).
- **Action:** make the empty-stream case return `activeEngineNames = emptyList()` + an explicit `isFallback = true`, and audit the six `evaluatePositionStream` callers. Never label an engine that produced nothing.
- **Verification:** unit test with a coordinator whose native client always fails → assert the label is `"Local Kotlin search"`, never `"Stockfish 19 Full (local)"`.

### P1-6 · Default resource budget will OOM or thrash mid-range phones
`data/AcasPreferencesStore.kt:306-322`: default native profile `threads = 4`, `hashMb = 256`, `multiPv = 3`, `depth = 12`, `moveTimeMs = 1800`. Plus: 98 MB NNUE copied from `assets/` into `filesDir` (`NativeStockfishClient.networkFile`) → **~200 MB storage**, ~98 MB RAM for the net, 256 MB hash, 4 search threads, `largeHeap`, a Chromium WebView, and a 1.1 MB-per-evaluation TT.

- Android phones commonly have 4–8 GB, and the app is a *background overlay* assistant — the LMK will kill it exactly when the user needs it.
- **Action:** default to `threads = 2`, `hashMb = 64`; compute defaults from `ActivityManager.isLowRamDevice` + `memoryClass`; don't duplicate the NNUE (point `EvalFile` at a memory-mapped asset or copy once and verify by size only); consider shipping Lite as the default on `isLowRamDevice`.
- **Gain:** large reduction in first-run cost and LMK rate.

### P1-7 · `UciPositionHistory.from` is O(n²) in legal-move generation
`chess/UciPositionHistory.kt:9-20` — for each previous position it calls `generateLegalMoves(previous)` and `applyMoveUnchecked` for **each** candidate until the FEN matches, over an 80-position history (VM caps at 80, L661-664). Called on every search (native L104 and WS L366).

- ≈ 80 × ~35 move-clones per search, each clone copying the 64-slot board.
- **Action:** store the applied move alongside each history entry (the ViewModel already has `moveHistory`), or index the last position and reconstruct backwards with the *known* move. Keep the legal-suffix guarantee, drop the search.
- **Verification:** existing `uciHistoryUsesOnlyAContiguousLegalSuffix` must stay green; add a benchmark (80 plies < 2 ms).

### P1-8 · `countAttackers` is the hidden hot spot of movegen *and* UI
`chess/ChessBoardEngine.kt:586-635` — 8 knight/king probes, 2 pawn probes, then 4 sliding rays, allocating `arrayOf(...)` of `Pair`s on every call (also L598, L610-625, L294-300).

- `isKingInCheck` → `isSquareAttacked` → `countAttackers`, called once per candidate move in `generateLegalMoves` (L224-235), once per `moveToSan`, and `computeSquareControlHeatmap` calls it **128 times** per position (L641-642) on every `evaluatePositionStream` entry (L352).
- **Action:** precompute the sliding/knight offset tables once in `object` init; use `IntArray` offsets instead of `List<Pair<Int,Int>>`; add an `isSquareAttackedEarlyExit` for the boolean path (current code counts all attackers then compares > 0).
- **Gain:** the Kotlin fallback and every legality filter get materially faster; also reduces allocations that feed P1-3's GC pressure.

### P1-9 · Room schema is unexported and the hand-written migration is unverified
`data/AcasDatabase.kt:213-223` `version = 2, exportSchema = false`; `MIGRATION_1_2` (L231-276) hand-writes 6 `CREATE INDEX` statements and a `CREATE TABLE` with exact column order/type/`NOT NULL` flags.

- Any mismatch with Room's expected schema = `IllegalStateException: Migration didn't properly handle …` **at app start on upgrade** — i.e. every existing user crashes on the update that introduces version 3.
- **Action:** `exportSchema = true` + `room.schemaLocation` in KSP args; commit `app/schemas/`; add a `MigrationTestHelper` instrumented test (1→2, and 2→3 when added). This is the single highest-value *test* to add.
- **Exit criteria:** schema JSON committed, migration test green in the emulator job.

### P1-10 · Chess.com artwork is hotlinked, contradicting the README and the licence position
`ui/ChessComPieceSpriteCache.kt:166-167` fetches `https://images.chesscomfiles.com/chess-themes/pieces/<slug>/150/<code>.png` (and a `www.chess.com` fallback), caches to disk, and is used as a piece style.

- `README.md` states: *"Board themes and synthesized sound packs are app-created alternatives, not licensed Chess.com artwork or audio."* Two of the piece styles are exactly that artwork, fetched from Chess.com's CDN at runtime.
- Also a dependency on a third-party CDN with no offline story.
- **Action:** either (a) remove the Chess.com sprite styles and keep the procedural renderer, or (b) obtain permission, attribute it, and fix the README + `THIRD_PARTY_NOTICES.md`. Note the README *also* says Club Green is not a 1:1 copy, so the copy is deliberate in one place and denied in another.
- **Exit criteria:** README, notices, and shipped assets agree.

### P1-11 · Two different sentinels for "the local fallback"
`MultiEngineCoordinator.kt:351` emits `"Local Kotlin search"`; `:382` emits `"Local rules"` for terminal positions. Consumers: `GameReviewAnalyzer.kt:321` accepts the *native* name or `"Local rules"`; `:372` filters `"Local rules"`; `StudioMoveAnalysis.kt:7` tests `after.activeEngineNames == listOf("Local rules")`; `AcasMainViewModel.kt:526/545` accept Full or `"Local rules"`.

- Any new call site gets this wrong silently; the Game Review guard already means "accept a terminal-position fallback as if it were Stockfish".
- **Action:** one `EngineSource` enum (`NATIVE_FULL`, `NATIVE_LITE`, `WS`, `LICHESS`, `KOTLIN`, `TERMINAL`) instead of `List<String>`; keep display strings in one mapper.
- **Verification:** update the 4 existing tests; add a test that no caller can pass a `KOTLIN` source through the review guard.

### P1-12 · `!!` in error paths that run *while the coroutine is being cancelled*
`update/AppUpdateManager.kt:370, 433` and `coach/ModelAssetManager.kt:252, 405`:
`if (!currentCoroutineContext()[Job]!!.isActive) { … }`

- `coroutineContext[Job]` is nullable by type; under a `withContext(NonCancellable)` or a custom scope this NPEs inside a `catch (e: Exception)` — masking the original download error with a crash.
- **Action:** `if (!isActive)` (import `kotlinx.coroutines.isActive`).
- Other `!!` to review: `AcasMainViewModel.kt:2908, 3160, 3583`; `ChessgroundBoardCanvas.kt:365-366, 380-381, 407, 627`. All are currently guarded, but they are one refactor away from NPE.

### P1-13 · `Chess960` initial position is randomly regenerated on every call
`ChessBoardEngine.kt:113-126` uses `List.random()` (global `kotlin.random`).

- `selectVariant`/`resetStudioBoard` deliberately want a *new* random game, but the same function is used by `PgnParser` (L74, non-strict path) and by any state reconstruction. A Chess960 session cannot be restored after process death (`positionHistory`/`initialPosition` are not persisted), and two calls in the same flow can disagree.
- **Action:** separate `newChess960Start()` (random, persisted in `StudioUiState.startFen`) from `initialPosition(CHESS960)` (deterministic or require an explicit FEN); persist the chosen back rank with the session.

### P1-14 · `DownloadService` foreground-promotion ordering
`download/DownloadService.kt:29-49` starts an unconditional `while (true) { … delay(1000) }` in `onCreate`, while `startForeground(...)` (L56-57) only happens in `onStartCommand`.

- Between `onCreate` and `onStartCommand` the service is not foreground; on a cold start under memory pressure the 5 s FGS window can expire → `ForegroundServiceDidNotStartInTimeException`. Also the ticker runs even when `running` is empty (harmless but wakes the CPU once a second).
- **Action:** call `startForeground` with a "Preparing…" notification in `onCreate` (before the loop), and only start the ticker when a transfer is registered.

### P1-15 · 180 hard-coded English UI strings vs a "12 languages" claim
`AcasI18n`/`locale` is wired to exactly 4 nav labels and a handful of overlay strings (`MainActivity.kt:212-240`, `LiveArenaScreen.kt:556/903`, `AnalysisStudioScreen.kt:1478`). `res/values/strings.xml` has **15** entries. `grep -c 'Text("'` → **180** literals, `Text(locale.` → **0**.

- Either the localisation surface is a stub that should be labelled as such, or it is a broken promise in the UI ("Localization (N Languages)" card in `AcasToolsScreen.kt:571`).
- **Action:** ship the honest subset (move the 4 tabs + settings shell into `strings.xml` with `values-xx`), or mark the selector "UI language (partial)" and file the rest as a tracked epic.

---

## 4. P2 — Medium (correctness smells, UX, maintainability)

| ID | Finding | Evidence | Action |
|---|---|---|---|
| P2-1 | Dead condition `emittedAtLeastOne \|\| finalPvs.isNotEmpty() \|\| true` | `MultiEngineCoordinator.kt:636` | remove `\|\| true`; delete the vestigial flag |
| P2-2 | `allowNullMove` parameter is never read | `MultiEngineCoordinator.kt:947`, callers L552-556, L1035-1050 | remove the parameter (the comment at L1009 already says null-move pruning is disabled) |
| P2-3 | `hasNonPawnMaterial` is dead code | `MultiEngineCoordinator.kt:932` (1 hit) | delete |
| P2-4 | `repetitionHash(pos)` recomputed inside the quiescence move loop for `pos` *and* `next` | `MultiEngineCoordinator.kt:1139-1141` | hoist `currentKey` out of the loop (already done in negamax) |
| P2-5 | Kotlin `moveTimeMs` is silently clamped to 6 s while the UI slider offers 15 s | `MultiEngineCoordinator.kt:478` vs `EnginesModelsScreen.kt:713-720` | either raise the clamp or surface "Kotlin fallback caps at 6 s" in the slider tooltip |
| P2-6 | `UciSearchSettings.goCommand` always emits *both* `movetime` and `depth` | `chess/UciSearchSettings.kt:7-10` | correct for Stockfish (whichever first), but document it in the UI: a 2 s budget will not reach depth 30 |
| P2-7 | WS timeout path tears the whole session down on a late `bestmove` | `PersistentUciWsClient.kt:390-407`, `:470` | rebuild costs 2.2 s + options + 1.8 s; only reset when `stop` fails to produce `bestmove` within ~1 s |
| P2-8 | Lichess cache eviction uses `recent.keys.first()` | `LichessCloudEvalClient.kt:110-112` | verify `recent` is a `LinkedHashMap`; if not, switch (LRU intent) |
| P2-9 | `EmbeddedNeuralVoice` drains audio with `Thread.sleep(20)` on the single voice executor | `coach/EmbeddedNeuralVoice.kt:86-89` | cancellation can be delayed for the whole utterance; use `AudioTrack` marker callbacks or `onMarkerReached` |
| P2-10 | `ChessgroundBoardCanvas` allocates `Brush.*`/`Color(...)` inside the draw scope | `ui/ChessgroundBoardCanvas.kt:153-230, 660-700` | hoist into `remember(theme)`; per-frame allocation at 60 fps |
| P2-11 | `lastDraggedPair` is read inside `remember(...)` blocks whose keys do not include it | `ui/ChessgroundBoardCanvas.kt:363-381` | add to keys or convert to `mutableStateOf`; today a mutated `var` bypasses invalidation |
| P2-12 | Three different move-quality heuristics | `ChessBoardEngine.classifyMoveQuality:766`, `StudioMoveAnalysis.classify:6`, `GameReviewAnalyzer.classifyPly` | unify thresholds in one `MoveQualityPolicy`; badges currently disagree between Studio, Review and coach |
| P2-13 | `AcasDatabase` backup/restore settings are the unedited sample templates | `res/xml/backup_rules.xml`, `data_extraction_rules.xml` | decide explicitly what is backed up (see P2-14) |
| P2-14 | `allowBackup="true"` + `customApiKey` stored in plain DataStore | `AndroidManifest.xml:22`, `AcasPreferencesStore.kt:45-47, 96, 126` | exclude prefs from backup or encrypt the key (Keystore-wrapped) |
| P2-15 | `AppUpdateManager` never checks `apkSizeBytes` and never evicts old APKs | `update/AppUpdateManager.kt:389-400` | each release leaves ~120 MB in `cacheDir/updates`; prune on start + verify size |
| P2-16 | `AcasCommLink` bridge has no rate limit (see P1-1) and `evaluateLiveBar` has no `isLiveMatchActive` guard | `AcasMainViewModel.kt:536-548` | stop engine work when the session is disconnected |
| P2-17 | sherpa-onnx AAR may include GPL espeak-ng; notices defer the duty to the distributor | `THIRD_PARTY_NOTICES.md:17` | inspect the exact AAR, add the espeak-ng notice + source offer, or switch to an AAR without it |
| P2-18 | `android-pr.yml` never runs `lint`, `assembleRelease`, or a signed-ish release build | `.github/workflows/android-pr.yml:44-60` | add `:app:lintDebug` and an unsigned `assembleRelease` |
| P2-19 | Device-test runner omits `LocalGgufCoachInstrumentedTest` and `StudioActionButtonTest` | `tests/run_engine_device_tests.sh:5` | append both classes (or run all androidTests) |
| P2-20 | PR CI uses JDK 21, release CI JDK 17 | `android-pr.yml:21` vs `release-apk.yml:28` | pick 21 for both |
| P2-21 | Activity recreates on `uiMode`/`density`/`fontScale` changes, destroying the Live WebView and session | `AndroidManifest.xml:36-38` (`configChanges` list) | add `uiMode\|density\|fontScale\|smallestScreenSize` or persist/recover |

---

## 5. P3 — Low / hygiene

1. `FenValidation.kt:37` allows en-passant rank `'2'` for `HORDE` with Black to move — a double push leaves rank `'3'`; likely off-by-one and never exercised.
2. `FenValidation` accepts a pocket only for `CRAZYHOUSE`, while `ChessBoardEngine.fromFen` accepts `[…]` for any variant — inconsistent contract.
3. `applyMoveUnchecked` returns the *input* position when `moving == null` (`ChessBoardEngine.kt:467`) — a silent no-op that hides bugs; prefer an explicit error in debug.
4. `native_smoke` is compiled with `-DNDEBUG`, the Gradle CMake path is not — add `-DNDEBUG` to `target_compile_definitions` for release parity/speed.
5. `sfshim.h:347` `char *argv[] = {""}` triggers `-Wwrite-strings`; const-correctness in the vendored shim.
6. `x86_64` gets `IS_64BIT` but not `USE_POPCNT` (`CMakeLists.txt:24-26`) — harmless, inconsistent.
7. `:app:assembleDebug` defaults `versionCode = 1` (`app/build.gradle.kts:38-39`) — installing a local build over a CI release makes the updater loop "update available" forever.
8. `RecompositionDebugOverlay` uses the deprecated `Modifier.composed` and is user-toggleable in release builds.
9. `MainActivity.kt:203` `banner!!` inside `LaunchedEffect(banner)` — guarded by `isNullOrBlank`, but a `let` is cleaner.
10. `EnginesModelsScreen.kt:459` `dl!!.errorMessage!!` — double `!!` in a Compose read.
11. `AnalysisStudioScreen.kt:528` `studio.evaluation!!` twice after a `!= null` check (smart-cast-breaker pattern).
12. `ChessComPieceSpriteCache`'s `CoroutineScope` is never cancelled on `ViewModel.onCleared` (`AcasMainViewModel.kt:225`).
13. `Camera`, `coil`, `retrofit`, `moshi`, `play-services-location`, `accompanist` are declared in `libs.versions.toml` but commented out in `build.gradle.kts` — either wire or delete the catalog entries to avoid drift.
14. `splits` is off unless `-PsplitReleaseApks=true`; a manual `workflow_dispatch` that forgets the flag would publish a single huge APK. Make it default-on for `release` in CI.
15. `README` says "The Full network is downloaded and checksum-verified when building the app" — true, but the *device* then copies it again (98 MB asset + 98 MB `filesDir`); document the 200 MB cost.
16. `docs/acas-feature-audit.md` and `README` both correctly hedge, but `AcasToolsScreen.kt:571` shows a language-count claim the code does not meet (see P1-15).
17. `example`-style test files (`ExampleUnitTest.kt`, `ExampleRobolectricTest.kt`, `ExampleInstrumentedTest.kt`) carry 10 tests with generic names — fold useful assertions into named suites and delete the rest.

---

## 6. Engine & performance optimisation plan (measured order of attack)

These are ordered by expected benefit per unit of risk. Each needs a *before* number; none should be merged on intuition alone.

| Step | Change | Where | Expected effect | How to measure |
|---|---|---|---|---|
| 1 | Hoist all per-line `Regex` to `val`s; replace `split(Regex("\\s+"))` on the UCI path | `UciPvTracker`, `PersistentUciWsClient` | removes thousands of `Pattern`/`Matcher` allocations per second | JMH-style unit bench on 10k synthetic `info` lines |
| 2 | One `SearchContext` per coordinator + `reset()`; make TT arrays `lazy` | `MultiEngineCoordinator` | kills ~1.1 MB × N allocations | `Debug.getNativeHeapAllocatedSize` / GC count during a 60 s Live session |
| 3 | Single engine volume per live FEN (bar ⊂ arrows) | `AcasMainViewModel.evaluateLiveFen` | −50 % engine searches in Live | count `go` commands (add a counter) over a fixed 60-move PGN replay |
| 4 | Replace O(n²) `UciPositionHistory` reconstruction with known moves | `UciPositionHistory` | search start latency on long games | micro-bench, 80-ply history < 2 ms |
| 5 | Table-driven `countAttackers` + boolean early-exit + no `Pair` lists | `ChessBoardEngine` | faster legality, `moveToSan`, heatmaps | existing rule tests + a movegen bench |
| 6 | Right-size defaults (`threads=2`, `hash=64`, low-RAM detection) | `AcasPreferencesStore` | fewer LMK kills, faster first search | device matrix: 3/4/8 GB |
| 7 | Avoid the 98 MB NNUE copy (mmap asset or one-time copy with size-only validation) | `NativeStockfishClient.networkFile` | −98 MB storage, faster first launch | cold-start timing + storage delta |
| 8 | Delete the 29 MB dead jsep wasm (or fix the ORT wiring) | `assets/maia/.../lc0/dist` | APK −29 MB | `scripts/report_apk_sizes.py` |
| 9 | Hoist draw-scope brushes/colors | `ChessgroundBoardCanvas` | fewer per-frame allocations, steadier frame time | macrobenchmark `FrameTimingMetric` |
| 10 | WS: reuse the session after a `stop` instead of full reset | `PersistentUciWsClient` | −4 s per remote search | log timestamps around `ensureReadySession` |
| 11 | Add a Kotlin-search node budget (not just a wall clock) so results are reproducible across devices | `MultiEngineCoordinator` search loop | determinism + fairer benchmarks | same position twice → same PV |

**Non-goals (do not attempt without a new design):** bitboards for the whole engine, NNUE for the Kotlin fallback, true multi-engine simultaneous analysis (the README explicitly documents a priority chain — keep that contract).

---

## 7. Missing tests (the gap list that matters)

Ranked by bug-class coverage per hour of work:

1. **Perft** for `ChessBoardEngine.generateLegalMoves` from `startpos` (d1=20, d2=400, d3=8902, d4=197281) plus Kiwipete and a Chess960 FEN. Single highest-value test in the repo; would have caught every castling/en-passant/promotion regression class.
2. **Room migration test** (`MigrationTestHelper`, 1→2) — see P1-9.
3. **UCI cancel/restart race** (instrumented, ×50) — see P0-5.
4. **Bridge security** (instrumented): non-allowlisted navigation + malformed FEN rejected — see P1-1.
5. **Asset path resolution** (`assets-runtime-paths.test.mjs`) — see P0-3.
6. **Chess960 determinism/restoration** — see P1-13.
7. **Fallback labelling**: no engine, native broken, WS unreachable → never labels an engine that produced nothing — see P1-5.
8. **Movegen/SAN cross-check**: for 200 random legal positions, `moveToSan` → `PgnParser.parseSanMoveList` round-trip equals the original UCI.
9. **`MultiEngineCoordinator` streaming contract**: monotone depths, no lower/upper bounds, MultiPV lines all at the same depth (helpers are tested; the orchestrator is not).
10. **Benchmark harness** for §6 (macrobenchmark module + a JVM micro-bench for the search/parser path).

---

## 8. Repo hygiene, release engineering, compliance

- **Docs truth pass:** README vs shipped assets — Chess.com artwork (P1-10), language count (P1-15), 200 MB network cost (P3-15), "Original Maia ... passed host CPU smoke tests" vs the missing wasm (P0-3).
- **GitHub:** add `CODEOWNERS`, `SECURITY.md`, issue/PR templates; enable secret scanning push protection.
- **Release:** `release-notes.txt` is absent today → every release ships an **empty changelog**. Either commit it per release or make its absence an explicit, warned path in the workflow.
- **Licence:** root `LICENSE` (GPL-3.0) + corresponding-source link (P0-2); confirm the sherpa/ONNX/espeak obligation (P2-17).
- **Secrets:** `.env.example` is a placeholder; App Check reCAPTCHA silently degrades without `recaptcha_site_key`. Document the "bring your own" path or ship the resource.
- **Dependency policy:** one pinned, consistent matrix (P0-1); delete or wire the commented-out catalogue entries (P3-13).

---

## 9. Execution plan

### Phase 0 — Establish ground truth (½ day, blocks everything)
- [ ] Build on JDK 21 + SDK 36.1 + NDK 29 + CMake 3.22.1: `assembleDebug`, `testDebugUnitTest`, `assembleDebugAndroidTest`.
- [ ] Run the **Full** native smoke with the real 98 MB network: `tests/stockfish_native_smoke.sh <nnue>`.
- [ ] Run both workflows via `workflow_dispatch` on a scratch branch to confirm CI (P0-1, P0-6, P2-18).
- [ ] Record baseline numbers for §6 (APK size per ABI, cold start, Live session battery/GC, review time for a 60-move game).
- **Exit:** a single table of measured facts; any P0 that "passes" gets demoted, anything that fails gets a reproducer.

### Phase 1 — Release blockers (2–3 days)
P0-1 … P0-6, plus P1-1 (bridge), P1-9 (Room schema), P1-11 (sentinels), P1-12 (`!!`).
- **Exit:** green cold build, green PR CI, green release dry-run, migration test, bridge security test, no `!!` in error paths, APK asset manifest test green.

### Phase 2 — Engine & performance (3–4 days)
§6 steps 1–7 + P1-2…P1-8. Each step lands as its own PR with before/after numbers in the description.
- **Exit:** ≥30 % fewer engine searches per Live move, allocation rate down ≥50 %, no regression in the 89 unit tests, perft added.

### Phase 3 — UX / consistency / compliance (2–3 days)
P2-12 (quality policy), P1-15 (i18n honesty or real strings), P1-10 (artwork), P2-14 (backup/key), P2-15 (APK cache), P2-21 (configChanges), §8 docs pass, root LICENSE.
- **Exit:** badges identical across Studio/Review/coach for the same game; README claim audit signed off.

### Phase 4 — Hardening (ongoing)
P2-19/P2-20 CI parity, P2-17 licence inspection, device matrix (3 GB / 8 GB, API 24 / 29 / 35 / 36), macrobenchmarks in CI, a `docs/audit-2026-12.md` follow-up review in 90 days.

**Suggested PR slicing:** one finding per PR where the finding is behavioural (P0-3, P0-5, P1-1, P1-4, P1-5, P1-9, P1-11); batch the mechanical ones (P1-2, P1-12, P2-1…P2-4, P3 items) into a single "cleanup" PR.

---

## 10. Open questions for the owner

1. **Distribution:** is this only a personal sideload (README implies yes) or intended for Google Play? `REQUEST_INSTALL_PACKAGES`, `SYSTEM_ALERT_WINDOW`, and in-app APK install are all Play-policy sensitive.
2. **Full-strength defaults:** is `threads=4`, `hash=256 MB` an intentional showcase, or may the defaults be lowered (P1-6)?
3. **Licence intent:** can the repo be published under GPL-3.0 (required by Stockfish + A.C.A.S)? If not, the native engine linkage itself needs legal review.
4. **Maia wiring:** which ORT bundle is authoritative — the `.wasm.bundle` (missing wasm) or the `webgpu` bundle? This decides P0-3's fix direction.
5. **Chess.com piece styles:** keep (with permission/attribution) or remove in favour of the procedural renderer (P1-10)?
6. **Language promise:** is the multi-language selector meant as a shipped feature this quarter, or should it be labelled partial?

---

## Appendix A — Quick commands

```bash
# green baseline I could reproduce here
python3 -m unittest discover -s tests -v
node --test third_party/acas_maia/tools/doppelmaia/data.test.mjs \
  third_party/acas_maia/tests/{adapter,android-data,android-options,android-export,game-fetch,elo-filter,training-board}.test.mjs
node third_party/acas_maia/tests/legacy-policy-smoke.mjs
node third_party/acas_maia/tests/legacy-training-smoke.mjs
bash tests/stockfish_native_smoke.sh            # Lite only
bash tests/stockfish_native_smoke.sh <nnue>     # Full (needs the 98 MB net)

# needs JDK 21 + SDK/NDK — not available in this sandbox
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew -PsplitReleaseApks=true -PreleaseVersionCode=2 :app:assembleRelease
```

## Appendix B — Survey metrics used

```
Kotlin files 74 · Kotlin+Java LOC 33,416 · C++ LOC 157 · vendored Stockfish 9.2 MB
assets 79 MB (lc0/ORT dist 59 MB, of which asyncify 28.7 MB + jsep 29.5 MB)
unit tests 89 across 28 files · instrumented 10 across 9 files
catch (Exception|Throwable) 45 · runCatching 55 · `!!` 24 · hard-coded Text("…") 180
string resources 15 · Regex(...) sites 42 · generateLegalMoves call sites 59
```


---

## 9. Implementation log (this branch)

Status legend: **DONE** = code changed here · **STATIC** = changed but not compiled in this sandbox (no JDK/SDK/NDK) · **TODO**

### 9.1 Maia (neural helper) — the "broken and dumb workflow"

| Fix | File(s) | Status |
|---|---|---|
| Non-`modelId` WASM loads in `maiaWorker.js` imported `libraries/onnxruntime-web/ort.wasm.bundle.min.js`, a bundle shipped **without any `.wasm`** (ORT 1.23.2); `modelId` and `webgpu` loads already switched to `lc0/dist/ort.webgpu.bundle.min.mjs`. It now lazily imports `lc0/dist/ort.webgpu.bundle.min.mjs` (ORT 1.31.1 + `ort-wasm-simd-threaded.asyncify.wasm`) for every model path, with `wasmPaths` set unconditionally. | `assets/maia/app/assets/engines/Maia3/maiaWorker.js` | STATIC |
| Second copy of the same broken runtime was imported on the **main thread** purely for a `Tensor` wrapper. `maia.js` now passes typed arrays (the logits are only ever read via `.data`). | `.../Maia3/maia.js` | STATIC |
| `session.inputMetadata.find(...)` would throw once the runtime loaded — ORT exposes it as an array in some builds and a name-keyed record in others. Both are handled. | `.../Maia3/maiaWorker.js` | STATIC |
| Failure → dispose → retry **forever**, once per evaluation tick (re-reading a 44 MiB blob and re-creating the ORT session each time). Replaced by an explicit `idle/loading/ready/failed` state machine with per-model failure memory, a 60 s cooldown, and an explicit `retryModel` escape hatch. | `assets/maia/tools/doppelmaia/inference.js` | STATIC |
| No warm-up: the first arrow paid full model setup and was usually thrown away by the next position. `window.warmUp` + `NeuralMaia.warmUp()` load the model when it is *selected*, before any prediction. | `inference.js`, `NeuralMaia.kt` | STATIC |
| Predictions returned `null` on every failure with a snackbar per tick. Now `MaiaPrediction.Ready` / `MaiaPrediction.Unavailable(reason)`; the ViewModel keeps `maiaAvailability` and reports each distinct cause once. | `NeuralMaia.kt`, `AcasMainViewModel.kt` | STATIC |
| Unbounded prediction queue + several in-flight requests. One inference in flight (newer position cancels the older), queue capped at 3, cancelled entries dropped. | `inference.js`, `NeuralMaia.kt` | STATIC |
| `close()` raced the page: it cancelled waiters and destroyed the WebView without letting the ORT session go. Now the page is asked to unload first, then waiters complete, then `destroy()`. | `NeuralMaia.kt` | STATIC |
| Result caching: every streaming eval tick re-ran Maia for an identical position. Results are cached per `model + FEN + 8-frame history`. | `AcasMainViewModel.kt` | STATIC |
| Two competing "human" arrows: heuristic `MAIA_HUMAN` is excluded whenever a neural model is selected, and remains available when no neural model is active so the AI Lab toggle still works. | `AcasMainViewModel.kt` | STATIC |

### 9.2 Engine flow (the A.C.A.S. progressive behaviour)

| Fix | File(s) | Status |
|---|---|---|
| Device-sized engine budget instead of a hardcoded 4 threads / 256 MB (which starves 3-4 GB phones and idles flagships). `EngineBudget.detect()` reads `isLowRamDevice`, heap class, `/proc/meminfo`, core count → 1/32 MB (low-RAM), 2/64 (3-4 GB), 2-8/128-256 (6 GB+). | `data/EngineBudget.kt` (new) | STATIC |
| Budget is persisted, applied to default profiles, and **adopted once** for existing installs — but only to profiles still carrying the old defaults, so a user's own tuning is kept. `resetEngineBudgetToDevice()` forces it back. | `AcasPreferencesStore.kt` | STATIC |
| Bar/coach searches use the detected hash instead of a fixed 32 MB, and the bar accepts the Kotlin fallback name so a barless search is never reported as fresh. | `AcasMainViewModel.kt` | STATIC |
| `UciPvTracker` compiled `Regex("lowerbound|upperbound")` for **every** UCI info line; now one compiled pattern. | `chess/UciPvTracker.kt` | DONE |
| `UciPositionHistory.from` rebuilt the target FEN for every candidate move of every previous position; the target is fixed per step, so it is computed once. | `chess/UciPositionHistory.kt` | DONE |
| `SearchContext` allocated ~1.1 MB (TT + killers + history) for snapshots that never search (cloud cache, external UCI, bar display). Those tables are now lazily created, so only local-search paths pay for them. | `chess/MultiEngineCoordinator.kt` | STATIC |
| Neural arrow is merged into the *live* evaluation by a single helper instead of being duplicated inline in two places, so a streaming update and the arrow cannot diverge. | `AcasMainViewModel.kt` | STATIC |
| Failure visibility: "Retry Maia: <reason>" button in the board overlay sheet and a red "Neural Maia unavailable: <reason>" line in the Live HUD, fed by `maiaStatusLine`; each distinct cause is reported once instead of every evaluation tick. | `BoardOverlaysSheet.kt`, `AnalysisStudioScreen.kt`, `LiveArenaScreen.kt`, `AcasMainViewModel.kt` | STATIC |
| Budget is visible and reversible: the AI Lab shows the detected threads/hash/time and a **Re-detect** action (`resetEngineBudgetToDevice`). | `EnginesModelsScreen.kt` | STATIC |
| `MaiaAndroid.status(...)` is stubbed on the trainer bridge so both hosts share one interface contract (the trainer page does not load `inference.js`). | `MaiaTrainerHost.kt`, `NeuralMaia.kt` | STATIC |
| Model load can no longer hang forever: the page times out a worker that never answers (180 s), and the Kotlin side times out page startup (30 s) and warm-up watchdogs (185 s). | `inference.js`, `NeuralMaia.kt` | STATIC |
| Neural arrow now runs **beside** the search, A.C.A.S-style: it is requested as soon as the first eval line exists, merged into every later streaming and final snapshot (`withCachedNeuralArrow`), and never delays or aborts the engine flow. When the board is set to analyse only your own turn, Maia attaches a standalone depth-0 snapshot so the arrow still renders. | `AcasMainViewModel.kt` | STATIC |
| The heuristic `MAIA_HUMAN` profile is excluded when a neural model is selected so both cannot compete for the same slot, and remains active when no neural model is selected. | `AcasMainViewModel.kt` | STATIC |
| Prediction cache is keyed by `model + source board + analysed board + 8-frame history`, so a stale arrow can never land on a different position, and repeated ticks are free. | `AcasMainViewModel.kt` | STATIC |

### 9.3 Tests added / verification performed

`app/src/test/java/com/example/data/EngineBudgetTest.kt` — 8 cases: low-RAM, 4 GB, unknown total RAM (heap-class fallback), 16 GB/16-core ceiling, single-core, default profiles, selective rebase, forced rebase.

Verified in this sandbox (no Android toolchain needed):

* the 43 CI node tests still pass (`node --test` on the exact 8 suites CI runs);
* `legacy-policy-smoke.mjs` and `legacy-training-smoke.mjs` still pass;
* `node --check` on every edited runtime module;
* the new inference page was driven end-to-end in Node with a stubbed worker and a `file:` fetch shim: warm-up → `loading,ready`, one queued prediction answered, cancelled request dropped, a failing load reported once and **not** retried during the 60 s cooldown, an immediate reload for a different model, and the `legacy-*` wrapper path.

### 9.6 Post-merge audit & lifecycle fixes (supersedes PR #21)

Full verification of PR #20 (`9759225`) and PR #21 (`d3e78c3`) fixed all items from PR #21 plus the additional lifecycle, UI, validation, and budget defects found:

* **`inference.js` state machine:** `load()` now awaits the active `loadPromise` while `state === 'loading'` (fixing immediate `"Maia is not ready."` failures during `warmUp()`), honours `force` in `retryModel()`, tracks `loadGeneration` before disposing so switching models or calling `unloadModel()` mid-load cannot terminate the new worker or enter a 60 s failure cooldown, detects post-load worker crashes via `setStatus('error')` and `isModelAlive()`, resolves evicted queue entries (`>3` pending) with `'Prediction superseded.'` instead of hanging waiters, avoids poisoning status on terminal 0-legal-move boards, and restores `report('ready', id)` on subsequent successful predictions.
* **`maiaWorker.js` & `maia.js`:** `tokenChannels` is now latched and emitted **after** `session.run(feeds)` succeeds so the 12↔96 channel fallback can actually retry when ONNX metadata is omitted; `initSession()` validates before replacing `session` (releasing invalid sessions); `batchEvaluateMaia3([])` returns an empty result cleanly.
* **`legacy-inference.js`:** Initializes and resets `this.ready` on failure/dispose, terminates the worker inside `fail()`, and guards `!this.worker` in `predict()`.
* **`NeuralMaia.kt`:** Restores `warmedModel` on `"ready"` status (and tracks `loadingModel`), makes the watchdog timeout transition to `FAILED` (`185 s`, aligned above JS's `180 s` load timeout), notifies `observer` on `onRendererGone` / startup failure / `unload()` / `close()`, destroys dead WebViews after 30 s page-start timeouts, switches `pending` to `ConcurrentHashMap`, confides WebView calls to the main thread, and adds `MaiaPrediction.Cancelled` so queue eviction and `close()` never show false failure banners.
* **`AcasMainViewModel.kt`:** Adds missing `neuralMaia.selected()` guard in `evaluateStudioPosition()`, re-merges `withCachedNeuralArrow()` on the final Studio snapshot, drops permanent negative caching, keys cache + attaches arrows by `perspective`, `predictsCurrent`, and reply-mode anchor best move (re-querying if final depth changes the best move), skips terminal 0-legal-move boards (including mate-in-1 replies), supports standalone depth-0 snapshots for live `onlyCalculateOwnTurn`, clears `neuralPredictionRequestedFen` on re-evaluation and clears `_liveState.maiaStatusLine` / `_studioState.maiaStatusLine` when ready/cleared/training, restores conditional `if (neuralMaia.selected())` `MAIA_HUMAN` filtering, validates and canonicalizes live FENs through the existing `FenValidation.parse(..., STANDARD)` (with `epSq` aligned to `stm` in `AcasWebBridgeScripts.kt`), caps `host` on both board callbacks, bounds `onWebViewGameFinished` JSON, and uses live `barHashMb()` at all 6 `barProfile` call sites.
* **`LiveArenaScreen.kt` & `BoardOverlaysSheet.kt`:** Ranks premove/opponent lines first in the Live HUD, restricts `theme.danger` strictly to when the Maia error line is actually rendered (never tinting Stockfish's reply red), adds a **Retry Neural Maia** menu item (`live_maia_retry`) on Live Arena, handles standalone neural-only depth-0 snapshots in the HUD headline and drawer eval bar, and removes the premature `.take(48)` chop in `BoardOverlaysSheet` so `maxLines = 2, overflow = TextOverflow.Ellipsis` works properly.
* **`EngineBudget.kt` & `AcasPreferencesStore.kt`:** `parseEngineBudget()` falls back to `EngineBudget.detect(context)`, `rebase()` checks each profile against its own historical default and keeps `wasm_lozza` idempotent on fresh installs, `compute()` clamps high-RAM low-core devices to `MIN_THREADS` (`1`) instead of `2`, and `kotlinMoveTimeMs` is wired into `FAIRY_VARIANT`.
* **`UciPositionHistory.kt`:** Returns the already-computed `nextFen`.
* **Tests:** Added 8 Node tests in `third_party/acas_maia/tests/inference-lifecycle.test.mjs` (wired into `.github/workflows/android-pr.yml`) and 3 unit tests in `EngineBudgetTest.kt`.

### 9.5 Why Maia had issues before (short version)

1. Non-`modelId` WASM loads in the worker pointed at an ONNX Runtime bundle shipped without its `.wasm` binary (now lazily loaded from `lc0/dist/ort.webgpu.bundle.min.mjs` for every path).
2. `inputMetadata.find(...)` would throw on runtimes that expose metadata as a name-keyed record/object instead of an array.
3. Every failure disposed the model and the next evaluation rebuilt it (44 MiB blob + ONNX session) with no backoff, no state machine, and no actionable retry control.
4. The arrow was only computed after the final evaluation instead of running beside the deepening search.

### 9.4 Still open from the audit (not touched in this pass)

* P0-1 Gradle/Kotlin/Compose/KSP version matrix check.
* P0-4 debug keystore, P0-5 UCI cancel/stop race details in `NativeStockfishClient` (40 s poll and double 5 s joins remain), plus `barProfile` vs main profile sharing one UCI `Session` (re-allocating Hash/Threads per move).
* P0-6 release CI (45 min timeout, JDK 17 vs 21).
* P1 bridge hardening — *partially done in §9.6*: canonical `FenValidation.parse`, payload/move bounds, and host length caps are in. Remaining: origin check inside `AcasCommLinkJsBridge`, Room `exportSchema=false`, 180 hardcoded strings, `DownloadService` ordering.
