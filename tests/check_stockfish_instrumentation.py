#!/usr/bin/env python3
"""Fail the emulator run if the selected device test was not actually executed."""
from pathlib import Path
from xml.etree import ElementTree

root = Path("app/build/outputs/androidTest-results/connected")
cases = []
for path in root.rglob("*.xml"):
    for case in ElementTree.parse(path).iter("testcase"):
        if case.get("classname") == "com.example.chess.StockfishDeviceTest":
            cases.append(case)
if len(cases) != 1:
    raise SystemExit(f"Expected one StockfishDeviceTest case, found {len(cases)} under {root}")
if any(case.find(tag) is not None for case in cases for tag in ("failure", "error", "skipped")):
    raise SystemExit("StockfishDeviceTest did not pass")
print("Verified StockfishDeviceTest executed and passed on the Android emulator.")
