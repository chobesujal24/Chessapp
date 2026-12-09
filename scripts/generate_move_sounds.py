#!/usr/bin/env python3
"""Pre-render Chess.com-style move sounds for A.C.A.S.

Produces one WAV per (sound pack x chess sound event) into
app/src/main/res/raw/ so the app plays crisp, tight wooden/ceramic clicks
instead of relying on the runtime physical-model synthesis (which stays as
the fallback when a resource is missing).

Style target (user decision): Chess.com-style — short bright attack, tight
decay, minimal tail. NOT the long, hollow Lichess-style board thunks.

Output contract (consumed by ChessSoundEngine + ChessSoundWavResourcesTest):
    res/raw/<pack_id>_<event>.wav   44 100 Hz, mono, 16-bit PCM, peak ~0.86

Usage:
    python3 scripts/generate_move_sounds.py            # write WAVs
    python3 scripts/generate_move_sounds.py --verify   # parse + report only
"""

from __future__ import annotations

import argparse
import math
import sys
import wave
from pathlib import Path

import numpy as np

SR = 44100
ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = ROOT / "app" / "src" / "main" / "res" / "raw"

# Event names must match com.example.chess.ChessSoundEvent.
EVENTS = [
    "move",
    "capture",
    "castle",
    "check",
    "promotion",
    "game_end",
    "brilliant",
    "illegal",
]

# Acoustic character per pack. `click` = (center Hz, FWHM Hz, decay ms) for the
# bright attack transient; `body` = (Hz, gain, decay ms) for the board body;
# `tilt_db_at_6k` shapes brightness (+ = brighter, - = darker).
PACKS = {
    "wood_classic": dict(
        click=(2150.0, 1500.0, 46.0),
        click_gain=1.00,
        body=(305.0, 0.50, 68.0),
        tilt_db_at_6k=-4.0,
        level=0.86,
    ),
    "tournament_crisp": dict(
        click=(3300.0, 2600.0, 30.0),
        click_gain=1.05,
        body=(430.0, 0.32, 44.0),
        tilt_db_at_6k=3.0,
        level=0.86,
    ),
    "soft_studio": dict(
        click=(1450.0, 900.0, 58.0),
        click_gain=0.72,
        body=(240.0, 0.58, 92.0),
        tilt_db_at_6k=-9.0,
        level=0.78,
    ),
}


def band_noise(n: int, f0: float, fwhm: float, rng: np.random.Generator) -> np.ndarray:
    """White noise shaped to a Gaussian band around f0 (FFT mask, no scipy)."""
    x = rng.standard_normal(n)
    spec = np.fft.rfft(x)
    freqs = np.fft.rfftfreq(n, 1.0 / SR)
    sigma = max(fwhm / 2.355, 40.0)
    mask = np.exp(-0.5 * ((freqs - f0) / sigma) ** 2)
    return np.fft.irfft(spec * mask, n)


def damped_sine(n: int, freq: float, decay_ms: float, phase: float = 0.0) -> np.ndarray:
    t = np.arange(n) / SR
    return np.sin(2 * math.pi * freq * t + phase) * np.exp(-t / (decay_ms / 1000.0))


def apply_tilt(x: np.ndarray, tilt_db_at_6k: float) -> np.ndarray:
    """Shelf-ish brightness tilt: scale frequencies above ~3 kHz linearly to dB@6k."""
    spec = np.fft.rfft(x)
    freqs = np.fft.rfftfreq(x.size, 1.0 / SR)
    db = np.zeros_like(freqs)
    shelf = freqs > 3000.0
    db[shelf] = tilt_db_at_6k * np.clip((freqs[shelf] - 3000.0) / 3000.0, 0.0, 1.0)
    return np.fft.irfft(spec * (10.0 ** (db / 20.0)), x.size)


def env_ms(n: int, attack_ms: float, total_ms: float | None = None) -> np.ndarray:
    t = np.arange(n) / SR
    attack = max(attack_ms / 1000.0, 1e-4)
    e = np.clip(t / attack, 0.0, 1.0)
    if total_ms is not None:
        e = e * np.clip((total_ms / 1000.0 - t) / (3.0 / 1000.0), 0.0, 1.0)
    return e


def click_transient(pack: dict, rng: np.random.Generator) -> np.ndarray:
    f0, fwhm, decay = pack["click"]
    n = int(SR * 0.09)
    noise = band_noise(n, f0, fwhm, rng)
    t = np.arange(n) / SR
    body = np.exp(-t / (decay / 1000.0))
    # Sub-millisecond attack keeps the hit tight and ceramic-like.
    attack = np.clip(t / 0.0012, 0.0, 1.0)
    return noise * body * attack * pack["click_gain"]


def body_thump(pack: dict, freq: float | None = None, gain: float | None = None,
               decay: float | None = None) -> np.ndarray:
    f = freq if freq is not None else pack["body"][0]
    g = gain if gain is not None else pack["body"][1]
    d = decay if decay is not None else pack["body"][2]
    n = int(SR * max(d * 3.2, 60.0) / 1000.0)
    return damped_sine(n, f, d) * g


def place(dest: np.ndarray, src: np.ndarray, at_ms: float, gain: float = 1.0) -> None:
    start = int(SR * at_ms / 1000.0)
    if start >= dest.size:
        return
    end = min(dest.size, start + src.size)
    dest[start:end] += src[: end - start] * gain


def render_event(pack_name: str, event: str, seed: int) -> np.ndarray:
    pack = PACKS[pack_name]
    rng = np.random.default_rng(seed)
    dur_ms = {
        "move": 130,
        "capture": 190,
        "castle": 300,
        "check": 200,
        "promotion": 420,
        "game_end": 430,
        "brilliant": 430,
        "illegal": 170,
    }[event]
    mix = np.zeros(int(SR * dur_ms / 1000.0))

    click = click_transient(pack, rng)
    thump = body_thump(pack)

    if event == "move":
        place(mix, click, 0.0, 1.0)
        place(mix, thump, 0.0, 1.0)

    elif event == "capture":
        # Heavier body plus a second, duller piece-impact at +16 ms.
        place(mix, click, 0.0, 1.05)
        place(mix, body_thump(pack, freq=pack["body"][0] * 0.86,
                              gain=pack["body"][1] * 1.35, decay=pack["body"][2] * 1.25), 0.0, 1.0)
        place(mix, click_transient(pack, rng) * 0.55, 16.0, 0.7)
        place(mix, body_thump(pack, freq=pack["body"][0] * 1.2,
                              gain=pack["body"][1] * 0.7), 16.0, 1.0)

    elif event == "castle":
        # Rook placement: initial click, then a slightly duller second landing.
        place(mix, click, 0.0, 1.0)
        place(mix, thump, 0.0, 1.0)
        place(mix, click_transient(pack, rng) * 0.8, 112.0, 0.85)
        place(mix, body_thump(pack, freq=pack["body"][0] * 0.9,
                              gain=pack["body"][1] * 1.1), 112.0, 1.0)

    elif event == "check":
        # Bright tight ping over the standard click.
        place(mix, click, 0.0, 1.1)
        place(mix, thump, 0.0, 0.85)
        ping = damped_sine(int(SR * 0.12), 2650.0, 52.0) * 0.34
        place(mix, ping, 1.0, 1.0)
        place(mix, band_noise(int(SR * 0.03), 5200.0, 2400.0, rng)
              * np.exp(-np.arange(int(SR * 0.03)) / (SR * 0.008)), 0.0, 0.35)

    elif event == "promotion":
        # Ascending three-note chime with a soft click underneath.
        place(mix, click, 0.0, 0.45)
        place(mix, thump, 0.0, 0.7)
        for i, (f, at) in enumerate(((660.0, 4.0), (880.0, 74.0), (1174.6, 144.0))):
            note = damped_sine(int(SR * 0.26), f, 150.0) * (0.30 + 0.05 * i)
            place(mix, note, at, 1.0)

    elif event == "game_end":
        # Gentle descending pair signalling the game is over.
        place(mix, click, 0.0, 0.5)
        place(mix, thump, 0.0, 0.8)
        place(mix, damped_sine(int(SR * 0.30), 523.25, 170.0) * 0.30, 2.0, 1.0)
        place(mix, damped_sine(int(SR * 0.34), 392.00, 190.0) * 0.30, 118.0, 1.0)

    elif event == "brilliant":
        # Quick ascending sparkle triple.
        place(mix, click, 0.0, 0.6)
        for i, (f, at) in enumerate(((880.0, 2.0), (1174.6, 62.0), (1567.98, 122.0))):
            note = damped_sine(int(SR * 0.24), f, 130.0) * (0.26 + 0.05 * i)
            place(mix, note, at, 1.0)
        place(mix, band_noise(int(SR * 0.06), 6200.0, 3000.0, rng)
              * np.exp(-np.arange(int(SR * 0.06)) / (SR * 0.014)), 122.0, 0.30)

    elif event == "illegal":
        # Dull low rejection thud — no bright attack at all.
        n = int(SR * 0.14)
        thud = band_noise(n, 300.0, 260.0, rng) * np.exp(-np.arange(n) / (SR * 0.030))
        thud = apply_tilt(thud, -12.0)
        place(mix, thud, 0.0, 1.0)
        place(mix, damped_sine(n, 115.0, 70.0) * 0.55, 0.0, 1.0)

    else:  # pragma: no cover - EVENTS is a closed list
        raise ValueError(event)

    mix = apply_tilt(mix, pack["tilt_db_at_6k"])
    # Tight head, 4 ms tail — keeps the click crisp with no ring-out.
    n = mix.size
    attack = np.clip(np.arange(n) / (SR * 0.0015), 0.0, 1.0)
    tail = np.clip((n - np.arange(n)) / (SR * 0.004), 0.0, 1.0)
    mix *= attack * tail
    peak = np.max(np.abs(mix))
    if peak > 1e-9:
        mix *= pack["level"] / peak
    return mix


def write_wav(path: Path, samples: np.ndarray) -> None:
    pcm = np.clip(samples, -1.0, 1.0)
    pcm = (pcm * 32767.0).astype("<i2")
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--verify", action="store_true",
                        help="only parse existing WAVs and report")
    args = parser.parse_args()

    if args.verify:
        ok = True
        for pack in PACKS:
            for event in EVENTS:
                path = OUT_DIR / f"{pack}_{event}.wav"
                if not path.exists():
                    print(f"MISSING {path}")
                    ok = False
                    continue
                with wave.open(str(path), "rb") as w:
                    print(f"{path.name}: {w.getframerate()} Hz "
                          f"{w.getnchannels()}ch {w.getnframes() / w.getframerate() * 1000:.0f} ms")
        return 0 if ok else 1

    total = 0
    for pi, pack in enumerate(PACKS):
        for ei, event in enumerate(EVENTS):
            # Deterministic per (pack, event) so re-runs produce byte-identical files.
            samples = render_event(pack, event, seed=1000 * pi + ei)
            path = OUT_DIR / f"{pack}_{event}.wav"
            write_wav(path, samples)
            total += 1
            print(f"wrote {path.relative_to(ROOT)} "
                  f"({samples.size / SR * 1000:.0f} ms, peak {np.max(np.abs(samples)):.2f})")
    print(f"{total} WAVs -> {OUT_DIR}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
