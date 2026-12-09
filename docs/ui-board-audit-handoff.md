# UI / board audit handoff (board drag, recomposition, theme)

Scope: `ChessgroundBoardCanvas.kt`, `BoardInputRules.kt`, `ChessPieceRenderer.kt`,
`ChessComPieceSpriteCache.kt`, `BoardOverlaysSheet.kt`, bounded parts of `AnalysisStudioScreen.kt`,
`AcasBento2026Kit.kt`, `AcasGlassNeumorphKit.kt`, `StudioActionButton.kt`, theme files,
`RecompositionDebugOverlay.kt`, `BoardTacticalAnalyzer.kt`, plus targeted `rg` across `ui/`.
Files owned by earlier handoffs were not touched (`NativeStockfishClient.kt`, `AcasDatabase.kt`,
`LiveArenaScreen.kt`, `AcasWebBridgeScripts.kt`, `LiveOriginPolicy.kt`, `app/build.gradle.kts`,
`third_party/`, `app/src/main/assets/`).

Base: `863fb66` (merge of PR #36). Nothing here has been compiled or run (no JDK 21 /
Android SDK in this sandbox: `java: command not found`).

**Adaptation note.** The delivered `docs/ui-board-audit.patch` was authored against a slightly
different tree: its context expected `boardOffsetToSquare`/`resolveDragDropTarget` in
`BoardInputRules.kt` and a `produceState`-based `BoardLegalSnapshot` in `ChessgroundBoardCanvas.kt`
that never existed in this repository's history (`git log -S` is empty for both). The backend patch
matched this tree exactly and applied verbatim; the UI patch was therefore applied file-by-file —
the six hunks whose context matched (`AnalysisStudioScreen.kt`, `theme/Color.kt`,
`TacticalPuzzleWorkspace.kt`, `AcasBento2026Kit.kt`, `AcasToolsScreen.kt`, `ThemeTokenTest.kt`)
applied with `git apply`, and the three divergent files were re-implemented against this tree with
the same intent (details below). `docs/ui-board-audit.patch` was regenerated from the final diff,
so it applies cleanly to `863fb66`.
Line numbers below refer to the patched files.

---

## Fixed in the patch

### P0

1. **Stale legal-move snapshot shown after every move — verified not present in this tree (no
   change needed).** The patch's premise (legal moves computed on `Dispatchers.Default` via
   `produceState`, keeping the previous position's value until the new one lands) does not exist
   here. `ChessgroundBoardCanvas.kt:368-378` computes `posFen`, `legalMovesNow`, `legalUciSet` and
   `checkedKingSquare` synchronously in `remember(position)` during composition, so the snapshot
   always belongs to the displayed position — there is no async window to gate, and the three
   symptoms (old check halo, PV filtering against the old legal set, old drag targets from a stale
   snapshot) cannot occur. `legalTargets` (selected-square dots) comes from ViewModel state set
   synchronously in tap handlers. Consequently `isLegalSnapshotCurrent` and its test were **not**
   carried over — they would be dead code. The one real stale-target window that does exist here is
   mid-drag across an opponent's reply; that is cleared by item 4 below.
2. **Drag picked up the wrong piece near square edges** - `ChessgroundBoardCanvas.kt:581-583`,
   `:599-600`; `BoardInputRules.kt:31`. `detectDragGestures` reports the start only after touch
   slop, by which time the finger can be over the next square, so a drag started near an edge lifted
   the neighbouring piece (or nothing). A non-consuming
   `awaitEachGesture { awaitFirstDown(requireUnconsumed = false) }` observer records the touch-down
   point (verified against the androidx source: the block runs first, so the inner `awaitFirstDown`
   captures the current gesture's down, and the call loops per gesture) and `dragOriginSquare(...)`
   resolves the origin from it, falling back to the slop position when no down point was recorded.
   The offset→square mapping itself was extracted to `boardOffsetToSquare`
   (`BoardInputRules.kt:19`) with `offsetToSquare` (`ChessgroundBoardCanvas.kt:1419-1420`)
   delegating to it, so one implementation serves taps, drags and tests.
3. **`BoardInputRulesTest` clamping coverage** - `app/src/test/java/com/example/ui/BoardInputRulesTest.kt:34-44`.
   This tree's test file did not yet contain the off-board assertion at all (another symptom of the
   base divergence), so the corrected expectation — `boardOffsetToSquare(999f, -20f, 10f,
   flipped = false)` returns `Square(7, 7)` (h8: clamped top-right with White at the bottom),
   consistent with the mapping's first assertion — was added together with mid-board and flipped
   cases. Confirm with the unit-test command below.

### P1

4. **Premove drag cancelled when the opponent replies** - `ChessgroundBoardCanvas.kt:516-540`.
   `LaunchedEffect(posFen, flipped)` cleared every drag on any position change, so a premove drag in
   progress was dropped the moment the bot or opponent moved. The drag now survives when the board
   did not flip and the same piece is still on its origin square (`keepDragAcrossPositionChange`,
   `BoardInputRules.kt:49`); stale drag targets are cleared on every change either way. Gesture
   bookkeeping lives in `BoardDragMemory` (`ChessgroundBoardCanvas.kt:1423-1427`, never read in
   composition or draw): the dragged piece is recorded at drag start (`:615`) and cleared on drop /
   cancel (`:663`, `:689`) and on a dropped drag (`:531`). Drops are still validated by the
   ViewModel (`tryMoveStudio`).
5. **Maia trainer pane sat 8 dp under the floating dock** - `AcasToolsScreen.kt:1229`.
   The dock reserves 80 dp above the navigation bar (60 dp pill + 2 x 10 dp padding,
   `AcasBento2026Kit.kt:479`) but the pane reserved 72 dp. Now `FloatingDockReservedHeight + 8.dp`,
   with the constant exported next to `FloatingPillBottomDock`.
6. **Fullscreen Studio rebuilt the FEN string twice per streaming snapshot** -
   `AnalysisStudioScreen.kt:2005` (used at `:2053`, `:2131`). Now `remember(studio.position)`.
7. **Hard-coded light-mode hairline in Tactical Puzzles** - 8 sites in `TacticalPuzzleWorkspace.kt`
   (`:148`, `:177`, `:232`, `:263`, `:322`, `:703`, `:726`, `:824`) used
   `if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)` (one used `0x12000000`).
   New palette token `cardHairline` (`theme/Color.kt:121`) with the same values; all sites use it.

Tests added (plain JUnit, no Robolectric, no ViewModel):
- `BoardInputRulesTest`: flipped/unflipped clamping of `boardOffsetToSquare`, `dragOriginSquare`
  (touch-down wins over slop, fallback without a down point, flipped board), and
  `keepDragAcrossPositionChange`.
- `ThemeTokenTest`: `cardHairline` matches each palette; palette ids are unique.

---

## Open findings (not changed)

### P1

8. **Whole Analysis Studio body recomposes on every engine snapshot** - `AnalysisStudioScreen.kt:153`
   reads the entire `studioState`; streaming updates arrive about every 90 ms, so the ~2,000-line
   screen body re-executes each time. Children with unchanged inputs skip (strong skipping), but the
   body work and allocations still run. Fix: hoist the board + eval bar into a child composable that
   collects narrow flows (`studioState.map { it.evaluation }.distinctUntilChanged()`, likewise
   `barEvaluation`), or pass `() -> EngineEvaluation?` lambdas so reads happen in the child. Profile
   with `RecompositionDebugOverlay` before and after.
9. **Per-frame allocations in the board draw lambda** - `ChessgroundBoardCanvas.kt:717`
   (`visiblePvs` `take/filter` each frame), `:806` (`Brush.radialGradient` for the check halo each
   frame), `:875`, `:1015`, `:1052`, `:1074`, `:1096` (`ChessMove.fromUci` for every arrow each
   frame). During a drag the canvas redraws on every pointer event (60-120 Hz), so these become GC
   churn. Fix: precompute parsed arrows with `remember(evaluation, legalUciSet, maxPvArrows, ...)`
   outside `Canvas {}` and cache the halo brush keyed by `(sqSize, checkedKingSquare, flipped)`.
10. **A drag redraws the entire board** - the lifted piece is drawn inside the single board `Canvas`
    (`:1270+`), so each finger move redraws 64 squares, overlays and arrows. Fix: draw the lifted
    piece in a small overlay layer positioned with
    `Modifier.graphicsLayer { translationX = ...; translationY = ... }` so drag frames only move one
    layer. Larger refactor; do after item 9.
11. **Studio hanging markers are computed during composition** - `AnalysisStudioScreen.kt:1984-1987`
    calls `BoardTacticalAnalyzer.findHangingPieces` inside `remember` (keyed on position, so once per
    position change while the toggle is on — but on the main thread, and its cost scales with the
    `countAttackers` allocations noted in the backend handoff). The ViewModel live sites
    (`AcasMainViewModel.kt:1445`, `:3898`, `:4065`) have the same shape. Move to
    `Dispatchers.Default` with a keyed snapshot (the same pattern as item 1's synchronous guarantee)
    if long lines stutter.

### P2

12. **Castling drag targets** - `ChessgroundBoardCanvas.kt` drag-start targets use `legalMoves.to`
    (`:617`); if castling is encoded king-to-g1/c1 only, dropping the king on its rook (Chess.com
    style, and required for Chess960) is not offered. Verify in `ChessBoardEngine` /
    `tryMoveStudio` and accept both encodings.
13. **Sprite cache** - `ChessComPieceSpriteCache.kt:106`, `:145`, `:155` update `_cacheRevision`
    with a non-atomic read-modify-write from IO coroutines (use `update { it + 1 }`);
    `prefetchStyle` (`:121`) ignores the failure backoff; `clearDiskCache` (`:150`) races with
    in-flight loads that repopulate memory. No P0: decode runs on `Dispatchers.IO`, memory is
    bounded (LruCache of 96 bitmaps at 150 px, roughly 8-9 MB), and the vector renderer is the
    fallback when offline.
14. **`recompositionDebugger` uses `Modifier.composed`** - `RecompositionDebugOverlay.kt:192`,
    applied to the board Surface. It costs a composed-modifier materialisation per recomposition
    even when disabled. Migrate to a `Modifier.Node` or apply only when debugging is enabled.
15. **Dock clearance magic numbers** - 108/112 dp spacers in `AnalysisStudioScreen.kt:1397`,
    `GameReviewWorkspace.kt:1540`, `AcasToolsScreen.kt:276`, `:1226`,
    `TacticalPuzzleWorkspace.kt:790`, `EnginesModelsScreen.kt:564`. All clear the 80 dp dock;
    migrate to `FloatingDockReservedHeight` plus spacing so a dock change cannot cause overlap.
16. **Remaining hard-coded colours** - `OnboardingScreen.kt:108` (`0x180F172A`, could use
    `cardHairline`), `:271` (`0x10342566` shadow spot); `GameReviewWorkspace.kt:1445` (fixed blue
    gradient, ignores palette accent); `AdvancedSettingsHub.kt:648-650` heat legend colours
    (should come from the same source as the board heatmap). Intentional and fine: eval-bar
    white/black (`ChessgroundBoardCanvas.kt:172-288`), piece materials (`ChessPieceRenderer.kt`),
    debug overlay, puzzle turn chip (`TacticalPuzzleWorkspace.kt:404`).
17. **Main-thread legal-move generation in Game Review** - `GameReviewWorkspace.kt:269-271`
    (inside `remember`, once per tap) and `:206` (line stepping). Acceptable today; move off-thread
    if long lines stutter. The same pattern holds for `ChessgroundBoardCanvas.kt:369`
    (`generateLegalMoves` in `remember`, once per position change) — fine at this cost, but it is
    why item 1 needs no async pipeline: moving it off-thread later must gate the snapshot by FEN.

### Checked and fine

- `BoardTacticalAnalyzer` is never called during composition *of the draw phase* or during draw; the
  composition-time site is item 11 above, keyed on position/player.
- `ChessPieceRenderer` caches paths, materials and brushes; no per-draw allocation found.
- Board paints and path are remembered (`ChessgroundBoardCanvas.kt:542`, `:555`); drag offset is
  read only in the draw phase (draw invalidation, not recomposition).
- Board lambdas (`onSquareTap`, `onDragMove`) capture only the stable ViewModel
  (`AnalysisStudioScreen.kt:760-761`, `:449-450`); with Kotlin 2.x strong skipping they are
  memoised.

---

## Verification

```bash
./gradlew --no-daemon :app:testDebugUnitTest --tests "com.example.ui.BoardInputRulesTest" --tests "com.example.ui.ThemeTokenTest"
./gradlew --no-daemon --max-workers=2 -Dorg.gradle.jvmargs="-Xmx3g -Dfile.encoding=UTF-8" -Dorg.gradle.parallel=false :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
./gradlew --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.ui.StudioActionButtonTest,com.example.ui.AppNavigationSmokeTest
```

Manual checks on a device (60 Hz and 120 Hz if available):
- Start a drag with the finger near the top edge of a piece's square: the touched piece lifts.
- Bot game: drag a premove while the bot is thinking; the drag survives the bot's reply and drops as a move.
- Make a move that gives check: the halo appears on the new king only, never on the old square.
- Tools > Maia trainer: the pane's bottom edge clears the floating dock.
- Tactical Puzzles in a light and a dark palette: card borders look as before.
