import unittest
from pathlib import Path


class LiveAndBoardPipelineTest(unittest.TestCase):
    def test_live_path_never_starts_independent_bar_search(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        self.assertNotIn('fun evaluateLiveBar(', source)
        live = source.split('fun evaluateLiveFen(', 1)[1].split('// STUDIO', 1)[0]
        self.assertIn('shareLiveBarWithMainSearch(fen)', live)
        self.assertIn('if (!useMaiaBar && eval.depth > 0) eval', live)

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
        self.assertIn('emittedFinalFromWs || wsProfile.searchMoves.isNotEmpty()', coordinator)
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
