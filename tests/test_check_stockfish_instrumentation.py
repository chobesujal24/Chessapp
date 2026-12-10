import contextlib
import io
from pathlib import Path
import tempfile
import unittest
from xml.etree import ElementTree as ET

from check_stockfish_instrumentation import REQUIRED_CLASSES, REQUIRED_METHODS, check_results


class InstrumentationReportTests(unittest.TestCase):
    def make_report(self, root, omit=None, fail=None):
        suite = ET.Element("testsuite")
        for name in set(REQUIRED_CLASSES) | set(REQUIRED_METHODS):
            methods = REQUIRED_METHODS.get(name, ("oneTest",))
            for method in methods:
                if (name, method) == omit:
                    continue
                case = ET.SubElement(suite, "testcase", classname=name, name=method)
                if (name, method) == fail:
                    ET.SubElement(case, "failure")
        ET.ElementTree(suite).write(root / "results.xml")

    def test_multiple_stockfish_cases_are_accepted(self):
        with tempfile.TemporaryDirectory() as path:
            root = Path(path)
            self.make_report(root)
            with contextlib.redirect_stdout(io.StringIO()):
                check_results(root)

    def test_missing_or_failed_required_method_rejected(self):
        for keyword in ("omit", "fail"):
            with self.subTest(keyword=keyword), tempfile.TemporaryDirectory() as path:
                root = Path(path)
                self.make_report(root, **{keyword: ("com.example.chess.StockfishDeviceTest", "cancelledSearchesNeverLeakIntoNextPosition")})
                with contextlib.redirect_stdout(io.StringIO()), self.assertRaises(SystemExit):
                    check_results(root)

    def test_missing_premove_control_test_rejected(self):
        with tempfile.TemporaryDirectory() as path:
            root = Path(path)
            self.make_report(root, omit=("com.example.ui.QueuedPremoveControlTest", "premoveCanBeCancelledFromTheBoardToolbar"))
            with contextlib.redirect_stdout(io.StringIO()), self.assertRaises(SystemExit):
                check_results(root)

    def test_missing_fusion_class_rejected(self):
        with tempfile.TemporaryDirectory() as path:
            root = Path(path)
            self.make_report(root, omit=("com.example.chess.FusionStockfishDeviceTest", "wasmSearchAndCancellationProduceOnlyCurrentLegalMoves"))
            with contextlib.redirect_stdout(io.StringIO()), self.assertRaises(SystemExit):
                check_results(root)


if __name__ == "__main__":
    unittest.main()
