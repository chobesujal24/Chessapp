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

    def test_split_apks_include_verified_variants_and_universal_fallback(self):
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            apk = directory / "app-universal-release.apk"
            apk.write_bytes(b"universal")
            elements = [{"outputFile": apk.name, "filters": [], "versionCode": 42, "versionName": "1.0.42"}]
            for abi in ("arm64-v8a", "armeabi-v7a", "x86_64", "x86"):
                path = directory / f"app-{abi}-release.apk"
                path.write_bytes(abi.encode())
                elements.append({"outputFile": path.name, "filters": [{"filterType": "ABI", "value": abi}],
                                 "versionCode": 42, "versionName": "1.0.42"})
            metadata = directory / "output-metadata.json"
            metadata.write_text(json.dumps({"elements": elements}))
            manifest = create_manifest(metadata, apk, "owner/repo", "build-42", "Notes")
            self.assertEqual(manifest["apkSha256"], hashlib.sha256(b"universal").hexdigest())
            self.assertEqual(manifest["apkVariants"]["arm64-v8a"]["apkSha256"], hashlib.sha256(b"arm64-v8a").hexdigest())
            self.assertEqual(manifest["apkVariants"]["arm64-v8a"]["apkSizeBytes"], len(b"arm64-v8a"))
            elements[-1]["versionCode"] = 41
            metadata.write_text(json.dumps({"elements": elements}))
            with self.assertRaises(ValueError):
                create_manifest(metadata, apk, "owner/repo", "build-42", "Notes")

    @staticmethod
    def _write_split_release(directory: Path):
        """Universal + four ABI split APKs with matching versions; returns (metadata, apk)."""
        apk = directory / "app-universal-release.apk"
        apk.write_bytes(b"universal")
        elements = [{"outputFile": apk.name, "filters": [], "versionCode": 42, "versionName": "1.0.42"}]
        for abi in ("arm64-v8a", "armeabi-v7a", "x86_64", "x86"):
            path = directory / f"app-{abi}-release.apk"
            path.write_bytes(abi.encode())
            elements.append({"outputFile": path.name, "filters": [{"filterType": "ABI", "value": abi}],
                             "versionCode": 42, "versionName": "1.0.42"})
        metadata = directory / "output-metadata.json"
        metadata.write_text(json.dumps({"elements": elements}))
        return metadata, apk

    def test_base_url_builds_proxy_urls_for_universal_and_variants(self):
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            metadata, apk = self._write_split_release(directory)
            base = "https://frosty-poetry-71aa.chobesujal24.workers.dev/releases/download/build-42"
            manifest = create_manifest(metadata, apk, "owner/repo", "build-42", "Notes", base_url=base)
            self.assertEqual(manifest["apkUrl"], f"{base}/app-universal-release.apk")
            for abi in ("arm64-v8a", "armeabi-v7a", "x86_64", "x86"):
                self.assertEqual(manifest["apkVariants"][abi]["apkUrl"],
                                 f"{base}/app-{abi}-release.apk")

    def test_base_url_trailing_slash_is_stripped(self):
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            metadata, apk = self._write_split_release(directory)
            base = "https://cdn.example.com/releases/build-42"
            for suffix in ("/", "///", "  / "):
                manifest = create_manifest(metadata, apk, "owner/repo", "build-42", "Notes",
                                           base_url=base + suffix)
                self.assertEqual(manifest["apkUrl"], f"{base}/app-universal-release.apk")
                self.assertEqual(manifest["apkVariants"]["x86_64"]["apkUrl"],
                                 f"{base}/app-x86_64-release.apk")

    def test_base_url_rejects_non_https(self):
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            metadata, apk = directory / "m.json", directory / "app-release.apk"
            apk.write_bytes(b"apk")
            metadata.write_text(json.dumps({"elements": [
                {"outputFile": apk.name, "versionCode": 42, "versionName": "1.0.42"}]}))
            for bad in ("http://cdn.example.com/build-42",
                        "ftp://cdn.example.com/build-42",
                        "cdn.example.com/build-42"):
                with self.assertRaises(ValueError):
                    create_manifest(metadata, apk, "owner/repo", "build-42", "Notes", base_url=bad)

    def test_empty_base_url_falls_back_to_github_urls(self):
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            metadata, apk = self._write_split_release(directory)
            for empty in (None, "", "   ", "/"):
                manifest = create_manifest(metadata, apk, "owner/repo", "build-42", "Notes",
                                           base_url=empty)
                self.assertEqual(manifest["apkUrl"],
                                 "https://github.com/owner/repo/releases/download/build-42/app-universal-release.apk")
                self.assertEqual(manifest["apkVariants"]["arm64-v8a"]["apkUrl"],
                                 "https://github.com/owner/repo/releases/download/build-42/app-arm64-v8a-release.apk")

    def test_cli_base_url_flag_is_wired_through_main(self):
        import sys
        from unittest import mock
        from scripts.create_update_manifest import main
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            metadata, apk = self._write_split_release(directory)
            changelog = directory / "notes.txt"
            changelog.write_text("Notes\n")
            output = directory / "manifest.json"
            argv = ["create_update_manifest.py",
                    "--metadata", str(metadata), "--apk", str(apk),
                    "--repository", "owner/repo", "--tag", "build-42",
                    "--changelog", str(changelog), "--output", str(output),
                    "--base-url", "https://proxy.example.com/build-42/"]
            with mock.patch.object(sys, "argv", argv):
                main()
            manifest = json.loads(output.read_text(encoding="utf-8"))
            self.assertEqual(manifest["apkUrl"], "https://proxy.example.com/build-42/app-universal-release.apk")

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
