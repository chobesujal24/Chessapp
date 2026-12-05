# A.C.A.S Mobile — Master Implementation Prompt (Bug Hunt, Board & Animation Fixes, In-App Update Architecture, Chess.com Visual Fidelity & PocketPal Advanced Studio)

Use this prompt verbatim with your AI coding agent. Every file path, line number, and symbol name below was verified directly against the current `A.C.A.S Mobile` repository (`namespace = "com.example"`, `applicationId = "com.aistudio.acasmobile.xqtkvz"`, `compileSdk = 36`, `minSdk = 24`).

---

## Role & Non-Negotiable Engineering Rules

You are upgrading **A.C.A.S Mobile** (Jetpack Compose + Kotlin + Room + DataStore + OkHttp). Execute every phase cleanly with **zero bloat, zero placeholder stubs, and zero regressions**:

1. **Keep the existing screen layout and 4-tab navigation structure intact** (`LIVE_ARENA`, `ANALYSIS_STUDIO`, `ENGINES_MODELS`, `ACAS_TOOLS`). Refine colors, contrast, animations, stability, and capabilities without rewriting the UX shell.
2. **Zero hardcoded dark-only color tokens** anywhere in UI composables—every screen and component must read exclusively from `LocalAcasTheme.current` (`AcasAppThemePalette`).
3. **Zero per-frame allocations inside `Canvas` / `drawBehind`**—cache `Paint`, `Brush`, `Path`, `Stroke`, and `PathEffect` instances using `remember` or `drawWithCache`. Eliminate per-frame `BlurMaskFilter` allocations.
4. **Zero blocking disk/network/engine I/O on the Main thread**—run file checks, Room queries, OkHttp calls, and chess engine/Maia evaluations on `Dispatchers.IO` or `Dispatchers.Default` with proper coroutine cancellation (`ensureActive()`).
5. **No dead dependencies or duplicate assets**—remove unused libraries and unreferenced drawables as specified below.
6. **Firebase AI Logic Setup Gate**: When wiring optional Cloud Gemini coaching, trigger the Firebase setup confirmation dialog once (no manual API key; secured via Firebase App Check). If Firebase is declined or unavailable, the offline local LLM coach, PocketPal tuning, Voice Studio, and all other features must work 100% locally with zero crashes.

---

## Phase 1: Comprehensive Bug Hunt & Stabilization (Fix First)

### 1A. Board Tab & Canvas Glitches (`AnalysisStudioScreen.kt`, `ChessgroundBoardCanvas.kt`, `ChessPieceRenderer.kt`)

Fix every board rendering, drag-and-drop, animation, premove, promotion, and eval-bar glitch:

1. **Vector Piece Shading & King Cross (`app/src/main/java/com/example/ui/ChessPieceRenderer.kt`)**:
   - Fix `drawChessComPiece` (L251–262): `fillBrush = Brush.linearGradient(...)` is built in board coordinates (`left + unit * ...`) and used inside `withTransform({ translate(left, top) })`, causing flat shading on every square except `a8`. Construct the gradient in local `0f..unit` coordinates.
   - Fix `drawKing` (L483–497): Do not draw thick `mat.stroke` center lines over the filled cross `drawRoundRect`s; outline the cross perimeter cleanly instead.
   - Honor `mat.glossy` across all 6 piece functions (`drawPawn`, `drawKnight`, `drawBishop`, `drawQueen`, `drawKing`), not just `drawRook` (L350–352).
   - Eliminate GC churn by caching `PieceMaterial`, `Path` templates (normalized `0f..1f` scaled per `unit`), `Stroke`, and `Brush` per `(style, color, unit)`.
2. **Drag-and-Drop & Premove Glitches (`app/src/main/java/com/example/ui/ChessgroundBoardCanvas.kt`)**:
   - Fix `onDragStart` (L442): Remove the `p.color == currentPosition.sideToMove` block when in `PLAY_BOT` / `PLAY_COACH` so players can drag their own pieces during the opponent's turn to queue a premove, while blocking drags of the bot's pieces. Reuse `legalMovesNow` (L327) instead of re-running `ChessBoardEngine.generateLegalMoves` (L446). Clear `selectedSquare` on drag start so dual origin highlights never appear (L599).
   - Fix out-of-bounds drag commits (`onDrag` L456–461, `onDragEnd` L464–475): Guard `sqSize <= 0f` in `onDrag`. Do **not** coerce out-of-bounds finger coordinates onto edge squares—set `dragHoverSquare = null` when outside `[0f..boardPx]` so releasing off-board cancels cleanly with a smooth spring snapback animation (also animate snapback on `onDragCancel` L477–481 and illegal drops). Align hit-test coordinates with the visual lifted piece center (L906).
   - Fix unkeyed drag state desync (L376–379): Reset `draggingFrom`, `dragFingerOffset`, `dragHoverSquare`, and `dragLegalTargets` via `LaunchedEffect(posFen, flipped)` so bot moves, undos, resets, or board flips mid-drag never leave ghost pieces or fire stale moves.
3. **Ghost Piece, Double Slide & Arrow Z-Order (`ChessgroundBoardCanvas.kt`)**:
   - Fix 1-frame destination flash (L337–352): Track `lastAnimatedMoveKey` synchronously during composition or initialize slide offset before drawing so a moved piece never flashes at `lastMove.to` for 1 frame before sliding from `lastMove.from`.
   - Fix double slide after drag-drop: Track whether the latest move originated from a drag drop and skip the `from -> to` slide animation for drag-dropped moves. Also skip re-animating on undo/backward navigation or when `motionPreset` changes (L339, L360).
   - Fix promotion slide (L715): Slide the moving pawn from `lastMove.from` to `lastMove.to`, then swap to the promoted piece upon landing. Fix Chess960 castling rook slide (`castleRookDestSq` L493–496, `rookFromSq` L738) to use actual rook origin/destination files rather than hardcoded `0`/`7` and `2`/`6`.
   - Fix knight curved arrow animation (`drawAcasBoardArrow` L1008–1079): Interpolate the L-path length by `progress` instead of popping in at full length.
   - Fix Z-order: Draw `COLORED_SQUARES` (`renderMoveAsSquare`, L961–996) **beneath** pieces (Section 2), not over them (Section 3). Draw PV #1 arrow **above** secondary overlays (Opponent Reply L814, Premove L837, Threat L859). Draw capture rings (L655–662) over square highlights cleanly without hiding pieces. Gate `evaluation?.lastMoveQuality` (L878) on `isEvalFresh` and offset move-quality badges (L882–883) from arrow rank badges (L1215–1216) so they never collide.
   - Remove unused `piecePaint` (L388–393, L487) and eliminate per-frame `GLASS_BEVEL` 64-brush allocations (L531–546) and per-frame `radialGradient`/`linearGradient`/`dashPathEffect` allocations.
4. **Eval Bars & Analysis Studio Layout (`ChessgroundBoardCanvas.kt`, `AnalysisStudioScreen.kt`)**:
   - Fix `VerticalEvalBar` (L194–209): When `!isLiveActive`, reset `targetWhiteFraction = 0.5f` and `whiteWinning = true` alongside `"0.0"` so the bar fill never stays frozen at a stale advantage. Use `Locale.US` in all `String.format` calls (L122–123, L206–207).
   - Fix `AnalysisStudioScreen.kt` `HorizontalEvalBar` (L228–231, L647–650): Gate `scoreCpWhite` and `mateIn` on `isEvalFresh` (defaulting to `0` / `null` when null or stale, never `+25`).
   - Fix Play Mode segmented pill clipping (L368–390): Tighten internal padding, use adaptive short labels (`Analyze`, `Play Bot`, `Coach`) with `maxLines = 1, overflow = TextOverflow.Ellipsis`, and enforce `heightIn(min = 48.dp)`.
   - Fix W/D/L bar zero-weight crash (L1028–1045): Only render segments with `pct > 0f` (never pass `0f` to `Modifier.weight()`).
   - Fix fullscreen mode (L145–151, L257): Add the cancel-premove banner in fullscreen and wrap fullscreen content so landscape/short viewports never clip the top/bottom cards.
   - Memoize `GameReviewAdvantageCard` stats (`remember(moves)`, L1434–1547), cache chart `Path`s, handle `moves.size <= 1` cleanly, memoize `buildPgn` (L1381), and store the authoring `personaName` on each `CoachMessage` (L1360).
   - Add an in-game **Promotion Picker Dialog** (Queen / Rook / Bishop / Knight rendered with the active piece set) triggered when `autoPromoteQueen == false` (configurable in Advanced Tweaks), replacing hardcoded `PieceType.QUEEN` auto-promotion (`AcasMainViewModel.kt:586, 618, 771`).

---

### 1B. Bottom Buttons Animations, Shell & UI Component Polish (`MainActivity.kt`, `AcasGlassNeumorphKit.kt`, `Theme.kt`, `Color.kt`, `OnboardingScreen.kt`, `EnginesModelsScreen.kt`, `AcasToolsScreen.kt`)

1. **Smooth Bottom Navigation Dock Animations (`FloatingGlassDock`, `AcasGlassNeumorphKit.kt:704–823`)**:
   - Replace the snapping `.weight(if (selected) 1.32f else 1f)` (L780) with equal-width slots (or smoothly animated fractional weights via `animateFloatAsState`) paired with a **single true sliding active pill indicator** animated smoothly across tab bounds using `spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)` (no harsh bounce jump, no 1-frame border pop L786–794).
   - Add tactile press-down feedback (`collectIsPressedAsState` -> damped `0.95f` scale) and soften ripple alpha (`theme.accentPrimary.copy(alpha = 0.16f)` instead of raw `theme.textPrimary` L798).
   - Fix compact-screen label truncation (360dp width): Stack icon + compact label vertically or use balanced horizontal spacing with `maxLines = 1`, `softWrap = false`, `overflow = TextOverflow.Ellipsis` and guaranteed `48.dp` touch height.
   - Fix shadow/overshoot clipping (L720, L735–746): Remove per-frame `BlurMaskFilter(20.dp)` and replace with a lightweight layered elevation/border treatment inside sufficient vertical clearance so the dock shadow never clips at the `bottomBar` edge.
2. **Fix `NeumorphicToggle`, `NeumorphicButton`, `NeumorphicPill` & Shadow Overhead (`AcasGlassNeumorphKit.kt`)**:
   - Remove all per-frame `android.graphics.Paint` + `BlurMaskFilter` allocations in `neumorphicOuterShadow` (L112–154), `GlassCard` (L195–213), and `FloatingGlassDock` (L727–745); replace with `drawWithCache` + crisp stepped surface luminance and `1.dp` hairline borders.
   - Fix `GlassCard` `rimBrush` hardcoded `Offset(800f, 800f)` (L178) -> `Offset.Infinite`.
   - Fix `AmbientObsidianBackdrop` (L77–104): Animate `overheadGlow` and `ambientWarmth` alongside `bgTop`/`bgMid`/`bgDeep` and cache radial gradients in `drawWithCache`.
   - Fix `NeumorphicToggle` (L535–587): Change thumb spring from `DampingRatioMediumBouncy` to `DampingRatioNoBouncy` (or `LowBouncy` with safe track padding) so the thumb never clips against `.clip(CircleShape)`, enforce `48.dp` min touch target, and use `Modifier.toggleable(..., role = Role.Switch)`.
   - Fix `NeumorphicButton` (L318) press spring to damped (`DampingRatioNoBouncy`), add `Role.Button`, and raise `NeumorphicPill` (L473) minimum touch height to `48.dp`.
3. **Fix `MainActivity.kt` Shell Defects**:
   - Localize the 4th dock tab label (L160): Use `locale.toolsTab` instead of hardcoded `"Settings"`. Memoize `destinations` with `remember(locale)` (L136–165).
   - Eliminate duplicate `viewModel.settings.collectAsStateWithLifecycle()` (L88, L122) and prevent startup system-bar flash (L82–85, L92–99) by applying `SystemBarStyle` once resolved.
   - Animate dock/rail visibility transitions cleanly (`AnimatedVisibility`) and apply `navigationBarsPadding()` to rail mode (L220–248) and snackbar bottom clearance (L185–201).
4. **Fix Screen-Specific UI & State Bugs**:
   - `OnboardingScreen.kt`: Replace all 11 hardcoded dark-only `Color.kt` constants (L55–65, L96–305) with `LocalAcasTheme.current`. Fix unclipped rectangular ripple on `NeumorphicWell` (L229–253) by placing `.clip(shape)` before `.clickable` and merging switch semantics. Use `rememberSaveable` for `acknowledged` (L71) and replace fixed `height(220.dp)` hero (L92) with `heightIn(min = 200.dp)` for large font scales.
   - `EnginesModelsScreen.kt`: Replace all hardcoded dark-only `Color.kt` constants (L63–71, L109–476) with `LocalAcasTheme.current`. Switch `importCategory`, `expandedProfileId`, `customKey`, and `customVal` (L83–84, L305–306) to `rememberSaveable` and key cards by `profile.id`. Fix `Hash (MB)` and `Move Time (ms)` slider step math (L414–424) to clean increments (e.g., powers/multiples of 16 MB and 50 ms steps). Raise icon button touch targets from `32.dp`/`40.dp` to `48.dp` and switch the outer list to `LazyColumn`.
   - `AcasToolsScreen.kt`: Use `rememberSaveable` for `selectedTab` (L116), give each sub-tab its own `ScrollState` (instead of shared L156), wrap sub-tab content in `AnimatedContent`, fix invisible disabled `"Benchmarking..."` CTA text (`EloEyeModule` L942–957) and dimmed `Restore JSON` button (L473–481) by reading disabled content color from theme, make pill rows horizontally scrollable (L332, L718), bind `openingStyle` in `DoppelMaiaModule` (L987) to a real selector, refresh `BookSmithModule` `uciMove` when position changes (L1090), replace deprecated `LocalClipboardManager` with `LocalClipboard` + copy snackbar feedback (L64, L1212), and raise `40.dp` icon buttons to `48.dp`.

---

### 1C. Live Arena & WebView Bridge (`LiveArenaScreen.kt`, `AcasWebBridgeScripts.kt`)

1. **Fix WebView Recreation on Fullscreen Toggle (`LiveArenaScreen.kt:873–891`)**: Keep the `AndroidView` in a single stable composition slot (e.g., `movableContentOf` or a single `Box` whose modifier switches between fullscreen and docked) so toggling fullscreen never calls `wv.destroy()` or drops the live game.
2. **Dynamic Floating Pill Drag Bounds (`LiveArenaScreen.kt:294–295, L804–810`)**: Measure both the container `IntSize` and pill `IntSize` via `onSizeChanged` and clamp `pillOffsetX`/`pillOffsetY` dynamically to `0f..(containerW - pillW)` and `0f..(containerH - pillH)`, re-clamping on orientation/fullscreen changes.
3. **Fix Stale Eval Bar on Site Switch (`LiveArenaScreen.kt:551–557, L982–985` & `AcasMainViewModel.kt:215–226`)**:
   - In `AcasMainViewModel.selectLiveSite`, immediately cancel `liveEvalJob` and clear `evaluation = null`, `detectedFen = null`, `boardDetected = false`, and `isEvaluating = false`.
   - Fix the identical `if/else` branches at `LiveArenaScreen.kt:551–557` (`else 0` and `mateIn = if (isFreshEvalForBar) live.evaluation?.mateIn else null`) and apply the same freshness/detection guard to `HorizontalEvalBar` (L982–985).
4. **Fix WebView Lifecycle & Threading (`LiveArenaScreen.kt`)**:
   - Back `liteShieldEnabled` with an `AtomicBoolean` (`@Volatile` / thread-safe read) for Chromium's IO/ServiceWorker threads (L313, L711).
   - Clear `lastLoadedUrl` and `pageLoaded` on site-chip recovery (L440–446), avoid calling process-global `wv.pauseTimers()` (L331), and clear/reset `ServiceWorkerClient` safely on dispose (L302–322).
5. **Fix Web Bridge JS/SVG Bugs (`AcasWebBridgeScripts.kt`)**:
   - Fix `colorToRgbaCss` (L817–823): Format alpha with `String.format(Locale.US, "%.2f", c.alpha)` so European comma-decimal locales never break SVG colors.
   - Pass `expectedFen` into `window.__ACAS_RENDER__` (L400–408, L721) and abort rendering if `expectedFen !== lastFenSent`.
   - Fix Chess.com `detectSideFromHighlights` (L240–252): Ignore selection/premove/right-click highlights; determine side to move from the last move pair or move list clock/active indicator cleanly.
   - Fix `.anim` stall (L181, L655–660): When a king is mid-animation, schedule a fast 80ms retry instead of waiting 1.8s. Reduce combined debounce latency (`220ms + 150ms` -> single ~120ms settle) and remove dead `pendingCount` (L107).
   - Support Shadow DOM traversal for `wc-chess-board` (`parseChessComBoard` L109–167), attach a capturing scroll listener (`window.addEventListener('scroll', ..., true)`) + `ResizeObserver` on the board element so overlay never drifts in nested scroll containers (L335, L690–691), clamp `headLen` on short adjacent-square arrows (L380–387, L536–544), fix `minimal_outline` knight head fill (L515–530), skip unused `<linearGradient>` creation (L469–485), and offset overlapping arrow badges (L579–604).

---

### 1D. Chess Engine, Rules, Sound & ViewModel (`ChessBoardEngine.kt`, `MultiEngineCoordinator.kt`, `ChessModels.kt`, `ChessBotRoster.kt`, `OpeningExplorer.kt`, `ChessSoundEngine.kt`, `AcasMainViewModel.kt`)

1. **Chess Rules & Models (`ChessBoardEngine.kt`, `ChessModels.kt`)**:
   - Fix `ChessPosition.equals`/`hashCode` (L49–67) to include `whitePocket`, `blackPocket`, `enPassantSquare`, `whiteChecksGiven`, `blackChecksGiven`, `halfMoveClock`, and `fullMoveNumber`.
   - Fix castling rook-color check (`ChessBoardEngine.kt:238–256`): Require `piece?.color == side`.
   - Fix Chess960 castling (L85–102, L233–258, L390–408): Track actual rook files in position/Shredder-FEN instead of hardcoding files `0`/`7` and `4`.
   - Fix en passant in Atomic & Crazyhouse (L348–381): Detect en passant captured pawn on `(move.to.file, move.from.rank)` so Atomic explosions and Crazyhouse pocket additions trigger properly. Revert captured promoted pieces to Pawn in Crazyhouse (L362–365).
   - Implement **50-move draw, threefold repetition, and insufficient material** detection, plus proper variant game-over checks (Three-Check `>= 3`, KOTH, Racing Kings, Atomic king explosion, Antichess empty-legal-moves = win, Horde no-white-pawns = Black win) in both `ChessBoardEngine.kt` and `AcasMainViewModel.executeStudioMove` (L714–718).
   - Fix `moveToSan` (L554–589) to append `+`/`#` for castling & Crazyhouse drops (and never in Antichess); fix `sanToSpoken` (L591–605) to match `O-O`/`O-O-O` with trailing `+`/`#`; fix `extractTacticalMotifs` (L649–699) to use legal moves and skip null-move threat scan when side to move is in check; fix `buildPgn` (L711–731) to emit `[SetUp "1"]` / `[FEN "..."]` for non-standard starts.
   - Fix `PvLine.formattedScore` (`ChessModels.kt:159–164`) for `mateIn == 0` and `Locale.US`; tighten `Square.fromAlgebraic` (L70–76) to `s.length == 2` case-insensitive; escape `\n`, `\r`, `\t` in `CoachPayload.toCompactJson` (L248–254).
2. **Multi-Engine Coordinator (`MultiEngineCoordinator.kt`)**:
   - **Eliminate thread-safety race (L32–34, L171–173)**: Move `nodes`, `deadlineMs`, and `searchAborted` into a per-search local `SearchContext` object (never shared mutable fields on the singleton coordinator).
   - **Honor coroutine cancellation**: Check `currentCoroutineContext().isActive` periodically (every 512 nodes) inside `iterativeDeepeningRootSearch`, `negamax`, and `quiescence` so cancelled evals terminate immediately.
   - **Fix search correctness & strength**:
     - Add root alpha-beta pruning when `multiPv == 1` (L457–462) and a lightweight per-search Zobrist Transposition Table (honoring `hashMb` budget).
     - Add checkmate/check/variant terminal checks inside `quiescence` (L530–587) and remove the `.take(8)` capture truncation (L550, L580).
     - Separate variant-win scores from mate-in-N detection (L191–195, L495–514) so variant wins never display bogus `M500`.
     - Extract real triangular/TT PV lines instead of `extractTacticalPvLine` greedy heuristics (L611–624).
     - Apply Elo throttling noise only to move *selection*, never corrupting displayed `scoreCpWhite` (L434–438, L475–479).
     - Fix `staticEvaluate` for Horde and Antichess (L626–700) so `KING.valueCp = 20000` does not create `-164.00` or `+200.00` swings.
     - Wire `globalEngineContempt` and `moveOverheadMs` into search time budgeting and draw scoring.
     - Fix Maia `eloFactor` scaling (L388–408) so ratings `<= 1000` (Martin 250 vs Emir 800) differentiate cleanly, respect `blunderRealism` at `>= 1700`, and use seeded/non-repeating randomness instead of `abs(fen.hashCode()) % 100`. Only run Maia prediction when enabled/needed.
   - **Fix External WebSocket UCI (`MultiEngineCoordinator.kt:160–236, L702–770`)**: Skip local search when WS UCI succeeds; wait for `uciok` and `readyok` before sending `position`/`go`; send `UCI_Variant` / `UCI_Chess960`; negate `mateIn` when Black is to move (L736–744) and map mate to `±29000` cp so the eval bar reflects mate; convert full PV list to SAN via legal move matching (preserving castling/EP flags).
3. **Bot Roster, Opening Explorer & Sound (`ChessBotRoster.kt`, `OpeningExplorer.kt`, `ChessSoundEngine.kt`)**:
   - Fix `ChessBotRoster.banterForMove` (L164–170) to use `(ply / 2) % pool.size` so both capture/check lines are reachable for a bot playing one color.
   - Fix `OpeningExplorer.recognize` (L144–158): Return `null` for non-standard variants, match by normalized FEN/transposition key, and fix ECO codes (`B15` for `1. e4 c6 2. d4 d5 3. Nc3`, `D02` for `1. d4 Nf6 2. Bf4`).
   - Fix `ChessSoundEngine.kt`: Replace unbounded `AudioTrack` creation + `Thread.sleep` (L47–52, L124–155) with a `SoundPool` or single serialized playback queue with `try/finally { release() }`, bound `MODE_STATIC` frame count, add `shutdown()` called from `AcasMainViewModel.onCleared()`, and wire `BRILLIANT` / `ILLEGAL` events.
4. **ViewModel Concurrency & State Races (`AcasMainViewModel.kt`)**:
   - Offload `predictMaiaHumanMove` (L844), `executeStudioMove` legal-move/threat/opening computation (L568–764) off `Dispatchers.Main` onto `Dispatchers.Default`.
   - Fix bot-turn soft-locks: Call `triggerBotTurnIfNeeded()` at the end of `loadFenIntoStudio()`, `undoStudioMove()`, and `retryLastBlunder()` when it is the bot's turn. Clear `moveHistory`, `positionHistory`, `opening`, `evaluation`, and `opponentThreatMove` in `loadFenIntoStudio()`. Cancel `studioBotJob`, `coachStreamJob`, and active TTS cleanly when switching modes, variants, or resetting.
   - Fix Coach Match blunder-retry race (L781–793, L889–897): Wait for player move evaluation (or run bot move eval without cancelling player blunder classification) so `coachRetryPrompt` reliably triggers.
   - Fix premove execution (L767–779): Match `dropPiece` for Crazyhouse, disallow queueing premoves in `ANALYZE` mode or on the player's own turn (L399–405), and evaluate the bot's move cleanly before running the premove.
   - Verify `current.position.toFen() == pos.toFen()` before writing back `evaluateStudioPosition` results (L899–914); fix `init` 350ms eval race (L174–181); fix `CoachPayload` `evalBeforeCp`/`evalAfterCp` sign consistency (both White POV, L916–974); fix `runEloEyeBenchmark` sign inversion (`staticEvaluate` POV flip, L1380) and wrap in a cancellable `Job` with `try/finally { isRunning = false }`.
   - Fix `doppelMaiaProfiles` `SharingStarted.Lazily` (L130–132) -> `SharingStarted.Eagerly`; respect `!voiceEngine.isMuted.value` and `VoiceAdvancedConfig` in all TTS call sites (`evaluateLiveFen`, `requestCoachHint`, `askCoachQuestion`, `executeCoachTool`); write actual game result (`"1-0"`, `"0-1"`, `"1/2-1/2"`) in `saveStudioGameToArchive()` (L928–950); reject invalid UCI in `addBookSmithEntry()` (L1461–1483); pass `Studio` vs `Live` source cleanly to `LiveHudTelemetryBus`.

---

### 1E. Backend, Persistence, Voice, Service & Build Cleanup

1. **`ModelAssetManager.kt`**:
   - Fix `.tar.bz2` archive bug (L88–99, L134–175): Detect `.tar.bz2` / `.zip` downloads, extract them cleanly into a pack directory (or download raw `.onnx` + `tokens.txt` files directly), and validate extracted `.onnx` files before marking `isInstalled = true`.
   - Move `refreshInstalledStates()`, `deleteModel()`, `findBestInstalledLlmPath()`, and `findBestInstalledSherpaVoicePath()` onto `Dispatchers.IO` (never run blocking `File` I/O in `init` on Main).
   - Track active `okhttp3.Call` per model ID so `cancelDownload()` immediately aborts the socket; check `partFile.renameTo(outFile)` return value (L175); support SHA-256 verification and HTTP `Range` resume; track SAF-imported files in `states` so UI reflects installed custom models.
2. **`StreamingVoiceEngine.kt`**:
   - Fix duplicate `utteranceId` bug (L68–71): Generate **one** `val uid = UUID.randomUUID().toString()` and pass it to both `Bundle` and `engine.speak(...)`.
   - Make `isReady` `@Volatile` and reset `isReady = false` in `shutdown()`. Override API 21+ `onError(utteranceId: String?, errorCode: Int)`. Track pending utterance count so `_isSpeaking` does not flicker `false` between queued sentences.
   - Request/abandon `AudioFocusRequest` (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) around speech; apply active locale from settings with `LANG_MISSING_DATA`/`LANG_NOT_SUPPORTED` fallback; apply `VoiceAdvancedConfig` (selected Android TTS voice, pitch, speed, volume, interrupt vs queue).
3. **`AcasPreferencesStore.kt`**:
   - Add `.catch { if (it is IOException) emit(emptyPreferences()) else throw it }` to DataStore `data.map` (L185).
   - Update `exportConfigJson` and `importConfigJson` (L274–337) to serialize/restore **100% of `AcasSettings` fields** (including the 18 currently dropped fields plus the new `LlmAdvancedConfig`, `VoiceAdvancedConfig`, `EngineBoardTweaksConfig`, and Update preferences). Use `opt*` per-key resilient parsing with `.coerceIn(...)` clamping and `parseEngineProfiles` validation so a single bad key never breaks import.
4. **`AcasDatabase.kt` & `AcasLocalRepository.kt`**:
   - Remove `.fallbackToDestructiveMigration(dropAllTables = true)` (L138); bump to `version = 2` with an explicit `Migration(1, 2)` adding `@Index` on `BookSmithEntryEntity(fenKey)`, unique index on `(bookName, fenKey, uciMove)`, and `@Index` on `timestampMs` for `ArchivedGameEntity` and `EloEyeSessionEntity`.
   - Wrap `saveDoppelMaia`, `activateDoppelMaia`, `deleteDoppelMaia` (promoting a fallback active profile), and `ensureDefaultsSeeded` in Room `@Transaction` + a one-time DataStore `defaultsSeeded` flag so deleted profiles/books never resurrect. Keep castling rights in `fenKeyOf` (L115–118).
5. **`FloatingHudService.kt`**:
   - Check `Settings.canDrawOverlays(this)` *before* `startForegroundSafely()`, return `START_NOT_STICKY` when stopped/denied, wrap `startForeground` / `startForegroundService` in `try/catch (SecurityException / ForegroundServiceStartNotAllowedException)`, and call `stopSelf()` if `addView` throws.
   - Null all view/manager refs (`windowManager`, `headerText`, `moveLineText`, `coachLineText`, `layoutParams`) in `detachOverlayWindow()`. Clamp dragged `params.x`/`params.y` to screen bounds, invoke `performClick()` on tap, and use a monochrome vector small icon for the foreground notification (L117).
6. **Build, Manifest & Asset Cleanup (`app/build.gradle.kts`, `gradle/libs.versions.toml`, `AndroidManifest.xml`, `res/drawable/`)**:
   - Remove unused `libs.moshi.kotlin` and `"ksp"(libs.moshi.kotlin.codegen)` (`app/build.gradle.kts:125, 143`).
   - Replace global `android:usesCleartextTraffic="true"` (`AndroidManifest.xml:22`) with a `res/xml/network_security_config.xml` permitting cleartext only for `localhost` / `127.0.0.1` / LAN debug engines.
   - Delete the 2 unreferenced duplicate drawables (~1.17 MB dead bloat): `img_app_icon_fg_1796230098974.jpg` and `img_hero_chess_arena_1796230250936.jpg`.

---

## Phase 2: Visual Polish, Semantic Theme Tokens & Chess.com Visual Fidelity

### 2A. Refined Matte Charcoal & Chess Green Palette + 6 Reactive Themes (`Color.kt`, `Theme.kt`)
- Mark `AcasAppThemePalette`, `BoardThemeColors`, and `ArrowStylePalette` as `@Immutable`. Switch `LocalAcasTheme` (`Theme.kt:13`) from `staticCompositionLocalOf` to `compositionLocalOf` and memoize `appThemeById`, `buildColorScheme`, and `buildAcasTypography` with `remember` (`Theme.kt:95–100`).
- Make all legacy top-level dark constants in `Color.kt` (L9–64) `private` so no screen can bypass the active theme.
- Add semantic tokens to `AcasAppThemePalette`: `premoveAccent`, `premoveContainer`, `onPremoveContainer`, `onDanger`, `dangerContainer`, and theme-harmonized move-quality tokens (`qualityBrilliant`..`qualityBlunder`). Replace all hardcoded neon-magenta `#E040FB` premove chips with `theme.premoveAccent` / `theme.premoveContainer` / `theme.onPremoveContainer`.
- Recalibrate the default **Warm Obsidian** palette (`"warm_obsidian"`) to Chess.com-inspired high-contrast Matte Charcoal & Chess Green:
  - Background: `#1A1917` -> `#141311`
  - Stepped Surfaces: `#252320` surface, `#2E2C28` raised container, `#1C1B18` recessed well, `#3A3732` crisp `1.dp` hairline borders
  - Primary: `#81B64C` fill, `#9AD164` highlight, `#0F1A07` on-primary
  - Secondary: `#5BA4CF` tournament sky-slate
  - Premove Accent: `#B469E8` (dark) / `#7D35B5` (light) with soft translucent container
  - Destructive: `#D9534F` with WCAG AA `onDanger` contrast
- Fix `alabaster_daylight` (`Color.kt:359–360`, `Theme.kt:68–69`) so `accentBright` luminance convention and stepped light `surfaceContainerLow` / `surfaceContainer` elevation tokens are consistent across all 6 themes (`warm_obsidian`, `espresso_walnut`, `nordic_slate`, `midnight_forest`, `crimson_velvet`, `alabaster_daylight`).

### 2B. Hybrid Online-Cached Chess.com HD Piece Sets (`ChessComPieceSpriteCache.kt`)
- Create `com.example.ui.ChessComPieceSpriteCache` using the existing `OkHttpClient`:
  - Maps all 8 `PieceVisualStyle` IDs (`neo`, `classic`, `wood`, `glass`, `alpha`, `metal`, `gothic`, `icy_sea`) and 12 `(PieceColor, PieceType)` keys (`wp`, `wn`, `wb`, `wr`, `wq`, `wk`, `bp`, `bn`, `bb`, `br`, `bq`, `bk`) to `https://images.chesscomfiles.com/chess-themes/pieces/{theme}/150/{piece}.png` (with `https://www.chess.com/chess-themes/pieces/{theme}/150/{piece}.png` fallback).
  - Implements a 2-tier cache: in-memory `LruCache<String, ImageBitmap>` + internal disk cache (`context.cacheDir/chesscom_pieces/{theme}/{piece}.png`).
  - Emits a `StateFlow<Int>` recomposition tick per loaded set without blocking the UI thread.
  - In `ChessgroundBoardCanvas.kt` and Settings 8-set swatch previews (`AcasToolsScreen.kt`), draw the cached `ImageBitmap` with `FilterQuality.High` when available and fall back instantaneously to the fixed procedural vector renderer (`ChessPieceRenderer.kt`) while downloading or offline.

### 2C. Chess.com-Style Illustrated Bot & Coach Avatars
- Replace the 6 oversized dark stock JPGs (`img_coach_*.jpg`, 2.78 MB total) with crisp, vibrant, Chess.com-style vector-editorial illustrated circular portraits (compressed WebP/PNG at ~256×256px) for every Bot (`Martin`, `Emir`, `Nelson`, `Wendy`, `Antonio`, `Komodo GM`) and every Coach (`Coach Danny`, `GM Vektor`, `Blitz Viper`, `Prof. Korolev`, `WGM Elena`, `Master David`), giving each character a distinct friendly personality on a color-blocked circular backdrop.

---

## Phase 3: Easy In-App Update Architecture ("Update" Button + Popup Dialog, No Repeated Manual Downloads)

Design a clean, modular, zero-bloat **Two-Tier Update System** in `com.example.update` so the user can update both lightweight code/scripts instantly and full app builds with a single tap—never needing to manually hunt/re-download APKs again:

### 3A. Manifest Schema (`remote_manifest.json`, hosted on GitHub Releases / raw repo / user-configured URL)
Configure default URL via `BuildConfig.UPDATE_MANIFEST_URL` in `app/build.gradle.kts` (plus an optional editable URL override in Advanced Settings):

| Field | Purpose |
|---|---|
| `appVersionCode`, `appVersionName`, `apkUrl`, `apkSha256`, `mandatory`, `changelog[]` | **Tier 2 (APK Update)**: Triggers in-app popup when `appVersionCode > BuildConfig.VERSION_CODE`. |
| `hotPatchVersion`, `bridgeScriptUrl`, `bridgeScriptSha256`, `openingBookUrl`, `openingBookSha256`, `coachPromptsUrl` | **Tier 1 (Instant Hot-Patch OTA)**: Updates Live Arena JS bridge scripts, opening books, and coach prompt presets into `filesDir/ota/` with **zero APK reinstall** and instant reload! |

### 3B. Implementation Details
1. **Manifest & FileProvider (`AndroidManifest.xml` + `res/xml/file_paths.xml`)**:
   - Add `<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />`.
   - Register `androidx.core.content.FileProvider` (`android:authorities="${applicationId}.fileprovider"`, `exported="false"`, `grantUriPermissions="true"`) with `<cache-path name="apk_updates" path="updates/" />`.
2. **`AppUpdateManager.kt` (`com.example.update`)**:
   - Exposes `StateFlow<AppUpdateState>`: `Idle`, `Checking`, `UpToDate(checkedAtMs)`, `HotPatchAvailable(version, notes)`, `ApkAvailable(versionCode, versionName, changelog, mandatory, sizeBytes)`, `Downloading(progress: Float, label: String)`, `Verifying`, `ReadyToInstall(apkFile: File)`, `HotPatchApplied(version)`, `Error(message: String)`.
   - Uses `OkHttpClient` on `Dispatchers.IO` with a tracked cancellable `Call` reference.
   - **Tier 1 Hot-Patch Flow**: Downloads updated `bridge_script.js` / `openings.json` to `filesDir/ota/tmp`, verifies SHA-256, atomically swaps into `filesDir/ota/`, and notifies `AcasWebBridgeScripts` / `OpeningExplorer` to reload live (with safe fallback to bundled defaults if missing or corrupt).
   - **Tier 2 APK Self-Update Flow**: Streams APK to `cacheDir/updates/acas-${versionCode}.apk` reporting download progress, verifies SHA-256 checksum, checks `packageManager.canRequestPackageInstalls()` on API 26+ (routing to `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` if not yet granted), and launches `Intent(Intent.ACTION_VIEW)` with `FileProvider.getUriForFile(...)`, MIME `"application/vnd.android.package-archive"`, and `FLAG_GRANT_READ_URI_PERMISSION or FLAG_ACTIVITY_NEW_TASK`.
3. **Persistence & UI (`AcasPreferencesStore.kt`, `AcasMainViewModel.kt`, `AcasToolsScreen.kt`)**:
   - Persist `lastUpdateCheckMs`, `skippedVersionCode`, `installedHotPatchVersion`, `autoCheckUpdates`, and `customUpdateManifestUrl` in `AcasSettings` (and JSON backup).
   - Add a prominent **"Update"** button (with a subtle notification dot when an update or hot-patch is available) in the Settings/Tools header and Advanced Hub.
   - Tapping **"Update"** (or an automatic startup check when `autoCheckUpdates == true` and `versionCode != skippedVersionCode`) opens a themed **Update Popup Dialog** showing current vs. new version, changelog bullets, `LinearProgressIndicator` during download/verification, and **Update Now / Apply Hot-Patch / Install / Cancel / Later / Skip Version / Retry** actions.

---

## Phase 4: PocketPal-Grade Advanced Settings Hub, Hybrid Coach Runtime & Voice/TTS Studio

### 4A. Persisted Data Models (`AcasPreferencesStore.kt` — DataStore + Full JSON Export/Restore)
Extend `AcasSettings` cleanly with three focused config data classes (all `@Immutable`):

1. **`LlmAdvancedConfig`**:
   - **Backend**: `coachBackendMode` (`LOCAL_OFFLINE` | `GEMINI_CLOUD`), `geminiModelId` (`gemini-4-hydrogen` | `gemini-3.5-flash-lite` | `gemini-3.8-flash`), `geminiThinkingLevel` (`LOW` | `MEDIUM` | `MINIMAL`, validated per model).
   - **PocketPal Hardware & Context**: `cpuThreads` (`1..Runtime.getRuntime().availableProcessors()`), `gpuOffloadEnabled`, `gpuLayers` (`0..99`), `flashAttentionMode` (`OFF` | `ON` | `AUTO`), `contextSize` (`512..8192`), `batchSize` (`128..1024`), `microBatchSize` (`64..512`), `kvCacheTypeK` & `kvCacheTypeV` (`f16` | `q8_0` | `q4_0`), `useMmap`, `useMlock`, `keepModelInMemory`, `autoOffloadLowMem`.
   - **Sampling & Prompting**: `temperature` (`0.0f..1.5f`), `topP` (`0.1f..1.0f`), `topK` (`1..100`), `minP` (`0.0f..0.5f`), `repeatPenalty` (`1.0f..1.5f`), `maxPredictTokens` (`64..2048`), `customSystemPrompt`.
2. **`VoiceAdvancedConfig`**:
   - `selectedSystemVoiceName` (`"system_default"` or exact Android `Voice.name`), `voicePitch` (`0.6f..1.5f`), `voiceSpeed` (`0.6f..1.8f`), `voiceVolume` (`0.0f..1.0f`), `interruptPreviousSpeech`, `speakBestMove`, `speakBlundersOnly`, `speakOpeningNames`, `speakNaturalNotation`.
3. **`EngineBoardTweaksConfig`**:
   - `autoPromoteQueen`, `evalBarMaxPawns` (`4` | `8` | `12`), `premoveSafetyThresholdCp`, `globalEngineContempt` (`-100..100`), `moveOverheadMs`, `defaultLiteShieldEnabled`.

### 4B. Advanced Settings Hub UI (`AcasToolsScreen.kt` + Quick Button in `EnginesModelsScreen.kt`)
- Add an `ADVANCED("advanced", "Advanced")` sub-tab to `AcasToolTab` (and a quick `"Advanced LLM Tuning"` button in `EnginesModelsScreen.kt` that navigates directly to it).
- Organize into **5 clean collapsible cards** (using `AnimatedVisibility`, no wall of 16 flat toggles):
  1. **AI Coach Backend & Gemini Model**: `LOCAL_OFFLINE` vs `GEMINI_CLOUD` toggle, Gemini model & validated thinking-level selector, live Firebase App Check / connection status badge.
  2. **PocketPal Local LLM Hardware**: Live device CPU core gauge + thread slider, GPU offload switch & layers slider, Flash Attention 3-way selector (`OFF`/`ON`/`AUTO`), Context/Batch/uBatch chips, KV Cache K/V quant pills (`f16`/`q8_0`/`q4_0`), `mmap`/`mlock`/`keepModelInMemory`/`autoOffloadLowMem` toggles, and a **live estimated RAM footprint** gauge (base model size + KV cache estimate based on `contextSize` and K/V quant).
  3. **LLM Sampling & Prompting**: Sliders for Temperature, Top-P, Top-K, Min-P, Repeat Penalty, Max Tokens + editable Custom System Prompt + Reset Preset button.
  4. **Voice & TTS Studio**: Live enumerated Android `TextToSpeech.voices` picker with search/filter, locale badge, and **1-tap Test Voice** button; Pitch/Speed/Volume sliders; Interrupt vs Queue toggle; Speech Event Filters (`Best Move`, `Blunders Only`, `Opening Names`, `Natural Notation`).
  5. **Engine, Board & Updates**: Auto-Promote Queen toggle, Eval Bar pawn cap (`4`/`8`/`12`), Contempt (`-100..100`), Move Overhead (ms), Premove Safety threshold (cp), Default Lite Shield toggle, Custom Update Manifest URL + Check for Updates button, and **Reset All Defaults**.

### 4C. Hybrid Coach Runtime & Firebase AI Logic (`Lfm3ChessCoach.kt`, `GeminiChessCoach.kt`, `MainActivity.kt`)
- Keep `Lfm3ChessCoach` as the instant offline fallback (fixing its main-thread `File.exists()` check, case-insensitive extension matching, `Locale.US` formatting, unique `CoachMessage.id` via `AtomicLong`, and applying `NpcPersona.systemPrompt` + `customSystemPrompt` + `LlmAdvancedConfig` to local runtime payloads).
- Wire **Firebase AI Logic** (only when user approves the Firebase setup gate):
  - Call `configureAppCheck(this, intent)` in `MainActivity.onCreate()` before `setContent`.
  - Initialize `Firebase.ai.generativeModel(...)` lazily with the user's `temperature`, `topP`, `topK`, `maxOutputTokens`, validated `thinkingConfig`, and `systemInstruction` (combining active Coach persona + `customSystemPrompt`).
  - Default primary model: `gemini-4-hydrogen` (`ThinkingLevel.LOW`) with automatic **25s/35s split-timeout failover** to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`).
  - Stream response chunks directly into the Coach chat drawer and `StreamingVoiceEngine`, grounded in the active FEN, Multi-PV lines, and move quality, with graceful offline error surfacing and automatic fallback to offline coach if disconnected.

---

## Phase 5: Mandatory Verification Checklist (Run Before Completing)

Do not declare completion until all checks pass:

1. **Build & Static Checks**:
   - `./gradlew :app:assembleDebug` and `./gradlew :app:testDebugUnitTest` pass with zero errors and zero new deprecation/Lint blockers.
   - Grep `OnboardingScreen.kt`, `EnginesModelsScreen.kt`, `AnalysisStudioScreen.kt`, `LiveArenaScreen.kt`, and `AcasToolsScreen.kt` to confirm **0 references** to hardcoded dark color constants or `#E040FB`.
2. **Board & Engine Verification**:
   - Verify all 8 Chess.com HD piece sets load, cache, render cleanly on both the board and Settings swatches, and fall back smoothly when offline.
   - Verify drag-and-drop (including off-board cancel snapback, premove drag during bot turn, no 1-frame flash, no double slide, no ghost piece on flip/undo/bot move) and Promotion Picker when `autoPromoteQueen == false`.
   - Verify concurrent Studio + Bot + Live Arena + EloEye runs have zero data races, clean coroutine cancellation, accurate eval bar resets on site switch, and correct Chess960/Atomic/Crazyhouse/Antichess/Horde/draw rules.
3. **UI, Animations & Update Verification**:
   - Verify `FloatingGlassDock` smooth sliding indicator, press physics, zero label truncation at 360dp width, and zero shadow clipping across all 6 themes (especially `alabaster_daylight`).
   - Verify Live Arena fullscreen toggle preserves WebView state and floating pill clamps dynamically to viewport bounds.
   - Verify the **Update** button opens the Update Popup Dialog, handles `UpToDate` / `HotPatchAvailable` / `ApkAvailable` / `Downloading` / `Error` states cleanly, verifies SHA-256, and launches `FileProvider` install cleanly on API 26+.
   - Verify JSON Export/Restore preserves 100% of `AcasSettings` (including `LlmAdvancedConfig`, `VoiceAdvancedConfig`, `EngineBoardTweaksConfig`, and Update preferences).
