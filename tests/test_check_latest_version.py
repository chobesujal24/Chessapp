import io
import json
import os
from pathlib import Path
import sys
import unittest
from unittest.mock import patch
import urllib.error

from scripts import check_latest_version


class LatestVersionTests(unittest.TestCase):
    def run_check(self, release, previous, new):
        def download(command, check):
            self.assertTrue(check)
            dest = Path(command[command.index('--dir') + 1])
            (dest / 'manifest.json').write_text(json.dumps(previous))

        with patch.dict(os.environ, {'GITHUB_REPOSITORY': 'owner/repo', 'GH_TOKEN': 'test'}), \
             patch.object(sys, 'argv', ['check_latest_version.py', str(new)]), \
             patch('urllib.request.urlopen', return_value=io.BytesIO(json.dumps(release).encode())), \
             patch('subprocess.run', side_effect=download):
            check_latest_version.main()

    def test_rejects_same_or_older_version(self):
        release = {'tag_name': 'build-5', 'assets': [{'name': 'manifest.json'}]}
        for version in (4, 5):
            with self.subTest(version=version), self.assertRaises(ValueError):
                self.run_check(release, {'appVersionCode': 5}, version)
        self.run_check(release, {'appVersionCode': 5}, 6)

    def test_rejects_missing_manifest(self):
        with self.assertRaises(ValueError):
            self.run_check({'tag_name': 'v1', 'assets': []}, {}, 6)

    def test_first_release_404_is_allowed_but_other_http_errors_fail(self):
        for code in (404, 403):
            error = urllib.error.HTTPError('https://api.github.com', code, 'error', {}, None)
            with patch.dict(os.environ, {'GITHUB_REPOSITORY': 'owner/repo', 'GH_TOKEN': 'test'}), \
                 patch('urllib.request.urlopen', side_effect=error):
                if code == 404:
                    check_latest_version.main()
                else:
                    with self.assertRaises(urllib.error.HTTPError):
                        check_latest_version.main()


if __name__ == '__main__':
    unittest.main()
