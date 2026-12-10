#!/usr/bin/env python3
"""Generate seamless material-inspired board tiles for the app.

Produces one WebP tile per BoardSurfaceStyle into app/src/main/res/drawable-nodpi/
(btex_*.webp) plus, with --preview, a contact sheet that mocks the runtime
pipeline (tile + per-square theme tint) so the result can be eyeballed offline.

All noise is FFT band-passed, which makes it exactly periodic across the tile
edges — the Compose BitmapShader repeats it with TileMode.REPEAT, so any seam
would be visible on the board.

Usage:
    python3 scripts/generate_board_textures.py [--preview PATH.png]
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, features

SIZE = 512
OUT_DIR = Path("app/src/main/res/drawable-nodpi")


# ---------------------------------------------------------------------------
# Tileable noise
# ---------------------------------------------------------------------------
def _freq_grid(n: int) -> tuple[np.ndarray, np.ndarray]:
    fx = np.fft.fftfreq(n) * n  # cycles across the tile
    fy = np.fft.fftfreq(n) * n
    return np.meshgrid(fx, fy, indexing="ij")


def band_noise(n: int, low: float, high: float, seed: int) -> np.ndarray:
    """Band-passed white noise in [-1, 1]; periodic by construction."""
    rng = np.random.default_rng(seed)
    white = rng.normal(size=(n, n))
    spec = np.fft.fft2(white)
    fx, fy = _freq_grid(n)
    r = np.sqrt(fx * fx + fy * fy)
    mask = ((r >= low) & (r <= high)).astype(np.float64)
    # Soft edges keep the spectrum from ringing.
    mask = np.fft.ifftshift(mask) if False else mask
    out = np.fft.ifft2(spec * mask).real
    std = out.std()
    if std > 1e-12:
        out /= std
    return np.clip(out, -3.0, 3.0) / 3.0


def fbm(n: int, base: float, octaves: int, seed: int, gain: float = 0.5) -> np.ndarray:
    total = np.zeros((n, n))
    amp = 1.0
    norm = 0.0
    for o in range(octaves):
        lo = base * (2 ** o) * 0.7
        hi = base * (2 ** o) * 1.6
        total += amp * band_noise(n, lo, hi, seed + o * 101)
        norm += amp
        amp *= gain
    return total / norm


def coords(n: int) -> tuple[np.ndarray, np.ndarray]:
    g = np.linspace(0.0, 1.0, n, endpoint=False)
    return np.meshgrid(g, g, indexing="ij")


def to_u8(rgb: np.ndarray) -> np.ndarray:
    return np.clip(rgb * 255.0, 0, 255).astype(np.uint8)


def save_webp(arr: np.ndarray, name: str) -> Path:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / f"btex_{name}.webp"
    Image.fromarray(to_u8(arr), "RGB").save(path, "WEBP", lossless=(name in {"wood", "frost"}), quality=82, method=6)
    return path


# ---------------------------------------------------------------------------
# Materials
# ---------------------------------------------------------------------------
def wood(n: int = SIZE) -> np.ndarray:
    """AI-generated wood surface, edge-blended to avoid seams when tiled."""
    source = Path(__file__).resolve().parents[1] / "assets/board_wood_reference.png"
    image = Image.open(source).convert("RGB").resize((n, n), Image.Resampling.LANCZOS)
    rgb = np.asarray(image, dtype=np.float64) / 255.0
    band = max(1, n // 8)
    # Fade half the edge mismatch into each side without mirroring the wood grain.
    delta = rgb[:, -1, :].copy() - rgb[:, 0, :].copy()
    for i in range(band):
        weight = 0.5 * (1.0 - i / band)
        rgb[:, i, :] += delta * weight
        rgb[:, -1 - i, :] -= delta * weight
    delta = rgb[-1, :, :].copy() - rgb[0, :, :].copy()
    for i in range(band):
        weight = 0.5 * (1.0 - i / band)
        rgb[i, :, :] += delta * weight
        rgb[-1 - i, :, :] -= delta * weight
    return np.clip(rgb, 0, 1)


def frost(n: int = SIZE) -> np.ndarray:
    """Tinted, softened ambientCG Snow004 (CC0); see THIRD_PARTY_NOTICES.md."""
    source = Path(__file__).resolve().parents[1] / "assets/board_snow004_cc0.jpg"
    image = Image.open(source).convert("L").resize((n, n), Image.Resampling.LANCZOS)
    luminance = np.asarray(image, dtype=np.float64) / 255.0
    value = (luminance - luminance.mean()) * 2.0
    rgb = np.array([0.87, 0.90, 0.93]) + value[..., None]
    # Gradually remove mismatch at the edges before forcing exact lossless seams.
    band = max(1, n // 8)
    for axis in (1, 0):
        rgb = np.swapaxes(rgb, 0, axis)
        delta = rgb[-1].copy() - rgb[0].copy()
        for i in range(band):
            correction = delta * (0.5 * (1.0 - i / band))
            rgb[i] += correction
            rgb[-1 - i] -= correction
        rgb = np.swapaxes(rgb, 0, axis)
    rgb = np.clip(rgb, 0, 1)
    rgb[-1, :, :] = rgb[0, :, :]
    rgb[:, -1, :] = rgb[:, 0, :]
    return rgb


def marble(n: int = SIZE) -> np.ndarray:
    x, y = coords(n)
    turb = fbm(n, 2.0, 5, seed=41) * 0.55 + fbm(n, 6.0, 3, seed=42) * 0.25
    vein_field = np.sin((2.0 * x + y) * 5.0 * 2 * math.pi + turb * 9.0)
    veins = np.clip(1.0 - np.abs(vein_field) * 4.0, 0.0, 1.0) ** 1.4
    cloud = 0.5 + 0.5 * fbm(n, 1.5, 4, seed=43)
    base = 0.87 + 0.10 * cloud
    rgb = np.stack([base, base * 0.995, base * 0.985], axis=-1)
    vein_col = np.array([0.42, 0.45, 0.50])
    rgb = rgb * (1 - veins[..., None] * 0.95) + vein_col * (veins[..., None] * 0.95)
    # Thin secondary hairlines (integer 2π phase so the tile wraps seamlessly).
    vein2 = np.clip(1.0 - np.abs(np.sin((x - y) * 9.0 * 2 * math.pi + turb * 14.0)) * 7.0, 0, 1)
    rgb = rgb * (1 - vein2[..., None] * 0.55) + np.array([0.52, 0.55, 0.60]) * (vein2[..., None] * 0.55)
    # Faint grey clouding between veins.
    shade = fbm(n, 3.0, 3, seed=44) * 0.5 + 0.5
    rgb *= (0.94 + 0.06 * shade)[..., None]
    return rgb


def metal(n: int = SIZE) -> np.ndarray:
    # Brushed streaks: noise varying mostly across Y (fine lines run along X).
    rng = np.random.default_rng(7)
    white = rng.normal(size=(n, n))
    spec = np.fft.fft2(white)
    fx, fy = _freq_grid(n)
    # High frequency in Y, low in X → long horizontal streaks.
    mask = ((np.abs(fy) > 4) & (np.abs(fy) < 160) & (np.abs(fx) < 24)).astype(np.float64)
    streaks = np.fft.ifft2(spec * mask).real
    streaks /= (streaks.std() + 1e-12)
    grain = fbm(n, 32.0, 2, seed=71) * 0.35
    x, y = coords(n)
    grad = 0.62 + 0.16 * np.sin((y + 0.1 * fbm(n, 1.0, 2, seed=72)) * math.pi)
    lum = grad + 0.085 * streaks + 0.03 * grain
    base = np.array([0.74, 0.75, 0.77])
    warm = np.array([0.82, 0.80, 0.75])
    tint = base + (warm - base) * (0.5 + 0.5 * fbm(n, 1.0, 2, seed=73))[..., None]
    rgb = tint * lum[..., None]
    # One soft specular band.
    band = np.exp(-((y - 0.32) ** 2) / 0.006)
    rgb += band[..., None] * 0.10
    return np.clip(rgb, 0, 1)


def cork(n: int = SIZE) -> np.ndarray:
    x, y = coords(n)
    base = 0.62 + 0.10 * fbm(n, 2.0, 3, seed=81)
    rgb = np.stack([base * 1.02, base * 0.86, base * 0.66], axis=-1)
    rng = np.random.default_rng(82)
    # Cork chips: random rounded flecks of varying tone.
    for _ in range(240):
        cx, cy = rng.uniform(0, 1, 2)
        rx, ry = rng.uniform(0.010, 0.032, 2)
        tone = rng.uniform(-0.16, 0.14)
        dx = np.minimum(np.abs(x - cx), 1 - np.abs(x - cx))
        dy = np.minimum(np.abs(y - cy), 1 - np.abs(y - cy))
        d = (dx / rx) ** 2 + (dy / ry) ** 2
        blob = np.clip(1.0 - d, 0, 1) ** 0.6
        rgb += blob[..., None] * tone * np.array([1.0, 0.9, 0.75])
    # Dark pits.
    for _ in range(60):
        cx, cy = rng.uniform(0, 1, 2)
        r = rng.uniform(0.004, 0.010)
        dx = np.minimum(np.abs(x - cx), 1 - np.abs(x - cx))
        dy = np.minimum(np.abs(y - cy), 1 - np.abs(y - cy))
        d = np.sqrt(dx * dx + dy * dy) / r
        pit = np.clip(1.0 - d, 0, 1) ** 0.5
        rgb -= pit[..., None] * 0.28 * np.array([1.0, 0.85, 0.7])
    return np.clip(rgb, 0, 1)


def linen(n: int = SIZE) -> np.ndarray:
    x, _ = coords(n)
    _, y = coords(n)
    threads = 26  # divides 512 evenly when scaled below
    warp = 0.5 + 0.5 * np.sin(x * threads * 2 * math.pi)
    weft = 0.5 + 0.5 * np.sin(y * threads * 2 * math.pi)
    # Plain weave: alternate which thread floats.
    checker = ((np.floor(x * threads) + np.floor(y * threads)) % 2)
    float_warp = checker
    weave = np.where(float_warp > 0.5, warp, weft)
    fiber = fbm(n, 48.0, 2, seed=91) * 0.10
    lum = 0.55 + 0.24 * (weave - 0.5) * 2.0 * 0.5 + 0.16 * weave + fiber
    base = np.array([0.80, 0.78, 0.72])
    shade = np.array([0.58, 0.56, 0.50])
    rgb = shade + (base - shade) * lum[..., None]
    # Nubs.
    nub = np.clip(1.0 - np.abs(np.sin((x + y) * threads * math.pi)) * 3.0, 0, 1)
    rgb += (nub * 0.05)[..., None]
    return np.clip(rgb, 0, 1)


def stripes(n: int = SIZE) -> np.ndarray:
    x, y = coords(n)
    period = 8  # diagonal stripes, integer period → seamless
    diag = (x + y) * period
    frac = diag - np.floor(diag)
    band = np.where(frac < 0.5, 1.0, 0.0)
    soft = 0.5 + 0.5 * np.sin((diag % 1.0 - 0.25) * 2 * math.pi)
    fabric = fbm(n, 40.0, 2, seed=101) * 0.06
    lum = 0.66 + 0.16 * band + 0.05 * soft + fabric
    # Alternate stripe tone (awning canvas).
    row = np.floor(diag) % 2
    tone = np.where(row[..., None] > 0.5, np.array([0.86, 0.84, 0.78]), np.array([0.72, 0.70, 0.66]))
    rgb = tone * lum[..., None]
    return np.clip(rgb, 0, 1)


def denim(n: int = SIZE) -> np.ndarray:
    x, y = coords(n)
    period = 16
    diag = (x * 2 + y) * period / 2  # 45-ish degree twill, integer period
    frac = diag - np.floor(diag)
    warp_float = (frac < 0.34).astype(np.float64)
    dye = fbm(n, 2.5, 4, seed=111) * 0.5 + 0.5
    lum = 0.46 + 0.16 * warp_float + 0.14 * dye
    indigo = np.array([0.28, 0.34, 0.50])
    pale = np.array([0.62, 0.66, 0.76])
    rgb = indigo + (pale - indigo) * lum[..., None]
    # White weft flecks.
    rng = np.random.default_rng(112)
    fleck = np.zeros((n, n))
    for _ in range(170):
        cx, cy = rng.uniform(0, 1, 2)
        dx = np.minimum(np.abs(x - cx), 1 - np.abs(x - cx))
        dy = np.minimum(np.abs(y - cy), 1 - np.abs(y - cy))
        d = np.sqrt(dx * dx + dy * dy) / 0.006
        fleck += np.clip(1.0 - d, 0, 1)
    rgb += np.clip(fleck, 0, 1)[..., None] * 0.20
    return np.clip(rgb, 0, 1)


def basket(n: int = SIZE) -> np.ndarray:
    x, y = coords(n)
    cells = 4
    cx = np.floor(x * cells)
    cy = np.floor(y * cells)
    alt = (cx + cy) % 2
    uh = (x * cells) - np.floor(x * cells)
    uv = (y * cells) - np.floor(y * cells)
    # Two rounded ribbons per cell (peaks at 1/4 and 3/4) so the weave reads as
    # interlaced straps instead of one fat block.
    rib_h = np.abs(np.sin(uh * 2 * math.pi)) ** 0.55
    rib_v = np.abs(np.sin(uv * 2 * math.pi)) ** 0.55
    weave = np.where(alt > 0.5, rib_h, rib_v)
    # The perpendicular strap dives under at cell edges: darken the ends.
    under = np.where(alt > 0.5, np.minimum(uv, 1 - uv), np.minimum(uh, 1 - uh))
    dive = np.clip(1.0 - under * 6.0, 0.0, 1.0)
    fiber = fbm(n, 36.0, 2, seed=121) * 0.08
    lum = 0.50 + 0.34 * weave + fiber
    base = np.array([0.78, 0.70, 0.54])
    dark = np.array([0.46, 0.39, 0.28])
    rgb = dark + (base - dark) * lum[..., None]
    shadow = np.clip(1.0 - np.abs(weave) * 4.0, 0, 1)
    rgb *= (1.0 - 0.25 * shadow - 0.22 * dive * weave)[..., None]
    return np.clip(rgb, 0, 1)


def gingham(n: int = SIZE) -> np.ndarray:
    x, y = coords(n)
    cells = 8
    sx = (np.floor(x * cells) % 2)
    sy = (np.floor(y * cells) % 2)
    # Two overlapping semi-transparent bands → 3 tones, like real gingham.
    coverage = 0.34 * sx + 0.34 * sy
    fabric = fbm(n, 44.0, 2, seed=131) * 0.05
    lum = 0.86 - coverage * 0.44 + fabric
    base = np.array([0.92, 0.92, 0.90])
    rgb = base * lum[..., None]
    # Crisp thread grid.
    gx = np.abs(np.sin(x * cells * math.pi))
    gy = np.abs(np.sin(y * cells * math.pi))
    thread = np.clip(1.0 - np.minimum(gx, gy) * 8.0, 0, 1)
    rgb *= (1.0 - 0.10 * thread)[..., None]
    return np.clip(rgb, 0, 1)


def glass(n: int = SIZE) -> np.ndarray:
    x, y = coords(n)
    frost = fbm(n, 3.0, 4, seed=141) * 0.5 + 0.5
    micro = fbm(n, 40.0, 2, seed=142) * 0.05
    # Vertical satin smudge (rolled glass).
    satin = 0.5 + 0.5 * np.sin((x + fbm(n, 1.5, 2, seed=143) * 0.2) * 6 * math.pi)
    lum = 0.74 + 0.14 * frost + 0.05 * satin + micro
    cool = np.array([0.86, 0.90, 0.95])
    warm = np.array([0.93, 0.94, 0.95])
    rgb = (cool + (warm - cool) * frost[..., None]) * lum[..., None]
    return np.clip(rgb, 0, 1)


def newsprint(n: int = SIZE) -> np.ndarray:
    fiber = fbm(n, 60.0, 3, seed=151) * 0.5 + 0.5
    streak = band_noise(n, 2.0, 90.0, seed=154) * 0.5 + 0.5  # paper maker's lines
    blotch = fbm(n, 1.5, 3, seed=152) * 0.5 + 0.5
    rng = np.random.default_rng(153)
    speck = rng.random((n, n))
    ink = (speck > 0.9955).astype(np.float64)
    ink += (speck > 0.9995).astype(np.float64)  # occasional darker flecks
    # Faint column rules like newsprint texture.
    x, _ = coords(n)
    cols = np.clip(1.0 - np.abs(np.sin(x * 6 * math.pi)) * 12.0, 0, 1) * 0.07
    lum = (
        0.84
        + 0.13 * (fiber - 0.5)
        + 0.07 * (streak - 0.5)
        + 0.07 * (blotch - 0.5)
        - 0.40 * ink
        - cols
    )
    paper = np.array([0.93, 0.92, 0.89])
    rgb = paper * lum[..., None]
    return np.clip(rgb, 0, 1)


MATERIALS = {
    "wood": wood,
    "frost": frost,
    "marble": marble,
    "metal": metal,
    "cork": cork,
    "linen": linen,
    "stripes": stripes,
    "denim": denim,
    "basket": basket,
    "gingham": gingham,
    "glass": glass,
    "newsprint": newsprint,
}


# ---------------------------------------------------------------------------
# Contact sheet: mocks the runtime pipeline (tile + per-square theme tint)
# ---------------------------------------------------------------------------
def _hex(color: str) -> np.ndarray:
    c = color.lstrip("#")
    return np.array([int(c[i:i + 2], 16) / 255 for i in (0, 2, 4)])


def preview_sheet(path: Path, tiles: dict[str, np.ndarray]) -> None:
    """8x8 board per material with the same tint alphas as the Compose code."""
    LIGHT_TINT, DARK_TINT = 0.46, 0.72
    themes = [  # (light, dark) pulled from AcasBoardThemes
        ("#F0D9B5", "#B58863"),  # walnut / wood
        ("#DFE3EA", "#414957"),  # marble & onyx
        ("#EBECD0", "#779556"),  # club green
        ("#E4ECF5", "#496F9C"),  # deep ocean
    ]
    cell = 96
    board_px = cell * 8
    pad = 16
    cols = 4
    rows = math.ceil(len(MATERIALS) / cols)
    sheet = Image.new(
        "RGB",
        (cols * (board_px + pad) + pad, rows * (board_px + pad) + pad),
        (24, 24, 26),
    )
    for idx, (name, tex) in enumerate(tiles.items()):
        col = idx % cols
        row = idx // cols
        # Tile the texture to board size.
        reps_x = math.ceil(board_px / tex.shape[0])
        reps_y = math.ceil(board_px / tex.shape[1])
        big = np.tile(tex, (reps_y, reps_x, 1))[:board_px, :board_px]
        light, dark = themes[idx % len(themes)]
        board = big.copy()
        for r in range(8):
            for c in range(8):
                tint = light if (r + c) % 2 == 0 else dark
                a = LIGHT_TINT if (r + c) % 2 == 0 else DARK_TINT
                sl = board[r * cell:(r + 1) * cell, c * cell:(c + 1) * cell]
                sl[:] = sl * (1 - a) + _hex(tint) * a
        img = Image.fromarray(to_u8(board))
        sheet.paste(img, (pad + col * (board_px + pad), pad + row * (board_px + pad)))
    sheet.save(path)
    print(f"preview → {path}")


def main() -> int:
    if not features.check("webp"):
        print("Pillow without WebP support", file=sys.stderr)
        return 1
    tiles: dict[str, np.ndarray] = {}
    for name, fn in MATERIALS.items():
        arr = fn(SIZE)
        # Seam detection: the wrap-around step (last row → first row) compared with
        # the strongest internal one-pixel steps (p99). Sharp-but-periodic patterns
        # (gingham cells, twill thresholds) produce equally strong internal steps,
        # so only a genuinely non-periodic drift pushes the ratio well above 1.
        wrap = max(
            float(np.abs(arr[0] - arr[-1]).mean()),
            float(np.abs(arr[:, 0] - arr[:, -1]).mean()),
        )
        internal = np.concatenate([
            np.abs(np.diff(arr, axis=0)).mean(axis=(1, 2)),
            np.abs(np.diff(arr, axis=1)).mean(axis=(0, 2)),
        ])
        peak = float(internal.max()) + 1e-9
        ratio = wrap / peak
        path = save_webp(arr, name)
        size_kb = path.stat().st_size / 1024
        tiles[name] = arr
        print(f"{name:10s} seam_ratio={ratio:5.2f} {size_kb:6.1f} KB  {path}")
        if ratio > 4.0:
            print(f"  WARNING: {name} wrap ratio {ratio:.2f} suggests a visible seam", file=sys.stderr)

    if "--preview" in sys.argv:
        i = sys.argv.index("--preview")
        out = Path(sys.argv[i + 1]) if i + 1 < len(sys.argv) else Path("texture_preview.png")
        preview_sheet(out, tiles)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
