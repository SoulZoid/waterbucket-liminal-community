#!/usr/bin/env python3
"""Reproduce the Meridian field-cell sleeve, contacts and insulated band without external assets."""
from pathlib import Path
import random
import struct
import zlib

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/waterbucket_liminal/textures/block"


def chunk(code, body):
    return struct.pack(">I", len(body)) + code + body + struct.pack(">I", zlib.crc32(code + body))


def texture(name, color, roughness, grain):
    rng = random.Random(name)
    pixels = bytearray()
    for y in range(32):
        pixels.append(0)
        stripe = rng.randint(-grain, grain)
        for x in range(32):
            wear = stripe + rng.randint(-roughness, roughness)
            if name == "shell":
                if 5 <= x <= 26 and 9 <= y <= 22:
                    wear += 8
                    if (10 <= x <= 21 and y in (12, 13, 16)) or (10 <= x <= 17 and y == 19):
                        wear += 90
                if y in (1, 30):
                    wear += 15
            pixels.extend(max(0, min(255, channel + wear)) for channel in color)
    header = struct.pack(">IIBBBBB", 32, 32, 8, 2, 0, 0, 0)
    (ROOT / f"cell_{name}.png").write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(pixels, 9)) + chunk(b"IEND", b""))


if __name__ == "__main__":
    texture("shell", (36, 38, 37), 5, 2)
    texture("cap", (170, 166, 152), 4, 15)
    texture("stripe", (196, 145, 49), 6, 3)
    texture("neutral", (255, 255, 255), 0, 0)
