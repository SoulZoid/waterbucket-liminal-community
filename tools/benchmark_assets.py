#!/usr/bin/env python3
"""Create original architectural textures for the rendering benchmark."""

from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/waterbucket_liminal/textures/block"
Y, X = np.mgrid[:128, :128] / 128
RNG = np.random.default_rng(719)


def texture(name, rgb, value):
    rgb = np.clip(np.asarray(rgb) + value[:, :, None], 0, 255).astype("uint8")
    Image.fromarray(rgb).save(OUT / (name + ".png"), optimize=True)


def noise(amount):
    return RNG.normal(0, amount, X.shape)


def wave(x, y):
    return np.sin(2 * np.pi * (x * X + y * Y))


texture("benchmark_plaster", [197, 196, 185], noise(1.9) + wave(13, 8) * wave(18, -14))
texture("benchmark_arch", [149, 157, 147], noise(2) + wave(7, -13) * wave(16, 8))
texture("benchmark_diffuser", [254, 253, 250], wave(28, 0) * 1.9 + noise(.5))
texture("benchmark_water", [220, 228, 234], wave(4, 3) * wave(3, -2) * 8)

for index in range(2):
    arch = 0.48 + .11 * (Y - .18)
    screen = ((abs(X - (.49 if index == 0 else .42)) < arch * .65)
              & (Y > .21) & (Y < .82))
    border = (Y < .075) | (Y > .925) | (X < .075) | (X > .925)
    steps = (np.floor(Y * 19) % 3 == 0) & screen & (Y > .55)
    pool = np.where(screen, 24 + 90 * (1 - Y), -22 + 40 * X)
    texture("benchmark_print_" + str(index), [93, 105 + index * 5, 99 + index * 20],
            pool - 24 * steps - 20 * border + noise(2))

# Each material has a four-pixel gutter filled with its edge texels.
tiles = (
    "ceramic_wall", "ceramic_floor", "benchmark_plaster", "benchmark_arch", "chrome",
    "linoleum", "office_panel", "office_carpet", "trim", "benchmark_print_0",
    "benchmark_print_1", "benchmark_diffuser",
)
atlas = Image.new("RGB", (512, 512))
for index, name in enumerate(tiles):
    with Image.open(OUT / (name + ".png")) as source:
        patch = np.asarray(source.convert("RGB").resize((120, 120), getattr(Image, "Resampling", Image).LANCZOS))
        padded = np.pad(patch, ((4, 4), (4, 4), (0, 0)), mode="edge")
        atlas.paste(Image.fromarray(padded), ((index % 4) * 128, (index // 4) * 128))
atlas.save(OUT / "benchmark_atlas.png", optimize=True)
