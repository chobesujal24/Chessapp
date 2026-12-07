#!/usr/bin/env python3
"""Fail the emulator run if the selected device tests were not actually executed."""
from pathlib import Path
from xml.etree import ElementTree

root = Path("app/build/outputs/androidTest-results/connected")
cases = []
for path in root.rglob("*.xml"):
    cases.extend(ElementTree.parse(path).iter("testcase"))
for name in ("com.example.chess.StockfishDeviceTest", "com.example.maia.MaiaDeviceTest", "com.example.maia.MaiaTrainerDeviceTest", "com.example.maia.MaiaTrainingDeviceTest", "com.example.coach.LocalGgufCoachInstrumentedTest", "com.example.ui.StudioActionButtonTest", "com.example.chess.GameReviewDeviceTest", "com.example.ui.AppNavigationSmokeTest", "com.example.data.DatabaseMigrationDeviceTest"):
    selected = [case for case in cases if case.get("classname") == name]
    if len(selected) != 1:
        raise SystemExit(f"Expected one {name} case, found {len(selected)} under {root}")
    if any(case.find(tag) is not None for case in selected for tag in ("failure", "error", "skipped")):
        raise SystemExit(f"{name} did not pass")
    print(f"Verified {name} executed and passed on the Android emulator.")

for method in ("chessComWithoutViewportUsesMobileWidthAndClickableSquareBoard", "desktopGridDoesNotPushTheBoardOffScreen", "otherSitesKeepTheirOwnViewportAndBoardSizing"):
    selected = [case for case in cases if case.get("classname") == "com.example.live.LiveBoardViewportTest" and case.get("name") == method]
    if len(selected) != 1 or any(selected[0].find(tag) is not None for tag in ("failure", "error", "skipped")):
        raise SystemExit(f"LiveBoardViewportTest.{method} did not execute and pass under {root}")
    print(f"Verified LiveBoardViewportTest.{method} executed and passed on the Android emulator.")
