#!/usr/bin/env python3
"""Build 44.1 kHz PCM chess cues from Kenney CC0 recordings. See third_party/kenney-audio/README.md.

Requires numpy, scipy and soundfile. Run from any directory; --verify checks
that the checked-in resources are byte-for-byte reproducible.
"""
from pathlib import Path
import argparse
import io
import wave
import numpy as np
import soundfile as sf
from scipy.signal import resample_poly, butter, sosfilt
from math import gcd

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'third_party/kenney-audio'
OUT = ROOT / 'app/src/main/res/raw'
SR = 44100
# Offsets are seconds. Each event has a distinct acoustic role.
CUES = {
    'move': [('impact/impactWood_light_004.ogg', 0, 1)],
    'capture': [('impact/impactWood_light_001.ogg', 0, 1), ('impact/impactWood_heavy_000.ogg', .065, .65)],
    'castle': [('impact/impactWood_light_000.ogg', 0, 1), ('impact/impactWood_light_003.ogg', .14, .8)],
    'check': [('impact/impactWood_light_002.ogg', 0, 1), ('interface/glass_001.ogg', .04, .35)],
    'promotion': [('impact/impactWood_light_004.ogg', 0, 1), ('interface/confirmation_001.ogg', .06, .5)],
    'game_end': [('impact/impactWood_medium_003.ogg', 0, 1), ('impact/impactBell_heavy_002.ogg', .04, .35)],
    'brilliant': [('impact/impactWood_light_003.ogg', 0, 1), ('interface/confirmation_001.ogg', .08, .55)],
    'illegal': [('impact/impactWood_heavy_000.ogg', 0, 1)],
}
PACKS = {'wood_classic': 9000, 'tournament_crisp': 16000, 'soft_studio': 3200}

def read(path):
    x, rate = sf.read(SOURCE / path, dtype='float64', always_2d=True)
    x = x.mean(axis=1)
    divisor = gcd(SR, rate)
    return resample_poly(x, SR // divisor, rate // divisor) if rate != SR else x

def render(parts, cutoff):
    result = np.zeros(int(.6 * SR))
    for filename, offset, gain in parts:
        sample = read(filename)
        start = int(offset * SR)
        n = min(len(sample), len(result) - start)
        result[start:start+n] += sample[:n] * gain
    result = sosfilt(butter(2, cutoff, fs=SR, output='sos'), result)
    # Fade the bounded tail and normalize to prevent clipping in mixed cues.
    result[-int(.025*SR):] *= np.linspace(1, 0, int(.025*SR))
    peak = np.max(np.abs(result))
    if peak < 1e-8:
        raise ValueError('silent cue')
    pcm = np.rint(result / peak * 0.82 * 32767).astype('<i2')
    buf = io.BytesIO()
    with wave.open(buf, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
    return buf.getvalue()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--verify', action='store_true')
    args = parser.parse_args()
    for pack, cutoff in PACKS.items():
        for event, parts in CUES.items():
            path = OUT / f'{pack}_{event}.wav'
            data = render(parts, cutoff)
            if args.verify:
                if not path.exists() or path.read_bytes() != data:
                    raise SystemExit(f'{path}: differs from generated audio')
            else:
                path.write_bytes(data)
    print('24 chess cues verified' if args.verify else '24 chess cues generated')

if __name__ == '__main__':
    main()
