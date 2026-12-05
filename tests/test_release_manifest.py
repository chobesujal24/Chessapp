import hashlib
import json
from pathlib import Path
import tempfile
import unittest

from scripts.create_update_manifest import create_manifest


class ManifestTests(unittest.TestCase):
    def test_manifest_uses_built_apk_metadata_and_bytes(self):
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            apk = directory / "app-release.apk"
            apk.write_bytes(b"signed apk bytes")
            metadata = directory / "output-metadata.json"
            metadata.write_text(json.dumps({"elements": [{"outputFile": apk.name,
                "versionCode": 42, "versionName": "1.0.42"}]}))
            manifest = create_manifest(metadata, apk, "owner/repo", "build-42", "Update chess\nFix bugs\n")
            self.assertEqual(manifest["appVersionCode"], 42)
            self.assertEqual(manifest["appVersionName"], "1.0.42")
            self.assertEqual(manifest["apkUrl"], "https://github.com/owner/repo/releases/download/build-42/app-release.apk")
            self.assertEqual(manifest["apkSha256"], hashlib.sha256(apk.read_bytes()).hexdigest())
            self.assertEqual(manifest["apkSizeBytes"], len(apk.read_bytes()))
            self.assertEqual(manifest["changelog"], ["Update chess", "Fix bugs"])

    def test_rejects_multiple_or_mismatched_apks(self):
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            apk = directory / "app-release.apk"
            apk.write_bytes(b"apk")
            metadata = directory / "output-metadata.json"
            metadata.write_text(json.dumps({"elements": []}))
            with self.assertRaises(ValueError):
                create_manifest(metadata, apk, "owner/repo", "build-1", "Notes")
            metadata.write_text(json.dumps({"elements": [{"outputFile": "different.apk"}]}))
            with self.assertRaises(ValueError):
                create_manifest(metadata, apk, "owner/repo", "build-1", "Notes")


if __name__ == "__main__":
    unittest.main()
