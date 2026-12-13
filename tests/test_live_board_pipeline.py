import unittest
from pathlib import Path


class LiveAndBoardPipelineTest(unittest.TestCase):
    def test_site_and_url_resets_clear_demand_selection(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        site = source.split('fun selectLiveSite(', 1)[1].split('fun onWebViewUrlChanged(', 1)[0]
        url = source.split('fun onWebViewUrlChanged(', 1)[1].split('fun setLiveHudExpanded(', 1)[0]
        for reset in (site, url):
            self.assertIn('cancelLiveAnalysisJobs()', reset)
            self.assertIn('demandSquare = null', reset)
        helper = source.split('private fun cancelLiveAnalysisJobs(', 1)[1].split('fun selectLiveSite(', 1)[0]
        for cancel in ('liveEvalJob?.cancel()', 'liveBarJob?.cancel()', 'neuralLiveJob?.cancel()'):
            self.assertIn(cancel, helper)
        self.assertIn('neuralLivePredictionFen = null', helper)
        self.assertIn('neuralLiveRequestedAnchor = null', helper)

    def test_only_top_moves_cancels_before_waiting_and_restarting(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        setter = source.split('fun setLiveOnlyTopMoves(', 1)[1].split('fun setTtsAnnouncePremove(', 1)[0]
        self.assertLess(setter.index('cancelLiveAnalysisJobs()'), setter.index('prefsStore.setLiveOnlyTopMoves(enabled)'))
        self.assertLess(setter.index('cancelLiveAnalysisJobs()'), setter.index('evaluateLiveFen('))
        # A timed-out settings wait must still restart analysis instead of stranding a blank overlay.
        self.assertNotIn('?: return@launch', setter)
        self.assertNotIn('!= enabled) return@launch', setter)

    def test_every_live_policy_toggle_cancels_all_jobs_first(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        setters = {
            'setMovesOnDemand': 'prefsStore.setMovesOnDemand(enabled)',
            'setOnlyCalculateOwnTurn': 'prefsStore.setOnlyCalculateOwnTurn(enabled)',
            'setLiveAlwaysMyTurn': 'prefsStore.setLiveAlwaysMyTurn(enabled)',
            'setLiveOnlyTopMoves': 'prefsStore.setLiveOnlyTopMoves(enabled)',
            'setReverseSideMode': 'prefsStore.setReverseSideMode(enabled)',
            'setShowPremoveArrow': 'prefsStore.setShowPremoveArrow(enabled)',
            'setShowOpponentMoveGuess': 'prefsStore.setShowOpponentMoveGuess(enabled)',
            'applyLowLatencyPreset': 'prefsStore.applyLowLatencyPreset()',
        }
        for name, anchor in setters.items():
            body = source.split(f'fun {name}(', 1)[1]
            body = body.split('\n    fun ', 1)[0]
            self.assertIn('cancelLiveAnalysisJobs()', body, name)
            self.assertLess(body.index('cancelLiveAnalysisJobs()'), body.index(anchor), name)

    def test_toggle_settings_waits_are_bounded(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        # Every settings.first wait inside a live toggle must sit inside a bounded timeout
        # so a failed preference write can never leak the restarting coroutine.
        for name in (
            'setMovesOnDemand', 'setOnlyCalculateOwnTurn', 'setLiveAlwaysMyTurn',
            'setLiveOnlyTopMoves', 'setReverseSideMode', 'setShowPremoveArrow', 'setShowOpponentMoveGuess',
        ):
            body = source.split(f'fun {name}(', 1)[1].split('\n    fun ', 1)[0]
            flat = ' '.join(body.split())
            self.assertEqual(
                flat.count('settings.first {'),
                flat.count('withTimeoutOrNull(1_000) { settings.first {'),
                name,
            )

    def test_premove_and_opponent_guess_toggles_restart_live_policy(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        for name in ('setShowPremoveArrow', 'setShowOpponentMoveGuess'):
            body = source.split(f'fun {name}(', 1)[1].split('\n    fun ', 1)[0]
            # These toggles gate off-turn searches, so enabling one must restart the
            # analysis instead of leaving the overlay empty until the next board move.
            self.assertIn('evaluateLiveFen(live.detectedFen,', body, name)

    def test_custom_import_applies_exif_for_every_supported_format(self):
        imp = Path('app/src/main/java/com/example/viewmodel/CustomBoardImageImporter.kt').read_text()
        self.assertIn('"image/png", "image/webp", "image/jpeg"', imp)
        self.assertIn('ExifInterface(temp.path)', imp)
        # Orientation must not be JPEG-exclusive: WebP/PNG can carry EXIF too.
        self.assertNotIn('if (bounds.outMimeType == "image/jpeg")', imp)

    def test_low_memory_evicts_full_board_textures(self):
        vm = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        atlas = Path('app/src/main/java/com/example/ui/BoardTextureAtlas.kt').read_text()
        pressure = vm.split('fun onLowMemoryPressure(', 1)[1].split('\n    fun ', 1)[0]
        self.assertIn('evictFullBoardCaches()', pressure)
        self.assertIn('application.registerComponentCallbacks(memoryCallbacks)', vm)
        self.assertIn('unregisterComponentCallbacks(memoryCallbacks)', vm)
        live = Path('app/src/main/java/com/example/ui/LiveArenaScreen.kt').read_text()
        self.assertNotIn('viewModel.onLowMemoryPressure()', live)
        self.assertIn('fun evictFullBoardCaches()', atlas)
        self.assertIn('fullBoards.evictStrongReferences()', atlas)
        cache = Path('app/src/main/java/com/example/ui/ReusableImageCache.kt').read_text()
        self.assertIn('WeakReference', cache)
        self.assertIn('strongValue = null', cache)
        self.assertNotIn('.recycle()', cache)

    def test_live_turn_guard_passes_both_prediction_settings(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        self.assertIn('s.onlyCalculateOwnTurn, observed.sideToMove == perspective, s.showPremoveArrow, s.showOpponentMoveGuess', source)
        screen = Path('app/src/main/java/com/example/ui/LiveArenaScreen.kt').read_text()
        renderer = Path('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt').read_text()
        self.assertIn('offTurnPredictions(live.evaluation, settings.showPremoveArrow, settings.showOpponentMoveGuess)', screen)
        self.assertIn('futureMoveCount == 0 || pvList.isEmpty()', renderer)

    def test_live_path_never_starts_independent_bar_search(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        self.assertNotIn('fun evaluateLiveBar(', source)
        live = source.split('fun evaluateLiveFen(', 1)[1].split('// STUDIO', 1)[0]
        self.assertIn('shareLiveBarWithMainSearch(fen)', live)
        self.assertIn('!useMaiaBar && eval.depth > 0) eval else it.barEvaluation', live)

    def test_mid_iteration_cutoff_keeps_live_arrows_and_eval_bar(self):
        tracker = Path('app/src/main/java/com/example/chess/UciPvTracker.kt').read_text()
        native = Path('app/src/main/java/com/example/chess/NativeStockfishClient.kt').read_text()
        persistent = Path('app/src/main/java/com/example/chess/PersistentUciWsClient.kt').read_text()
        lifecycle = Path('app/src/main/java/com/example/viewmodel/LiveSearchLifecycle.kt').read_text()
        vm = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        self.assertIn('(snapshot(bestMove) ?: snapshot(null))?.copy(isFinal = true)', tracker)
        self.assertIn('lastBoundedLine = parsed', native)
        self.assertIn('(boundedBest ?: lastBoundedLine)?.let', native)
        terminal = native.split('val finalSnap = if (best != null)', 1)[1].split('if (finalSnap != null)', 1)[0]
        self.assertLess(terminal.index('tracker.finalSnapshot(best)'), terminal.index('lastBoundedLine'))
        self.assertIn('isFinal = true', terminal)
        self.assertIn('search.tracker::finalSnapshot', persistent)
        self.assertIn('deepest completed exact depth', persistent)
        self.assertIn('copy(isEvaluating = false)', lifecycle)
        self.assertIn('else copy(evaluation = null, barEvaluation = null, isEvaluating = false)', lifecycle)
        self.assertIn('evaluation = if (com.example.live.shouldPublishLiveEngineUpdate', vm)
        self.assertNotIn('barEvaluation = if (hypothetical || s.movesOnDemand) null', vm)
        self.assertIn('barEvaluation = if (!hypothetical && !s.movesOnDemand && !useMaiaBar && eval.depth > 0) eval else it.barEvaluation', vm)
        self.assertIn('sampleFusion = update.isFinal) else it.evaluation', vm)
        board = Path('app/src/main/java/com/example/ui/ChessgroundBoardCanvas.kt').read_text()
        self.assertIn('evaluation.fen == posFen', board)
        self.assertIn('live.barEvaluation?.fen == live.detectedFen', Path('app/src/main/java/com/example/ui/LiveArenaScreen.kt').read_text())

    def test_disabling_moves_on_demand_has_a_bounded_nonblank_fallback(self):
        vm = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        setter = vm.split('fun setMovesOnDemand(', 1)[1].split('fun setConcealTrigger(', 1)[0]
        self.assertIn('withTimeoutOrNull(1_000)', setter)
        self.assertIn('it.copy(demandSquare = null, isEvaluating = false)', setter)
        self.assertIn('start one unrestricted search explicitly', setter)
        self.assertIn('evaluateLiveFen(live.detectedFen,', setter)
        self.assertIn('forceUnrestricted = !settingsReady', setter)
        self.assertNotIn('evaluation = null', setter)
        lifecycle = Path('app/src/main/java/com/example/viewmodel/LiveSearchLifecycle.kt').read_text()
        self.assertIn('awaitSettings()', lifecycle)
        self.assertNotIn('if (!awaitSettings()) return', lifecycle)
        self.assertIn('if (currentSession() != session) return', lifecycle)

    def test_live_policy_restarts_preserve_observed_position_overlay(self):
        vm = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        for name in ('setMovesOnDemand', 'setLiveAlwaysMyTurn', 'setOnlyCalculateOwnTurn',
                     'setLiveOnlyTopMoves', 'setReverseSideMode', 'applyLowLatencyPreset'):
            body = vm.split(f'fun {name}(', 1)[1].split('\n    fun ', 1)[0]
            self.assertNotIn('evaluation = null', body, name)
            self.assertNotIn('barEvaluation = null', body, name)
        live = vm.split('fun evaluateLiveFen(', 1)[1].split('// STUDIO', 1)[0]
        self.assertIn('evaluation = if (it.detectedFen != fen) null else it.evaluation', live)
        self.assertIn('barEvaluation = if (it.detectedFen != fen) null else it.barEvaluation', live)
        self.assertIn('primaryEval else it.barEvaluation', live)
        self.assertNotIn('else _liveState.update { it.copy(barEvaluation = null) }', live)

    def test_dynamic_color_control_and_extended_editor_fen_are_available(self):
        sheet = Path('app/src/main/java/com/example/ui/BoardOverlaysSheet.kt').read_text()
        self.assertIn('Android Dynamic Color', sheet)
        self.assertIn('checked = settings.useDynamicColor', sheet)
        self.assertIn('onCheckedChange = onToggleDynamicColor', sheet)
        self.assertIn('testTag("overlay_dynamic_color")', sheet)
        editor = Path('app/src/main/java/com/example/ui/BoardEditorSheet.kt').read_text()
        validation = editor.split('internal fun validateEditorFen(', 1)[1]
        self.assertIn('KQkqABCDEFGHabcdefgh', validation)
        self.assertIn("ch == '~' && previousWasPiece", validation)
        self.assertIn('editorCastlingRights(parsed.board, castling)', validation)
        self.assertIn('castlingRights = editorCastlingRights(board, castling)', validation)

    def test_external_overlay_toggle_clears_the_bridge_without_stopping_engine(self):
        screen = Path('app/src/main/java/com/example/ui/LiveArenaScreen.kt').read_text()
        store = Path('app/src/main/java/com/example/data/AcasPreferencesStore.kt').read_text()
        self.assertIn('settings.liveRenderExternal,', screen)
        self.assertIn('|| !settings.liveRenderExternal', screen)
        self.assertIn('liveRenderExternal = p[Keys.LIVE_RENDER_EXTERNAL] ?: true', store)

    def test_demand_press_reconciles_observed_fen_and_never_searches_stale_board(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        press = source.split('fun onWebViewBoardPress(', 1)[1].split('fun evaluateLiveFen(', 1)[0]
        self.assertIn('FenValidation.reconcileObservedPosition(parsed)', press)
        self.assertIn('observed.toFen() != live.detectedFen', press)
        self.assertIn('evaluateLiveFen(live.detectedFen,', press)

    def test_demand_restricts_native_remote_and_fusion_without_raw_fallback(self):
        coordinator = Path('app/src/main/java/com/example/chess/MultiEngineCoordinator.kt').read_text()
        ws = Path('app/src/main/java/com/example/chess/PersistentUciWsClient.kt').read_text()
        fusion = Path('app/src/main/java/com/example/chess/FusionStockfishClient.kt').read_text()
        vm = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        self.assertIn('profile.searchNodes, profile.searchMoves', ws)
        self.assertIn('profile.searchNodes, profile.searchMoves', fusion)
        self.assertIn('if (wsProfile.searchMoves.isNotEmpty())', coordinator)
        self.assertIn('emit(incompleteRestrictedSearch(pos, wsProfile.name))', coordinator)
        self.assertIn('if (stockfishProfile.searchMoves.isNotEmpty())', coordinator)
        self.assertIn('update.failureReason != null', vm)
        self.assertIn('clearIncompleteSearch(fen,', vm)
        self.assertIn('analysisGeneration == liveAnalysisGeneration', vm)
        self.assertIn('restartCurrentLiveSession(', vm)
        self.assertIn('demandRequest == liveDemandSettingsGeneration', vm)
        self.assertIn('restrictedMoves = demandMoves', vm)
        self.assertIn('allowedMoves = if (s.movesOnDemand) demandMoves.toSet() else null', vm)
        self.assertIn('raw.topMoves.filter { it.move.uci in demandMoves }', vm)
        self.assertGreaterEqual(vm.count('_liveState.value.demandSequence != demandSequence'), 2)

    def test_remote_uci_respects_zero_and_sub_150ms_caps(self):
        coordinator = Path('app/src/main/java/com/example/chess/MultiEngineCoordinator.kt').read_text()
        ws = Path('app/src/main/java/com/example/chess/PersistentUciWsClient.kt').read_text()
        self.assertIn('wsProfile.moveTimeMs.coerceIn(0, 15_000)', coordinator)
        self.assertIn('moveBudgetMs.coerceIn(0, 15_000)', ws)
        self.assertIn('computeSearchTimeoutMs(moveBudgetMs, profile.depth, profile.searchNodes)', ws)
        self.assertNotIn('moveBudgetMs.coerceIn(150, 15_000)', ws)

    def test_bullet_preset_can_capture_restore_and_reset_controls(self):
        store = Path('app/src/main/java/com/example/data/AcasPreferencesStore.kt').read_text()
        ui = Path('app/src/main/java/com/example/ui/AcasToolsScreen.kt').read_text()
        self.assertIn('suspend fun saveBulletPreset(s: AcasSettings)', store)
        self.assertIn('serializeEngineProfiles(s.engineProfiles)', store)
        for key in ('delay', 'arrows', 'own', 'premove', 'opponent', 'finalOnly', 'demand', 'alwaysTurn', 'reverse', 'future'):
            self.assertIn(f'put("{key}",', store)
            self.assertIn(f'custom.opt', store)
        self.assertIn('return@edit', store)
        self.assertIn('it.remove(Keys.CUSTOM_BULLET_PRESET)', store)
        self.assertIn('Save current as Bullet', ui)

    def test_full_board_image_bypasses_per_square_tints(self):
        board = Path('app/src/main/java/com/example/ui/ChessgroundBoardCanvas.kt').read_text()
        gallery = Path('app/src/main/java/com/example/ui/AcasToolsScreen.kt').read_text()
        self.assertIn('rememberFullBoardImage(theme.id, customBoardFile)', board)
        self.assertIn('if (fullBoardImage == null) drawRect(', board)
        self.assertGreaterEqual(gallery.count('if (fullBoardImage == null) drawRect('), 2)
        self.assertTrue(Path('app/src/main/res/drawable-nodpi/board_icy_sea.webp').is_file())


if __name__ == '__main__':
    unittest.main()
