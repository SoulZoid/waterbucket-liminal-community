"""Derive intermediate Meridian door poses from the original leaf and hinge."""
import argparse
import json
import math
from pathlib import Path

STEPS = 12
CLOSED = "meridian_d_solid"
OPEN = "meridian_d_solid_open"
HINGE_X, HINGE_Z = 0.0825, 0.142
SWING = math.radians(78)


def position(x, z, cosine, sine):
    x -= HINGE_X
    z -= HINGE_Z
    return HINGE_X + x * cosine - z * sine, HINGE_Z + x * sine + z * cosine


def leaf_boxes(box, cosine, sine):
    x0, y0, z0, x1, y1, z1 = box
    # Thin adjoining strips follow the rotated leaf without treating its sweep as solid.
    strips = 24
    for i in range(strips):
        left = x0 + (x1 - x0) * i / strips
        right = x0 + (x1 - x0) * (i + 1) / strips
        corners = [position(x, z, cosine, sine) for x in (left, right) for z in (z0, z1)]
        xs, zs = zip(*corners)
        yield [min(xs), y0, min(zs), max(xs), y1, max(zs)]


def generate(resources):
    assets = resources / "assets/waterbucket_liminal"
    catalog = resources / "data/waterbucket_liminal/foundation/catalog.json"
    entries = json.loads(catalog.read_text())
    entries = [entry for entry in entries if not entry["id"].startswith(CLOSED + "_swing_")]
    closed = next(entry for entry in entries if entry["id"] == CLOSED)
    opened = next(entry for entry in entries if entry["id"] == OPEN)
    model_path = assets / "foundation" / (CLOSED + ".json")
    source = model_path.read_text()
    for step in range(1, STEPS + 1):
        angle = SWING * step / STEPS
        cosine, sine = math.cos(angle), math.sin(angle)
        proxy = {name: [*closed[name][:-1], *leaf_boxes(closed[name][-1], cosine, sine)]
                 for name in ("collision", "occlusion")}
        if step == STEPS:
            opened.update(proxy)
            continue
        identifier = f"{CLOSED}_swing_{step}"
        model = json.loads(source)
        moving = {i for i, node in enumerate(model["nodes"]) if node["name"].startswith("leaf_1_")
                  and not node["name"].startswith(("leaf_1_hinge_pin_", "leaf_1_hinge_fixed_", "leaf_1_strike"))}
        for triangle in model["triangles"]:
            if triangle["node"] not in moving:
                continue
            vertex = triangle["vertices"]
            for i in range(0, len(vertex), 8):
                vertex[i], vertex[i + 2] = position(vertex[i], vertex[i + 2], cosine, sine)
                nx, nz = vertex[i + 3], vertex[i + 5]
                vertex[i + 3], vertex[i + 5] = nx * cosine - nz * sine, nx * sine + nz * cosine
        (assets / "foundation" / (identifier + ".json")).write_text(json.dumps(model, separators=(",", ":")))
        (assets / "blockstates" / ("foundation_" + identifier + ".json")).write_text(
            '{"variants":{"":{"model":"minecraft:block/barrier"}}}\n')
        entries.append(dict(closed, id=identifier, size=opened["size"], **proxy))
    catalog.write_text(json.dumps(entries, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("resources", type=Path)
    generate(parser.parse_args().resources)
