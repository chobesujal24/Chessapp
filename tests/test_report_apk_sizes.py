import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

from scripts.report_apk_sizes import report


class ApkSizeReportTests(unittest.TestCase):
    def test_reports_sizes_and_checks_split_parity(self):
        with tempfile.TemporaryDirectory() as directory:
            directory = Path(directory)
            universal = directory / "app-universal-release.apk"
            split = directory / "app-arm64-v8a-release.apk"
            metadata = directory / "output-metadata.json"
            metadata.write_text(json.dumps({"elements": [
                {"outputFile": universal.name, "filters": []},
                {"outputFile": split.name, "filters": [{"filterType": "ABI", "value": "arm64-v8a"}]},
            ]}))

            def make_apk(path, native=b"runtime", network=b"network", extra=None):
                with zipfile.ZipFile(path, "w") as archive:
                    if native is not None:
                        archive.writestr("lib/arm64-v8a/libacas_llm.so", native)
                    if network is not None:
                        archive.writestr("stockfish/network.nnue", network)
                    if extra:
                        archive.writestr(extra, b"wrong architecture")

            make_apk(universal)
            make_apk(split)
            output = io.StringIO()
            with contextlib.redirect_stdout(output):
                report(metadata)
            self.assertIn("native libraries", output.getvalue())
            self.assertIn("Stockfish NNUE networks", output.getvalue())
            self.assertIn("Verified arm64-v8a", output.getvalue())
            for options in ({"extra": "lib/x86/libother.so"}, {"native": None},
                            {"native": b"different"}, {"network": None}, {"network": b"different"}):
                make_apk(split, **options)
                with contextlib.redirect_stdout(io.StringIO()), self.assertRaises(ValueError):
                    report(metadata)
