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

    def test_full_board_image_bypasses_per_square_tints(self):
        board = Path('app/src/main/java/com/example/ui/ChessgroundBoardCanvas.kt').read_text()
        gallery = Path('app/src/main/java/com/example/ui/AcasToolsScreen.kt').read_text()
        self.assertIn('rememberFullBoardImage(theme.id, customBoardFile)', board)
        self.assertIn('if (fullBoardImage == null) drawRect(', board)
        self.assertGreaterEqual(gallery.count('if (fullBoardImage == null) drawRect('), 2)
        self.assertTrue(Path('app/src/main/res/drawable-nodpi/board_icy_sea.webp').is_file())


if __name__ == '__main__':
    unittest.main()
