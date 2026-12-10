#!/usr/bin/env python3
"""Expose instrumentation failures as GitHub annotations, including failed test stack traces."""
from pathlib import Path
from xml.etree import ElementTree

root = Path('app/build/outputs/androidTest-results/connected')
files = list(root.rglob('*.xml'))
if not files:
    print('::error::No Android instrumentation XML was produced.')
for path in files:
    for case in ElementTree.parse(path).iter('testcase'):
        if case.get('classname') in ('com.example.chess.FusionStockfishDeviceTest', 'com.example.ui.FusionAlphaEngineCardTest', 'com.example.maia.MaiaDeviceTest') and not any(case.find(kind) is not None for kind in ('failure', 'error', 'skipped')):
            print(f"::notice::{case.get('classname')}.{case.get('name')} passed on Android.")
        for kind in ('failure', 'error', 'skipped'):
            for failure in case.findall(kind):
                text = f"{case.get('classname')}.{case.get('name')}: {failure.get('message', '')}\n{failure.text or ''}"[:10000]
                escaped = text.replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')
                print(f'::error::{escaped}')
