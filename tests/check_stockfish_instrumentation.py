#!/usr/bin/env python3
"""Fail the emulator run if the selected device tests were not actually executed."""
from pathlib import Path
from xml.etree import ElementTree

REQUIRED_CLASSES = (
    "com.example.chess.StockfishDeviceTest",
    "com.example.chess.FusionStockfishDeviceTest",
    "com.example.maia.MaiaDeviceTest",
    "com.example.maia.MaiaTrainerDeviceTest",
    "com.example.maia.MaiaTrainerHostDeviceTest",
    "com.example.maia.MaiaTrainingDeviceTest",
    "com.example.coach.LocalGgufCoachInstrumentedTest",
    "com.example.ui.StudioActionButtonTest",
    "com.example.ui.DoppelMaiaEmbeddingTest",
    "com.example.ui.FusionAlphaEngineCardTest",
    "com.example.chess.GameReviewDeviceTest",
    "com.example.ui.AppNavigationSmokeTest",
)
REQUIRED_METHODS = {
    "com.example.chess.StockfishDeviceTest": (
        "bothFlavoursReturnNativeMultipvAndCanBeSwitched",
        "cancelledSearchesNeverLeakIntoNextPosition",
    ),
    "com.example.chess.FusionStockfishDeviceTest": ("wasmSearchAndCancellationProduceOnlyCurrentLegalMoves",),
    "com.example.ui.BoardThemeGalleryTest": ("namesAndSelectionRemainAccessibleOnNarrowGallery", "frostTileHasVariationAndSeamlessEdges"),
    "com.example.ui.QueuedPremoveControlTest": ("premoveCanBeCancelledFromTheBoardToolbar",),
    "com.example.live.LiveBoardReconnectTest": ("samePositionIsReportedAgainAfterBoardDisappears",),
    "com.example.live.LiveBoardViewportTest": (
        "chessComWithoutViewportUsesMobileWidthAndClickableSquareBoard",
        "otherSitesKeepTheirOwnViewportAndBoardSizing",
    ),
}


def check_results(root: Path) -> None:
    cases = []
    for path in root.rglob("*.xml"):
        cases.extend(ElementTree.parse(path).iter("testcase"))
    for name in REQUIRED_CLASSES:
        selected = [case for case in cases if case.get("classname") == name]
        if not selected:
            raise SystemExit(f"Expected {name} cases under {root}, found none")
        if any(case.find(tag) is not None for case in selected for tag in ("failure", "error", "skipped")):
            raise SystemExit(f"{name} did not pass")
        print(f"Verified {name}: {len(selected)} case(s) passed on the Android emulator.")

    for name, methods in REQUIRED_METHODS.items():
        for method in methods:
            selected = [case for case in cases if case.get("classname") == name and case.get("name") == method]
            if len(selected) != 1 or any(selected[0].find(tag) is not None for tag in ("failure", "error", "skipped")):
                raise SystemExit(f"{name}.{method} did not execute and pass exactly once under {root}")
            print(f"Verified {name}.{method} executed and passed on the Android emulator.")


if __name__ == "__main__":
    check_results(Path("app/build/outputs/androidTest-results/connected"))
