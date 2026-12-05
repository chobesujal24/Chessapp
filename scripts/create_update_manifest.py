#!/usr/bin/env python3
"""Create a backwards-compatible update manifest for universal and ABI APKs."""
import argparse
import hashlib
import json
from pathlib import Path
from urllib.parse import quote

SUPPORTED_ABIS = frozenset({"arm64-v8a", "armeabi-v7a", "x86_64", "x86"})


def create_manifest(metadata_path: Path, apk_path: Path, repository: str, tag: str, changelog: str):
    metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    elements = metadata.get("elements", [])
    if not elements:
        raise ValueError("No APKs in output metadata")
    universal = [element for element in elements if not element.get("filters")]
    if len(universal) != 1 or Path(universal[0]["outputFile"]).name != apk_path.name:
        raise ValueError("Expected exactly one matching universal APK")
    element = universal[0]
    version_code = element["versionCode"]
    if isinstance(version_code, bool) or not isinstance(version_code, int) or version_code <= 0:
        raise ValueError("Invalid version code in output metadata")
    version_name = element["versionName"]

    def describe(path):
        digest = hashlib.sha256()
        with path.open("rb") as apk:
            for block in iter(lambda: apk.read(1024 * 1024), b""):
                digest.update(block)
        return {
            "apkUrl": f"https://github.com/{repository}/releases/download/{quote(tag, safe='')}/{quote(path.name, safe='')}",
            "apkSha256": digest.hexdigest(),
            "apkSizeBytes": path.stat().st_size,
        }

    manifest = {
        "appVersionCode": version_code,
        "appVersionName": version_name,
        **describe(apk_path),
        "changelog": [line.strip() for line in changelog.splitlines() if line.strip()],
    }
    variants = {}
    for item in elements:
        if item is element:
            continue
        filters = item.get("filters", [])
        if len(filters) != 1 or filters[0].get("filterType") != "ABI":
            raise ValueError("Unexpected APK output filter")
        abi = filters[0].get("value")
        if abi not in SUPPORTED_ABIS or abi in variants:
            raise ValueError(f"Unsupported or duplicate APK ABI: {abi}")
        if item.get("versionCode") != version_code or item.get("versionName") != version_name:
            raise ValueError("APK versions do not match the universal APK")
        filename = item["outputFile"]
        if Path(filename).name != filename:
            raise ValueError("Unexpected APK output path")
        variants[abi] = describe(apk_path.parent / filename)
    if variants:
        if set(variants) != SUPPORTED_ABIS:
            raise ValueError("APK outputs do not include every supported ABI")
        manifest["apkVariants"] = variants
    return manifest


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
