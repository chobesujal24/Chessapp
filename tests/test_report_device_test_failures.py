import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("report_device_test_failures.py").resolve()


class DeviceReportTests(unittest.TestCase):
    def test_reports_fusion_success_even_with_another_failure(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "app/build/outputs/androidTest-results/connected"
            root.mkdir(parents=True)
            (root / "result.xml").write_text('''<testsuite>
              <testcase classname="com.example.chess.FusionStockfishDeviceTest" name="wasmSearch"/>
              <testcase classname="com.example.live.LiveBoardViewportTest" name="layout"><failure message="bad">trace</failure></testcase>
            </testsuite>''')
            result = subprocess.run([sys.executable, str(SCRIPT)], cwd=directory,
                                    capture_output=True, text=True, check=True)
            self.assertIn("::notice::com.example.chess.FusionStockfishDeviceTest.wasmSearch passed", result.stdout)
            self.assertIn("::error::com.example.live.LiveBoardViewportTest.layout", result.stdout)
            self.assertIn("trace", result.stdout)


if __name__ == "__main__":
    unittest.main()
