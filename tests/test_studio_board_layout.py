"""Guard the Play workspace against transient match controls moving the board."""
import unittest
from pathlib import Path


class StudioBoardLayoutTest(unittest.TestCase):
    def test_play_match_controls_follow_board(self):
        source = (Path(__file__).resolve().parents[1] / "app/src/main/java/com/example/ui/AnalysisStudioScreen.kt").read_text()
        workspace = source.split('BoardWorkspaceMode.ANALYZE, BoardWorkspaceMode.PLAY -> {', 1)[1]
        board = workspace.index('ChessgroundBoardCanvas(')
        controls = workspace.index('PlayMatchControlCard(')
        toolbar = workspace.index('// Clean 4-Action Material 3 Quick Toolbar')
        self.assertLess(board, toolbar)
        self.assertLess(toolbar, controls)
        self.assertIn('QueuedPremoveControl(', workspace[toolbar:controls])
        self.assertIn('if (activeWorkspace == BoardWorkspaceMode.PLAY)', workspace[toolbar:controls])
