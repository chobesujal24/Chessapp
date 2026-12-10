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
        queued = workspace.index('QueuedPremoveControl(')
        self.assertLess(board, toolbar)
        self.assertLess(toolbar, controls)
        # The transient queued-premove row must sit BELOW the match controls so
        # arming/disarming a premove can never shift the Play controls card.
        self.assertLess(controls, queued)
        self.assertIn('if (activeWorkspace == BoardWorkspaceMode.PLAY)', workspace[toolbar:controls])
