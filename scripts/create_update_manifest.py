#!/usr/bin/env python3
"""Create the updater's manifest from Android Gradle Plugin output metadata."""
import argparse
import hashlib
import json
from pathlib import Path
from urllib.parse import quote


def create_manifest(metadata_path: Path, apk_path: Path, repository: str, tag: str, changelog: str):
    metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    elements = metadata.get("elements", [])
    if len(elements) != 1:
        raise ValueError("Expected exactly one universal APK in output metadata")
    element = elements[0]
    if Path(element["outputFile"]).name != apk_path.name:
        raise ValueError("APK does not match the output metadata")
    version_code = element["versionCode"]
    if isinstance(version_code, bool) or not isinstance(version_code, int) or version_code <= 0:
        raise ValueError("Invalid version code in output metadata")
    digest = hashlib.sha256()
    with apk_path.open("rb") as apk:
        for block in iter(lambda: apk.read(1024 * 1024), b""):
            digest.update(block)
    return {
        "appVersionCode": version_code,
        "appVersionName": element["versionName"],
        "apkUrl": f"https://github.com/{repository}/releases/download/{quote(tag, safe='')}/{quote(apk_path.name, safe='')}",
        "apkSha256": digest.hexdigest(),
        "apkSizeBytes": apk_path.stat().st_size,
        "changelog": [line.strip() for line in changelog.splitlines() if line.strip()],
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--metadata", required=True, type=Path)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--repository", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--changelog", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    manifest = create_manifest(args.metadata, args.apk, args.repository, args.tag,
                               args.changelog.read_text(encoding="utf-8"))
    args.output.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
