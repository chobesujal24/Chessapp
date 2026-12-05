#!/usr/bin/env python3
"""Refuse to publish a release older than the most recently published update."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request


def main():
    repository = os.environ["GITHUB_REPOSITORY"]
    request = urllib.request.Request(
        f"https://api.github.com/repos/{repository}/releases/latest",
        headers={"Authorization": f"Bearer {os.environ['GH_TOKEN']}",
                 "Accept": "application/vnd.github+json",
                 "X-GitHub-Api-Version": "2022-11-28"},
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            release = json.load(response)
    except urllib.error.HTTPError as error:
        if error.code == 404:
            print("No latest release exists; this will be the first one.")
            return
        raise
    if not any(asset["name"] == "manifest.json" for asset in release["assets"]):
        raise ValueError("Latest release has no manifest.json; inspect it before publishing an update")
    with tempfile.TemporaryDirectory() as directory:
        subprocess.run(["gh", "release", "download", release["tag_name"], "--repo", repository,
                        "--pattern", "manifest.json", "--dir", directory], check=True)
        previous = json.loads((Path(directory) / "manifest.json").read_text(encoding="utf-8"))
    old = previous["appVersionCode"]
    new = int(sys.argv[1])
    if isinstance(old, bool) or not isinstance(old, int) or new <= old:
        raise ValueError(f"New version code {new} is not greater than latest release version {old!r}")
    print(f"Version {new} is newer than latest release version {old}.")


if __name__ == "__main__":
    main()
