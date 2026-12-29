#!/usr/bin/env python3
"""Regenerate the lift's model parts and brushed metal finishes."""
import json
from pathlib import Path
import random
import struct
import zlib

ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/waterbucket_liminal"


def write_json(path, data):
    (ASSETS / path).write_text(json.dumps(data, indent=2) + "\n")


def finish(name, base, brushed):
    rng = random.Random(8784)
    rows = bytearray()
    for y in range(64):
        rows.append(0)
        band = rng.randint(-5, 5) if brushed else 0
        for x in range(64):
            grain = band + (rng.randint(-2, 2) if brushed else 0)
            rows.extend(max(0, min(255, channel + grain)) for channel in base)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 64, 64, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")
    (ASSETS / f"textures/block/{name}.png").write_bytes(png)


def control(name, elements):
    model = "waterbucket_liminal:block/" + name
    write_json(f"blockstates/{name}.json", {"variants": {
        f"facing={direction}": {"model": model, "y": i * 90}
        for i, direction in enumerate(("north", "east", "south", "west"))
    }})
    write_json(f"models/block/{name}.json", {
        "textures": {key: "waterbucket_liminal:block/" + value for key, value in {
            "particle": "lift_brushed_steel", "plate": "lift_brushed_steel",
            "trim": "lift_leaf", "lamp": "lift_indicator"
        }.items()},
        "elements": [{"from": low, "to": high, "faces": {
            face: {"texture": "#" + texture}
            for face in ("up", "down", "north", "south", "east", "west")
        }} for low, high, texture in elements],
    })


for name, color, brushed in (
        ("lift_brushed_steel", (149, 153, 151), True),
        ("lift_leaf", (112, 123, 123), True),
        ("lift_indicator", (242, 159, 73), False)):
    finish(name, color, brushed)
    mesh = json.loads((ASSETS / "foundation/opening_infill.json").read_text())
    mesh["materials"][0]["albedo"] = "waterbucket_liminal:block/" + name
    if name == "lift_indicator":
        mesh["materials"][0]["emissiveFactor"] = [.86, .46, .12]
    write_json(f"foundation/{name}.json", mesh)
    write_json(f"blockstates/foundation_{name}.json", {
        "variants": {"": {"model": "waterbucket_liminal:block/industrial_steel"}}
    })

control("lift_call", [
    ([5.4, .64, 15.04], [10.56, 6.24, 16], "plate"),
    ([7, 2.7, 14.75], [9, 4.45, 15.05], "trim"),
    ([7.65, 3.1, 14.69], [8.35, 4.05, 14.76], "lamp"),
])
control("lift_panel", [
    ([15.04, .48, 3.68], [16, 13.44, 12.32], "plate"),
    ([14.85, 10.3, 5.2], [15.05, 12.1, 10.8], "trim"),
    ([14.78, 10.9, 7.1], [14.86, 11.5, 8.9], "lamp"),
] + [([14.78, y, z], [15.05, y + 1.12, z + 1.12], "trim")
     for y in (3, 5, 7) for z in (5.5, 7.5, 9.5)])
