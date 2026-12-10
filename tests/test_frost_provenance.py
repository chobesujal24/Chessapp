import hashlib
import unittest
from pathlib import Path


class FrostProvenanceTest(unittest.TestCase):
    def test_source_asset_is_pinned_and_generator_uses_it(self):
        source = Path('assets/board_snow004_cc0.jpg')
        self.assertEqual(hashlib.sha256(source.read_bytes()).hexdigest(),
                         'b60fcabb3f85a85235ed6b9dbea96f4ec4af6ede8ff5db8c3dff9c2a58102217')
        self.assertIn('board_frost_generated.png', Path('scripts/generate_board_textures.py').read_text())
        self.assertTrue(Path('assets/board_frost_generated.png').is_file())
        self.assertIn('Snow004', Path('THIRD_PARTY_NOTICES.md').read_text())


if __name__ == '__main__':
    unittest.main()
