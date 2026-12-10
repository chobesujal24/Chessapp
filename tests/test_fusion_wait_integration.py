import unittest
from pathlib import Path

class FusionWaitIntegrationTest(unittest.TestCase):
    def test_live_and_studio_use_analysis_wait_not_internal_stockfish_deadline(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        self.assertEqual(source.count('FusionBlender.maiaWaitForAnalysis(s.fusionAlpha.maiaWaitMs)'), 2)
        self.assertNotIn('FusionBlender.maiaWaitAfterSearch(s.fusionAlpha.maiaWaitMs', source)

if __name__ == '__main__':
    unittest.main()
