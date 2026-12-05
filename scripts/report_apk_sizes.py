#!/usr/bin/env python3
"""Report APK sizes and compare split native libraries and NNUE files to universal."""
import json
from pathlib import Path
import sys
import zipfile


def report(metadata_path):
    metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    packages = []
    for element in metadata["elements"]:
        apk = metadata_path.parent / element["outputFile"]
        filters = element.get("filters", [])
        abi = next((f["value"] for f in filters if f.get("filterType") == "ABI"), None)
        categories = {}
        native = {}
        networks = {}
        with zipfile.ZipFile(apk) as archive:
            for entry in archive.infolist():
                name = entry.filename
                if entry.is_dir():
                    continue
                fingerprint = (entry.file_size, entry.CRC)
                if name.startswith("lib/"):
                    parts = name.split("/")
                    if abi and len(parts) >= 3 and parts[1] != abi:
                        raise ValueError(f"{apk.name} contains a {parts[1]} native library")
                    native[name] = fingerprint
                    category = "native libraries"
                elif name.endswith(".nnue"):
                    networks[name] = fingerprint
                    category = "Stockfish NNUE networks"
                elif name.endswith(".dex"):
                    category = "DEX bytecode"
                else:
                    category = "other resources and metadata"
                categories[category] = categories.get(category, 0) + entry.compress_size
        packages.append((apk, abi, native, networks))
        print(f"{apk.name}: {apk.stat().st_size / 1048576:.2f} MiB")
        for category, size in sorted(categories.items()):
            print(f"  {category}: {size / 1048576:.2f} MiB (compressed)")

    universal = [package for package in packages if package[1] is None]
    if len(universal) != 1:
        raise ValueError("Expected one universal APK for parity comparison")
    _, _, all_native, all_networks = universal[0]
    if not all_networks:
        raise ValueError("Universal APK contains no Stockfish NNUE files")
    for apk, abi, native, networks in packages:
        if abi is None:
            continue
        expected = {name: digest for name, digest in all_native.items() if name.startswith(f"lib/{abi}/")}
        if not expected or native != expected:
            raise ValueError(f"{apk.name} native libraries do not match the universal APK for {abi}")
        if networks != all_networks:
            raise ValueError(f"{apk.name} Stockfish NNUE files do not match the universal APK")
        print(f"  Verified {abi} native libraries and NNUE files against universal APK")


if __name__ == "__main__":
    report(Path(sys.argv[1]))
