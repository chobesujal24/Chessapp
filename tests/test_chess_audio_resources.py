import struct
import unittest
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RAW = ROOT / 'app/src/main/res/raw'

class ChessAudioTests(unittest.TestCase):
    def test_recorded_cues_cover_packs_and_are_bounded_pcm(self):
        for pack in ('wood_classic', 'tournament_crisp', 'soft_studio'):
            for event in ('move', 'capture', 'castle', 'check', 'promotion', 'game_end', 'brilliant', 'illegal'):
                with self.subTest(pack=pack, event=event):
                    with wave.open(str(RAW / f'{pack}_{event}.wav'), 'rb') as audio:
                        self.assertEqual((audio.getnchannels(), audio.getsampwidth(), audio.getframerate()), (1, 2, 44100))
                        self.assertLessEqual(audio.getnframes(), 26460)
                        frames = audio.readframes(audio.getnframes())
                        samples = struct.unpack(f'<{len(frames)//2}h', frames)
                        self.assertGreater(max(map(abs, samples)), 8000)
                        self.assertLess(max(map(abs, samples)), 32767)

    def test_packs_and_move_capture_are_distinct(self):
        self.assertNotEqual((RAW / 'wood_classic_move.wav').read_bytes(), (RAW / 'soft_studio_move.wav').read_bytes())
        self.assertNotEqual((RAW / 'wood_classic_move.wav').read_bytes(), (RAW / 'wood_classic_capture.wav').read_bytes())
