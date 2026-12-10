import unittest
from pathlib import Path


class LivePauseIntegrationTest(unittest.TestCase):
    def test_pause_cancels_jobs_tracks_board_and_resumes_current_position(self):
        source = Path('app/src/main/java/com/example/viewmodel/AcasMainViewModel.kt').read_text()
        pause = source.split('fun setLiveAnalysisPaused(paused: Boolean)', 1)[1].split('fun onWebViewBoardStatus', 1)[0]
        for job in ('liveEvalJob', 'liveBarJob', 'neuralLiveJob', 'coachStreamJob'):
            self.assertIn(f'{job}?.cancel()', pause)
        self.assertIn('voiceEngine.stop()', pause)
        self.assertIn('_latestPayload.value = null', pause)
        self.assertIn('evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)', pause)
        evaluate = source.split('fun evaluateLiveFen(', 1)[1]
        self.assertLess(evaluate.index('if (_liveAnalysisPaused.value)'), evaluate.index('liveEvalJob = viewModelScope.launch'))
        self.assertIn('detectedFen = fen', evaluate[:evaluate.index('val prevState')])

    def test_pause_hides_bridge_output_and_has_resume_control(self):
        source = Path('app/src/main/java/com/example/ui/LiveArenaScreen.kt').read_text()
        self.assertIn('live_analysis_pause_toggle', source)
        self.assertIn('concealed = assistanceConcealed || liveAnalysisPaused', source)
        self.assertIn('Resume live analysis', source)


if __name__ == '__main__':
    unittest.main()
