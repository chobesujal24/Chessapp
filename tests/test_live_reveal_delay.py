import unittest
from pathlib import Path


class LiveRevealDelayTest(unittest.TestCase):
    def test_pending_is_initialized_for_each_position_before_effect(self):
        source = Path('app/src/main/java/com/example/ui/LiveArenaScreen.kt').read_text()
        self.assertIn('remember(live.detectedFen, live.demandSequence, settings.moveDisplayDelayMs, live.boardDetected, liveAnalysisPaused)', source)
        self.assertIn('mutableStateOf(!liveAnalysisPaused && live.boardDetected && live.detectedFen.isNotBlank() && settings.moveDisplayDelayMs > 0)', source)
        self.assertIn('delay(settings.moveDisplayDelayMs.toLong())', source)
        self.assertIn('!liveDelayPending', source)


if __name__ == '__main__':
    unittest.main()
