#!/usr/bin/env python3
"""Build public fixture graphics from collision boxes and procedural textures."""

import json
from pathlib import Path

RESOURCES = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = RESOURCES / "assets/waterbucket_liminal"
TEXTURES = ASSETS / "textures/block"


def box_triangles(bounds):
    x0, y0, z0, x1, y1, z1 = bounds
    corners = [(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
    faces = (
        ((0, 1, 3, 2), (-1, 0, 0)),
        ((4, 6, 7, 5), (1, 0, 0)),
        ((0, 4, 5, 1), (0, -1, 0)),
        ((2, 3, 7, 6), (0, 1, 0)),
        ((0, 2, 6, 4), (0, 0, -1)),
        ((1, 5, 7, 3), (0, 0, 1)),
    )
    for face, normal in faces:
        vertices = [(*corners[index], *normal, *uv) for index, uv in
                    zip(face, ((0, 0), (1, 0), (1, 1), (0, 1)))]
        for order in ((0, 1, 2), (0, 2, 3)):
            yield {"material": 0, "node": 0,
                   "vertices": [component for index in order for component in vertices[index]]}


def main():
    catalog = json.loads((RESOURCES / "data/waterbucket_liminal/foundation/catalog.json").read_text())
    bench = next(entry for entry in catalog if entry["id"] == "test_bench")
    mesh = {
        "version": 1,
        "nodes": [{"name": "Root", "parent": -1, "pivot": [0, 0, 0],
                   "matrix": [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]}],
        "materials": [{"name": "Brushed metal", "baseColor": [1, 1, 1, 1],
                       "albedo": "waterbucket_liminal:block/foundation/test_bench_0",
                       "metallic": 0, "roughness": 0.75, "alphaMode": "OPAQUE",
                       "emissiveFactor": [0, 0, 0], "doubleSided": False}],
        "triangles": [face for box in bench["collision"] for face in box_triangles(box)],
        "blocksPerMeter": 1,
        "offset": [0, 0, 0],
    }
    (ASSETS / "foundation/test_bench.json").write_text(json.dumps(mesh, separators=(",", ":")) + "\n")
    for target, source in (
        ("foundation/test_bench_0", "lift_brushed_steel"),
        ("office_paint", "drywall"),
        ("plant_log", "industrial_steel"),
    ):
        (TEXTURES / f"{target}.png").write_bytes((TEXTURES / f"{source}.png").read_bytes())


if __name__ == "__main__":
    main()
