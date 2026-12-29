#!/usr/bin/env python3
"""Build the editable field equipment and office luminaire model JSON."""
import json
import sys
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/waterbucket_liminal"
FACES = ("north", "south", "east", "west", "up", "down")


def box(start, end, material, faces=FACES, rotation=None):
    surface = {"texture": "#" + material}
    part = {"from": start, "to": end, "faces": {face: surface for face in faces}}
    if material == "powered_diffuser":
        part.update(light_emission=15, shade=False)
    if rotation is not None:
        part["rotation"] = rotation
    return part


def sleeve(y, low, high, radius, material, caps=()):
    """Eight side faces with capped sections where a lens or end plate is visible."""
    center = (8, y, (low + high) / 2)
    apothem = radius * .9238795
    side = radius * .3826834
    result = []
    for angle in (0, 45):
        rotation = {"origin": center, "axis": "z", "angle": angle} if angle else None
        for sign, vertical, horizontal in ((-1, "west", "down"), (1, "east", "up")):
            x = round(8 + apothem * sign, 4)
            height = round(y + apothem * sign, 4)
            result.append(box([x, y - side, low], [x, y + side, high], material, (vertical,), rotation))
            result.append(box([8 - side, height, low], [8 + side, height, high], material, (horizontal,), rotation))
    half = round(radius * .7071, 4)
    start = [8 - half, y - half, low]
    end = [8 + half, y + half, high]
    if caps:
        for angle in (0, 45):
            rotation = {"origin": center, "axis": "z", "angle": angle} if angle else None
            # Caps sit behind the rim, with a subpixel offset avoiding coplanar triangles.
            offset = .002 if angle else 0
            result.append(box([start[0], start[1], low + offset], [end[0], end[1], high - offset],
                              material, caps, rotation))
    return result


def pack_model(name, textures, geometry, group="item", template=None, compact_geometry=False, gui=None, output=ASSETS):
    path = output / "models" / group / (name + ".json")
    display = json.loads(template.read_text()).get("display") if template else None
    if gui is not None:
        rotation, scale = gui
        display = dict(display or {}, gui={"rotation": rotation, "scale": [scale] * 3})
    resolved = {key: (value if ":" in value else "waterbucket_liminal:block/" + value)
                for key, value in textures.items()}
    resolved["particle"] = next(iter(resolved.values()))
    model = {"ambientocclusion": False, "textures": resolved, "elements": geometry}
    if display:
        model["display"] = display
    if compact_geometry:
        del model["elements"]
        header = json.dumps(model, indent=2).rstrip()[:-2]
        elements = ",\n".join("    " + json.dumps(part, separators=(",", ":")) for part in geometry)
        path.write_text(header + ',\n  "elements": [\n' + elements + "\n  ]\n}\n")
    else:
        path.write_text(json.dumps(model, indent=2) + "\n")


def radio_preview():
    """Build only the opt-in development overlay, using the existing field palette."""
    root = ASSETS.parents[4] / "build/radio-preview/assets/waterbucket_liminal"
    (root / "items").mkdir(parents=True, exist_ok=True)
    (root / "models/item").mkdir(parents=True, exist_ok=True)
    parts = [
        box([5.9, 3, 6.65], [10.1, 10.8, 9.35], "case"),
        box([5.78, 3.2, 6.8], [10.22, 4.1, 9.45], "rubber"),
        box([6, 4.15, 9.35], [10, 9.6, 9.75], "rubber"),
        box([7.1, 6.6, 9.76], [8.9, 10.4, 10.02], "metal"),
        box([5.64, 7, 7.25], [5.9, 9.6, 8.85], "rubber"),
        box([5.63, 5.4, 7.3], [5.9, 6.35, 8.8], "red"),
        box([6.28, 10.8, 7.2], [7.22, 11.5, 8.2], "metal"),
        box([6.44, 11.5, 7.38], [7.06, 16.4, 8.02], "rubber"),
        box([8.65, 10.8, 7.25], [9.79, 11.65, 8.45], "rubber"),
        box([9.06, 11.65, 7.28], [9.29, 11.7, 7.83], "paper"),
        box([6.43, 8.9, 6.54], [9.57, 10.14, 6.65], "metal"),
        box([6.68, 9.12, 6.49], [9.32, 9.92, 6.54], "lens"),
        box([6.6, 4.44, 6.59], [9.4, 4.94, 6.65], "paper"),
    ]
    for i in range(7):
        y = 5.4 + i * .44
        parts.append(box([6.45, y, 6.45], [9.55, y + .2, 6.65], "rubber"))
    textures = dict(case="black_plastic", rubber="rubber", metal="industrial_steel",
                    lens="field_lens", red="field_red", paper="field_paper")
    pack_model("field_radio", textures, parts, compact_geometry=True,
               template=ASSETS / "models/item/field_dressing.json", gui=([18, 208, 0], 1.04), output=root)
    (root / "items/field_radio.json").write_text(json.dumps({
        "model": {"type": "minecraft:model", "model": "waterbucket_liminal:item/field_radio"}
    }, indent=2) + "\n")


if __name__ == "__main__" and "--radio-preview" in sys.argv:
    radio_preview()
    raise SystemExit


flashlight = [
    *sleeve(8, 4, 13.4, 1.8, "alloy"),
    *sleeve(8, 6, 12.5, 1.92, "rubber"),
    *sleeve(8, 12.65, 14.65, 1.85, "cap", ("south",)),
    *sleeve(8, 13, 13.38, 1.98, "rubber"),
    *sleeve(8, 3, 4.1, 2.15, "cap"),
    *sleeve(8, 1.35, 3.05, 2.52, "alloy"),
    *sleeve(8, .7, 1.4, 2.66, "cap", ("north",)),
    *sleeve(8, .67, .85, 2.11, "reflector", ("north",)),
    *sleeve(8, .65, .7, 1.73, "lens", ("north",)),
    box([7.1, 9.64, 4.3], [8.9, 10.18, 6.2], "cap"),
    box([7.32, 10.17, 4.57], [8.68, 10.38, 5.7], "rubber"),
    *[box([7.4 + i * .42, 9.79, 6.38], [7.62 + i * .42, 9.85, 6.67], "indicator") for i in range(3)],
]
for z in (7, 8.25, 9.5, 10.75, 12):
    flashlight += sleeve(8, z, z + .21, 2.02, "rubber")

pack_model("field_flashlight", {
    "alloy": "industrial_steel", "rubber": "rubber", "cap": "black_plastic", "reflector": "chrome",
    "lens": "waterbucket_liminal:block/field_lens", "indicator": "waterbucket_liminal:block/field_green",
}, flashlight, template=ASSETS / "models/item/field_flashlight.json", gui=([25, 137, -12], 1.1))

camcorder = [
    box([5, 5, 3.5], [11.8, 10.8, 13.4], "shell"),
    box([5.2, 4.6, 3.8], [11.5, 5.1, 13.1], "rubber"),
    box([5.2, 10.8, 4], [11.4, 11.45, 12], "shell"),
    *sleeve(8, 1, 4.3, 2.8, "rubber"),
    *sleeve(8, .8, 1.18, 2.92, "trim", ("north",)),
    *sleeve(8, .75, .9, 2.36, "reflector", ("north",)),
    *sleeve(8, .71, .78, 2.05, "glass", ("north",)),
    box([5.65, 6.15, 13.4], [10.35, 9.65, 14.8], "rubber"),
    box([6.1, 6.55, 14.8], [9.9, 9.2, 15.42], "trim"),
    box([7.1, 10.45, 11.7], [10.4, 12.65, 14.5], "rubber"),
    box([7.45, 10.77, 14.48], [10.05, 12.25, 14.56], "glass"),
    box([4.64, 5.5, 5.2], [5.03, 10.3, 12.2], "trim"),
    box([4.54, 6.15, 5.7], [4.65, 9.68, 11.7], "glass"),
    box([4.47, 6.25, 5.55], [5.15, 9.8, 6.15], "rubber"),
    box([11.81, 6, 5.4], [12.06, 10.26, 12.3], "trim"),
    box([12, 6.2, 5.5], [12.9, 9.5, 6.1], "rubber"),
    box([12, 6.2, 11.2], [12.9, 9.5, 11.8], "rubber"),
    box([12.75, 7.5, 5.9], [13.1, 8.7, 11.4], "strap"),
    box([8, 11.45, 6.6], [10.05, 11.73, 7.65], "rubber"),
    box([9.35, 11.72, 6.65], [10, 11.8, 7.6], "trim"),
    box([11.45, 8.95, 13.0], [12, 9.48, 13.6], "record"),
    *[box([6.15 + i * .63, 11.42, 8.75], [6.52 + i * .63, 11.56, 9.35], "trim") for i in range(3)],
]
pack_model("field_camera", {
    "shell": "painted_concrete", "rubber": "black_plastic", "trim": "industrial_steel", "reflector": "chrome",
    "glass": "screen", "strap": "rubber", "record": "waterbucket_liminal:block/field_red",
}, camcorder, template=ASSETS / "models/item/field_camera.json", gui=([25, 138, -5], 1))

def aperture(y, z, radius, material, face):
    """Pixel-stepped octagonal face inside the machined sides of the lens."""
    apothem = radius * .9238795
    corner = radius * .3826834
    edges = (-apothem, -(apothem + corner) / 2, -corner, corner, (apothem + corner) / 2, apothem)
    result = []
    for bottom, top in zip(edges, edges[1:]):
        width = min(apothem, apothem + corner - abs((bottom + top) / 2))
        result.append(box([8 - width, y + bottom, z], [8 + width, y + top, z], material, (face,)))
    return result


# The close camera model has a narrower cassette housing and a strap that clears the hand.
hand_camera = [
    *sleeve(8, 1, 4.3, 2.8, "rubber"),
    *sleeve(8, .8, 1.18, 2.92, "trim"),
    *aperture(8, .81, 2.92, "trim", "north"),
    *aperture(8, .79, 2.48, "reflector", "north"),
    *aperture(8, .77, 2.15, "glass", "north"),
    box([5.4, 5.4, 3.6], [11.3, 10.6, 12.5], "shell"),
    box([5.6, 5.1, 3.8], [11.1, 5.5, 12.25], "rubber"),
    box([5.7, 10.55, 4.2], [10.95, 10.9, 11.9], "trim"),
    box([6.15, 6.1, 12.45], [10.85, 9.55, 14.25], "battery"),
    box([6.5, 6.4, 14.24], [10.5, 9.22, 14.48], "rubber"),
    box([6.85, 8.94, 14.46], [8.25, 9.19, 14.58], "trim"),
    box([6.55, 10.45, 10.2], [9.7, 11.95, 13.55], "rubber"),
    box([7.04, 10.77, 13.55], [9.22, 11.64, 13.6], "glass"),
    box([10.95, 9.1, 12.2], [11.55, 9.7, 12.79], "record"),
    box([8.4, 10.88, 6.6], [10.15, 11.15, 7.6], "rubber"),
    box([11.29, 6.35, 5.6], [12.32, 8.4, 6.25], "trim"),
    box([11.29, 6.35, 11.35], [12.32, 8.4, 12], "trim"),
    box([12.28, 6.72, 5.95], [14.12, 7.92, 6.35], "strap"),
    box([12.28, 6.72, 11.26], [14.12, 7.92, 11.65], "strap"),
    box([13.84, 6.72, 6.32], [14.14, 7.92, 11.29], "strap"),
    box([5.04, 6.05, 4.8], [5.42, 9.95, 5.42], "trim"),
]
camera_textures = {
    "shell": "painted_concrete", "rubber": "black_plastic", "trim": "industrial_steel",
    "reflector": "chrome", "glass": "screen", "strap": "rubber", "record": "waterbucket_liminal:block/field_red",
    "battery": "black_plastic",
}
lcd = [
    box([4.98, 5.8, 5.25], [5.37, 10.02, 11.68], "rubber"),
    box([5.36, 6.24, 5.73], [5.40, 9.58, 11.2], "glass"),
    box([5.36, 6.20, 10.83], [5.41, 6.42, 11.13], "trim"),
]


def mirror_camera(parts):
    reflected = []
    for part in parts:
        low, high = part["from"], part["to"]
        faces = {"east": "west", "west": "east"}
        mirrored = {**part, "from": [16 - high[0], *low[1:]], "to": [16 - low[0], *high[1:]],
                    "faces": {faces.get(face, face): material for face, material in part["faces"].items()}}
        if "rotation" in part:
            x, y, z = part["rotation"]["origin"]
            mirrored["rotation"] = {**part["rotation"], "origin": [16 - x, y, z],
                                    "angle": -part["rotation"]["angle"]}
        reflected.append(mirrored)
    return reflected


hand_flashlight = [
    # Close the exposed shoulders between the faceted barrel and its wider collars.
    *aperture(8, 4, 2.02, "cap", "south"),
    *aperture(8, 2.9, 2.26, "alloy", "south"),
    *aperture(8, 1.7, 2.39, "cap", "south"),
    *aperture(8, 12.85, 1.82, "cap", "north"),
    *aperture(8, 12.8, 1.79, "rubber", "south"),
    *aperture(8, 6, 1.79, "rubber", "north"),
    *sleeve(8, 3.6, 13.3, 1.66, "alloy"),
    *sleeve(8, 6, 12.8, 1.79, "rubber"),
    *sleeve(8, 12.85, 13.95, 1.82, "cap"),
    *aperture(8, 13.95, 1.82, "cap", "south"),
    *sleeve(8, 2.8, 4, 2.02, "cap"),
    *sleeve(8, 1.65, 2.9, 2.26, "alloy"),
    *sleeve(8, 1.1, 1.7, 2.39, "cap"),
    *aperture(8, 1.10, 2.39, "cap", "north"),
    *aperture(8, 1.08, 1.92, "reflector", "north"),
    *aperture(8, 1.06, 1.52, "lens", "north"),
    box([7.18, 9.48, 4.65], [8.82, 9.91, 6.15], "cap"),
    box([7.43, 9.90, 4.89], [8.57, 10.03, 5.85], "rubber"),
    *[box([7.43 + i * .40, 9.63, 6.42], [7.65 + i * .40, 9.72, 6.70],
          "indicator") for i in range(3)],
    *[part for z in (7.45, 8.62, 9.79, 10.96, 12.13)
      for part in sleeve(8, z, z + .16, 1.89, "rubber")],
]
pack_model("field_flashlight_hand", {
    "alloy": "industrial_steel", "rubber": "rubber", "cap": "black_plastic", "reflector": "chrome",
    "lens": "screen", "indicator": "waterbucket_liminal:block/field_green",
}, hand_flashlight, compact_geometry=True)
for name, parts in (("camera", hand_camera), ("camera_lcd", lcd)):
    pack_model("field_" + name + "_hand", camera_textures, parts, compact_geometry=True)
    pack_model("field_" + name + "_left_hand", camera_textures, mirror_camera(parts), compact_geometry=True)

for name in ("flashlight_hand", "camera_hand", "camera_left_hand", "camera_lcd_hand", "camera_lcd_left_hand"):
    definition = {"model": {"type": "minecraft:model", "model": "waterbucket_liminal:item/field_" + name}}
    (ASSETS / "items" / ("field_" + name + ".json")).write_text(json.dumps(definition, indent=2) + "\n")

for powered in (False, True):
    model = "office_fixture_on" if powered else "office_fixture_off"
    pack_model(model, {"frame": "industrial_steel", "rim": "chrome",
                       ("powered_diffuser" if powered else "diffuser"): "light" if powered else "ivory_plastic"}, [
        box([.36, 15.67, .36], [15.64, 16, 15.64], "frame"),
        box([.54, 15.18, .54], [15.46, 15.68, 1.12], "rim"),
        box([.54, 15.18, 14.88], [15.46, 15.68, 15.46], "rim"),
        box([.54, 15.18, 1.12], [1.12, 15.68, 14.88], "rim"),
        box([14.88, 15.18, 1.12], [15.46, 15.68, 14.88], "rim"),
        box([1.12, 15.34, 1.12], [14.88, 15.66, 14.88], "powered_diffuser" if powered else "diffuser"),
    ], "block")
