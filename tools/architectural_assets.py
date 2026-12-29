#!/usr/bin/env python3
"""Regenerate the original Liminal material tiles and editable cuboid models.

Requires NumPy and Pillow. The checked-in assets are consumed directly by Gradle.
All model measurements are in sixteenths of a block, with north at z=0.
"""
import hashlib
import json
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/waterbucket_liminal"
NS = "waterbucket_liminal"
PALETTES = {
    "office_panel": ((161, 156, 133), "paint"),
    "drywall": ((182, 177, 153), "paint"),
    "plaster": ((160, 149, 128), "plaster"),
    "aged_wallpaper": ((145, 138, 101), "wallpaper"),
    "hotel_wallpaper": ((117, 102, 81), "damask"),
    "hotel_plaster": ((150, 121, 92), "plaster"),
    "painted_concrete": ((116, 127, 121), "paint"),
    "concrete": ((111, 113, 105), "concrete"),
    "ceramic_wall": ((131, 156, 151), "ceramic"),
    "damp_wall": ((129, 129, 112), "water"),
    "peeling_paint": ((129, 135, 120), "peel"),
    "void_panel": ((61, 60, 65), "plaster"),
    "industrial_steel": ((83, 88, 93), "metal"),
    "office_carpet": ((96, 101, 88), "carpet"),
    "hotel_carpet": ((103, 61, 58), "rug"),
    "stained_carpet": ((97, 95, 66), "stain"),
    "vinyl": ((101, 112, 100), "vinyl"),
    "linoleum": ((139, 145, 124), "vinyl"),
    "ceramic_floor": ((155, 151, 131), "ceramic"),
    "polished_concrete": ((112, 106, 92), "concrete"),
    "hardwood": ((122, 85, 57), "boards"),
    "rubber": ((76, 79, 76), "rubber"),
    "ceiling_tile": ((161, 159, 145), "acoustic"),
    "metal_grid": ((92, 104, 105), "grid"),
    "stained_ceiling": ((132, 123, 101), "ceiling_stain"),
    "plaster_ceiling": ((170, 164, 144), "plaster"),
    "concrete_ceiling": ((96, 105, 99), "concrete"),
    "trim": ((79, 73, 63), "wood"),
    "veneer": ((126, 88, 59), "wood"),
    "upholstery": ((79, 101, 95), "carpet"),
    "light": ((243, 226, 176), "diffuser"),
    "light_dim": ((153, 135, 96), "diffuser"),
    "cold_diffuser": ((191, 222, 223), "diffuser"),
    "emergency_diffuser": ((205, 99, 70), "diffuser"),
    "arrival": ((87, 106, 94), "rubber"),
    "departure": ((155, 108, 60), "marker"),
    "trunk": ((99, 74, 54), "wood"),
    "leaves": ((76, 89, 59), "plaster"),
    "black_plastic": ((55, 56, 53), "paint"),
    "ivory_plastic": ((158, 148, 119), "paint"),
    "chrome": ((141, 145, 139), "metal"),
    "glass": ((149, 178, 171), "glass"),
    "screen": ((43, 53, 50), "glass"),
    "paper": ((182, 174, 144), "paint"),
    "vinyl_red": ((118, 62, 55), "paint"),
    "sconce_shade": ((226, 204, 152), "carpet"),
    "linen": ((190, 181, 155), "carpet"),
    "bedspread": ((94, 70, 62), "damask"),
    "curtain": ((117, 91, 75), "pleat"),
    "mirror": ((123, 148, 150), "mirror"),
}


def dump(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def tile(name, base, style):
    n = 128
    y, x = np.mgrid[:n, :n] / n
    rng = np.random.default_rng(int.from_bytes(hashlib.sha256(name.encode()).digest()[:8], "little"))
    grain = rng.normal(0, 1, (n, n))
    def wave(a, b, phase=0):
        return np.sin(2 * np.pi * (a*x + b*y) + phase)
    def band(axis, count, width):
        d = np.abs((axis*count + .5) % 1 - .5)
        return np.maximum(0, 1 - d/width)
    broad = 2*wave(1, 2, 1) + 1.7*wave(3, -1, .5) + wave(5, 3, 2)
    stipple = wave(15, 11) * wave(27, -8, 2)
    value = broad*.65 + grain*.75
    match style:
        case "paint": value += 1.3*stipple + wave(1, 0)
        case "plaster": value += 2.9*stipple + 1.9*wave(8, -3)
        case "concrete": value += 2.1*broad + 3*stipple - 6*np.maximum(0, -grain-1.4)
        case "water" | "peel":
            drip = np.maximum(0, wave(5, 1, 1) + .6*wave(13, 0) + .3*wave(1, -2))
            islands = np.maximum(0, wave(2, 1) + wave(-3, 4, 1) + .35*stipple - .8)
            value += -2.6*drip + .55*broad if style == "water" else -5*islands - 2*(islands > .15)
        case "wallpaper": value += 2.9*wave(8, 0) + .65*wave(16, 2)
        case "damask":
            leaf = np.maximum(0, wave(4, 4) * wave(4, -4) + .28*wave(8, 0) - .23)
            value += 14*leaf + 2*wave(12, 0)
        case "carpet" | "stain" | "rug":
            # Contrast lives in the weave at close range. Avoid a large bright
            # patch in each meter of plain carpet, which reads as a checkerboard.
            value = .25*broad + .9*grain + 1.05*wave(43, 0) + 1.1*wave(0, 39) + .65*wave(43, 39)
            if style == "stain":
                boundary = np.sin(np.pi*x)**2 * np.sin(np.pi*y)**2
                value -= boundary * (6 + 2*np.maximum(0, broad))
            if style == "rug":
                value += 11*np.maximum(0, wave(4, 4)*wave(4, -4)) + 2*wave(12, 0)
        case "vinyl":
            value = .5*broad + 2.6*wave(12, 4)*wave(-18, 10) + 1.8*grain
        case "ceramic":
            grout = np.maximum(band(x, 4, .036), band(y, 4, .036))
            edge = np.maximum(band(x-.012, 4, .026), band(y-.012, 4, .026))
            value += -20*grout + 8*edge + 1.3*broad
        case "wood" | "boards":
            value += 4*np.sin(2*np.pi*(18*y + .2*wave(2, 0) + .08*wave(3, 1))) + 2*wave(30, 0)
            if style == "boards": value -= 17*band(y, 5, .042)
        case "acoustic" | "ceiling_stain" | "grid":
            edge = np.maximum(band(x, 2, .023), band(y, 2, .023))
            dots = band(x, 26, .19)*band(y, 26, .19)
            value -= 29*edge + 10*dots
            if style == "ceiling_stain":
                boundary = np.sin(np.pi*x)**2 * np.sin(np.pi*y)**2
                value -= boundary * (7 + 2*np.maximum(0, broad))
            if style == "grid": value -= 11*np.maximum(band(x, 4, .03), band(y, 4, .03))
        case "metal": value += 2.3*wave(0, 32) + 3*wave(0, 1)
        case "rubber": value += 9*band(x, 10, .29)*band(y, 10, .29)
        case "diffuser": value += 6*wave(16, 0)*wave(0, 16) + 4*wave(0, 2)
        case "glass": value += 7*wave(1, 1)
        case "mirror":
            value += 12*wave(1, 2) + 5*wave(3, 6) + 6*band((x+y)%1, 2, .10)
        case "pleat": value += 11*wave(7, 0) + 3*wave(14, 0)
        case "marker":
            value += 18*wave(4, 4) + 12*band(y, 2, .12)
    rgb = np.uint8(np.clip(np.array(base)[None,None,:] + value[:,:,None], 0, 255))
    return Image.fromarray(rgb, "RGB")


def box(bounds, material):
    return bounds, material


# Geometry is shared by the client model and the server collision file.
# Deliberately non-colliding dressing is tagged separately.
PROPS = {}
def prop(name, boxes, solid=True, particle="trim"):
    PROPS[name] = (boxes, solid, particle)


def B(x0,y0,z0,x1,y1,z1, material):
    return box((x0,y0,z0,x1,y1,z1), material)


for name, height in (("tread_one", 4), ("tread_two", 8), ("tread_three", 12)):
    prop(name, [B(0,0,0,16,height,16,"ceramic_floor")], particle="ceramic_floor")
prop("baseboard", [B(0,0,0,16,2,.7,"trim"), B(0,2,0,16,2.4,.5,"veneer")], False)
prop("baseboard_corner", [B(0,0,0,16,2,.7,"trim"), B(0,2,0,16,2.4,.5,"veneer"),
                          B(0,0,.7,.7,2,16,"trim"), B(0,2,.5,.5,2.4,16,"veneer")], False)
prop("crown", [B(0,14.6,0,16,16,1.15,"trim"), B(0,14.2,0,16,14.6,.65,"veneer")], False)
prop("jamb_left", [B(.04,0,6,1.6,16,10,"trim"), B(1.6,0,7,2,16,9,"chrome")])
prop("jamb_right", [B(14.4,0,6,15.96,16,10,"trim"), B(14,0,7,14.4,16,9,"chrome")])
prop("door_header", [B(0,0,6,16,3.9,10,"trim"), B(0,0.1,5.9,16,1,6,"chrome"),
                     B(0,3.9,6.2,16,16,9.8,"painted_concrete")])
prop("threshold", [B(0,0,0,16,15.9,16,"linoleum"), B(0,15.9,0,16,16,16,"linoleum"),
                   B(0,16,6,16,16.33,10,"chrome")])
door_slab = [B(0,0,0,16,16,1,"veneer"), B(1,0,1,2,16,1.3,"trim")]
prop("door_leaf", door_slab + [B(11,14.5,1,14,15.4,2,"chrome")], False)
prop("door_leaf_upper", door_slab, False)
prop("glass_partition", [B(.7,0,7.7,15.3,16,8.3,"clear_glass"), B(0,0,7,16,1,9,"chrome"),
                         B(0,15,7,16,16,9,"chrome"), B(0,0,7,1,16,9,"chrome"),
                         B(15,0,7,16,16,9,"chrome")], True, "glass")
prop("glass_highlight", [B(2,7,.05,14,14,.5,"glass"), B(1,6,0,15,7,1.2,"trim"),
                         B(1,14,0,15,15,1.2,"trim"), B(1,7,0,2,14,1,"trim"),
                         B(14,7,0,15,14,1,"trim")], False)
prop("wall_vent", [B(2,5,0,14,12,1,"black_plastic")] +
     [B(2.4,y,.85,13.6,y+.48,1.45,"chrome") for y in range(6,12)],False)
prop("outlet", [B(6,3,0,10,6,.65,"ivory_plastic"), B(7,3.65,.65,9,5.35,.8,"black_plastic")],False)
prop("light_switch", [B(6.7,5,0,9.3,9,.65,"ivory_plastic"), B(7.5,6.3,.6,8.5,7.7,1.2,"black_plastic")],False)
prop("column", [B(3,0,3,13,16,13,"painted_concrete"), B(2,0,2,14,1.25,14,"trim"),
                B(2,14.75,2,14,16,14,"chrome")])
prop("ceiling_vent", [B(1,14.7,1,15,16,15,"black_plastic")] +
     [B(1.3,14.05,z,14.7,14.7,z+.68,"chrome") for z in range(2,15,2)],False)
prop("pipe", [B(0,12.5,5.9,16,14.9,10.1,"industrial_steel"), B(0,11.9,6.6,16,15.5,9.4,"industrial_steel"),
              B(1,11.6,5.6,2.3,16,10.4,"chrome")],False)
prop("vertical_pipe", [B(.6,0,6.4,3,16,9.6,"industrial_steel"),
                       B(0,2,5.8,3.6,3.2,10.2,"chrome"), B(0,12,5.8,3.6,13.2,10.2,"chrome")],False)
prop("partition", [B(0,0,7,16,16,9,"painted_concrete"),
                     B(0,0,6.5,16,1.3,9.5,"chrome"), B(0,14.8,6.5,16,16,9.5,"trim")])
prop("conduit", [B(0,11,0,16,12.3,1.4,"chrome"),B(7,10.6,0,9,12.7,1.8,"industrial_steel")],False)
prop("leak_head", [B(0,0,.08,16,16,.08,"leak_head_decal")],False)
prop("leak_tail", [B(0,0,.08,16,16,.08,"leak_tail_decal")],False)
prop("wall_panel", [B(3,1,0,13,14,1,"industrial_steel"),B(3.5,1.5,1,12.5,13.5,1.4,"painted_concrete"),
                    B(10,6,1.4,11.25,8,2,"black_plastic"), B(13,11,0,16,12.3,1.4,"chrome")],False)
prop("clock", [B(5,5.6,0,11,14.8,.64,"black_plastic"),B(3.75,6.8,.02,12.25,13.6,.65,"black_plastic"),
               B(3.2,8,.04,12.8,12.4,.67,"black_plastic"),B(4.18,6.85,.68,11.85,13.48,.81,"paper"),
               B(7.77,9.7,.81,8.12,12.6,.95,"black_plastic"),B(5.8,9.61,.95,8.1,10.01,1.05,"black_plastic")],False)
prop("camera", [B(6,13,0,10,16,1.2,"industrial_steel"), B(7,12,1,9,14,5,"black_plastic"),
                B(5.5,11,4,10.5,14,10,"ivory_plastic"),B(6.4,11.5,10,9.6,13.5,10.6,"screen")],False)
prop("extinguisher", [B(6.1,1.6,1,10,10,4.3,"vinyl_red"),B(6.6,1.4,.6,9.5,9.5,4.6,"vinyl_red"),
                      B(7.4,10,2,8.8,12,3.3,"chrome"),B(6.8,11.6,1.4,10.2,12.4,4,"black_plastic"),
                      B(8.9,5,1,10.45,6.8,4.4,"paper")],False)
prop("exit_sign", [B(2,11,0,14,15.8,1.8,"black_plastic"),
                   B(2.5,11.45,1.8,13.5,15.35,1.95,"exit_face")],False)
for prop_name, texture in (("reception_sign","reception_face"), ("service_sign","service_face"),
                           ("suite_sign","suite_face")):
    prop(prop_name, [B(1.1,8.5,0,14.9,13.9,.65,"trim"),
                     B(1.5,8.9,.65,14.5,13.5,.88,texture)],False)

def fixture(material, exposed=False):
    boxes = [B(1,15.2,3,15,16,13,"industrial_steel"), B(1,14.6,3,15,15.2,4,"chrome"),
             B(1,14.6,12,15,15.2,13,"chrome"), B(1,14.55,4,2,15.2,12,"trim"),
             B(14,14.55,4,15,15.2,12,"trim")]
    if exposed:
        boxes += [B(2,14.3,z,14,15.15,z+1.15,material) for z in (5,10)]
    else:
        boxes += [B(2,14.85,4,14,15.25,12,material)]
    if material != "flicker":
        halo = "cold_halo" if material == "cold_diffuser" else "warm_halo"
        boxes.append(B(-.8,14.25,.6,16.8,14.25,15.4,halo))
    return boxes

prop("fluorescent", fixture("light"),False)
prop("fluorescent_cold", fixture("cold_diffuser", True),False)
prop("fluorescent_fault", fixture("flicker", True),False)
prop("hotel_sconce", [B(5,8,0,11,13,.65,"chrome"), B(7,8,.6,9,9,4,"trim"),
                       B(4.5,9,2,11.5,14,6,"sconce_shade"), B(4.2,13.8,1.9,11.8,14.2,6.1,"veneer")],False)
prop("emergency_light", [B(3.5,9,0,12.5,14,2,"industrial_steel"),
                          B(4,9.5,2,12,13.5,3.25,"emergency_diffuser")],False)
prop("industrial_fixture", [B(1,14,2,15,16,14,"industrial_steel"),
                             B(2,12.9,3,14,14,13,"cold_diffuser")] +
     [B(2,12.5,z,14,13,z+.32,"black_plastic") for z in range(4,14,2)],False)
prop("empty_ceiling_grid", [B(0,15,0,16,15.4,1,"chrome"),B(0,15,15,16,15.4,16,"chrome"),
                            B(0,15,1,1,15.4,15,"chrome"),B(15,15,1,16,15.4,15,"chrome")],False)

# Office workstations
def desk(screen=False):
    boxes = [B(.4,11.7,1,15.6,13,14.5,"veneer"),B(.4,10.9,13.5,15.6,11.7,14.5,"trim"),
             B(1.1,0,1.6,2.25,11.7,3.2,"chrome"),B(1.1,0,12.3,2.25,11.7,13.7,"chrome"),
             B(11,1,2,15,11.8,13.7,"industrial_steel")]
    for y in (2,5,8):
        boxes += [B(11.2,y,13.7,14.8,y+2.7,14,"painted_concrete"),B(12.1,y+1.3,14,14,y+1.75,14.45,"black_plastic")]
    if screen:
        boxes += [B(5.7,13,3,12.6,13.4,7.5,"black_plastic"),
                  B(7.9,13.4,4.7,10.1,14.8,6.4,"ivory_plastic"),
                  B(5.75,15.1,1.85,12.8,20.7,6.75,"ivory_plastic"),
                  B(5.15,14.8,4.1,13.2,20.95,7.8,"ivory_plastic"),
                  B(5.65,15.35,7.8,12.7,20.4,8,"black_plastic"),
                  B(6.25,15.85,8,12.1,19.9,8.16,"screen"),
                  B(11.9,15.12,7.8,12.7,15.35,8.1,"cold_diffuser"),
                  B(5.6,13,9.1,11.8,13.42,11.6,"ivory_plastic"),
                  B(6,13.42,9.3,11.4,13.49,11.25,"black_plastic"),
                  B(13,13,8.7,14.4,13.55,11.4,"black_plastic")]
    return boxes
prop("desk", desk())
prop("desk_terminal", desk(True))
prop("desk_papers", desk() + [B(5,13,6,10.5,13.16,11,"paper"),
                             B(6,13.16,6.6,11.25,13.28,11.4,"paper"),
                             B(11.1,13,4.3,14.15,13.42,7.23,"trim"),
                             B(11.38,13.42,4.6,13.9,13.55,7,"paper")])
prop("meeting_table", [B(0,10.95,2.05,16,12.2,13.95,"veneer"),
                       B(0,10.55,2.22,16,10.95,13.78,"trim"),
                       B(4.6,.75,7.25,6.25,10.55,8.75,"chrome"),
                       B(4.1,0,3.6,6.85,.82,12.4,"black_plastic")])

prop("crt", [B(3,0,4,13,1.1,12,"black_plastic"),B(5,1.1,5,11,2.5,10.5,"ivory_plastic"),
             B(2.5,2.5,2.3,13.4,12,12.9,"ivory_plastic"),B(3.2,3.4,12.9,12.7,11.2,13.35,"black_plastic"),
             B(3.8,3.9,13.35,12.1,10.7,13.55,"screen"),B(4,12,3,12,12.25,12,"chrome")])
prop("office_chair", [B(3,6.7,3,13,8.4,12.4,"upholstery"),
                      B(5,8.4,11.7,11.8,15.5,13.6,"upholstery"),B(7.5,1.5,7,8.7,6.7,8.6,"chrome"),
                      B(2,1,7,14,2,8.7,"black_plastic"),B(7.1,1,2.6,8.8,2,12.7,"black_plastic"),
                      B(1.8,0,6.4,3.8,1.5,9.2,"chrome"),B(12.2,0,6.4,14.2,1.5,9.2,"chrome"),
                      B(6.8,0,2.2,9.2,1.5,4.2,"black_plastic"),B(6.8,0,11.4,9.2,1.5,13.4,"black_plastic"),
                      B(2.2,8.3,7.7,3.4,10.5,9,"chrome"),B(12.7,8.3,7.7,13.9,10.5,9,"chrome"),
                      B(1.7,10.3,5.7,3.8,11.3,11.5,"black_plastic"),B(12.2,10.3,5.7,14.3,11.3,11.5,"black_plastic")])
prop("filing_cabinet", [B(3,0,1,13,16,14,"industrial_steel")] +
     [b for y in (2,6.4,10.8) for b in (B(3.5,y,14,12.5,y+3.9,14.35,"painted_concrete"),
                                       B(6,y+2.5,14.35,10,y+3,15,"chrome"),
                                       B(5,y+1,14.35,7,y+2,14.51,"paper"))])
prop("cubicle", [B(0,0,7,16,1.3,9,"chrome"),B(.3,1.3,7.2,15.7,16,8.8,"upholstery"),
                  B(0,0,7,1,16,9,"chrome"),B(15,0,7,16,16,9,"chrome")])
prop("reception", [B(0,0,1,16,13,5,"veneer"),B(0,12.8,0,16,15.2,8,"polished_concrete"),
                    B(0,0,4.8,16,1.35,5.6,"trim"),B(0,8,5,16,8.7,12,"veneer")])
prop("wastebasket", [B(5,0,5,11,1,11,"chrome"),B(4.5,1,4.5,5.1,7,11.5,"black_plastic"),
                     B(10.9,1,4.5,11.5,7,11.5,"black_plastic"),B(5.1,1,4.5,10.9,7,5.1,"black_plastic"),
                     B(5.1,1,10.9,10.9,7,11.5,"black_plastic")])
prop("shelf", [B(2,0,2,3,16,13,"chrome"),B(13,0,2,14,16,13,"chrome")] +
     [B(2,y,2,14,y+.8,13,"veneer") for y in (1,7.5,15.2)] +
     [B(6,2,4,11.5,6.85,10,"paper"),B(4,8.4,4,9,12.3,11.5,"trim")])
prop("copier", [B(4,0,4,12,1,14,"black_plastic"), B(2,1,2,14,10.5,14,"ivory_plastic"),
                B(3,8,14,13,9.3,15,"black_plastic"),B(1.6,10.5,2.3,14.4,14,13.3,"ivory_plastic"),
                B(4,13.9,4,12,14.4,10,"black_plastic"),B(5,14.4,4.6,11,14.6,9.6,"glass"),
                B(9,14,11,12.6,14.45,12.7,"screen")])

# Hotel silhouettes and maintenance fixtures
prop("lounge_chair", [B(2,1.5,2,14,6.5,13.8,"veneer"),B(3.4,5,2.5,12.6,7.8,12,"upholstery"),
                       B(2.25,6,11.2,13.7,14.2,14.2,"upholstery"),B(1.9,6,3,3.7,9,12,"upholstery"),
                       B(12.3,6,3,14.1,9,12,"upholstery")] +
     [B(x,0,z,x+1.3,1.8,z+1.3,"trim") for x in (2.4,12.3) for z in (2.4,12.1)])
prop("sofa_middle", [B(0,1.2,1.8,16,6.1,14,"veneer"), B(.35,5.6,2.3,15.65,7.4,12,"upholstery"),
                      B(.35,6.8,11.5,15.65,13,14.2,"upholstery"), B(1,0,2,2.5,1.4,3.5,"trim"),
                      B(13.5,0,12,15,1.4,13.5,"trim")])
prop("sofa_end", [B(0,1.2,1.8,16,6.2,14,"veneer"),B(2.4,5.7,2.3,15.85,7.45,12,"upholstery"),
                  B(2.4,6.8,11.5,16,13,14.2,"upholstery"),B(.25,5.8,1.8,2.6,10.2,14,"upholstery"),
                  B(1.4,0,2,2.7,1.4,3.5,"trim"),B(13.4,0,12,14.9,1.4,13.5,"trim")])
prop("sofa_end_right", [
    B(16 - b[3], b[1], b[2], 16 - b[0], b[4], b[5], material)
    for b,material in PROPS["sofa_end"][0]
])
prop("bed_head", [B(.8,0,.9,15.2,1.5,2.4,"trim"),B(.8,0,.25,15.2,15.5,1.9,"veneer"),
                  B(1.2,2.3,2,14.8,4.5,16,"trim"),B(1.2,4.5,2,14.8,7.3,16,"linen"),
                  B(2.2,7.3,2.65,7.3,8.7,7.35,"linen"), B(8.25,7.3,2.65,13.65,8.7,7.35,"linen"),
                  B(1.13,7.29,9.25,14.85,7.8,16,"bedspread")])
prop("bed_foot", [B(1.2,2.3,0,14.8,4.5,15.15,"trim"),B(1.2,4.5,0,14.8,7.3,14.9,"linen"),
                  B(1.13,7.29,0,14.85,7.8,14.9,"bedspread"),B(1.15,4.2,14.82,14.85,7.7,15.2,"bedspread"),
                  B(1.6,0,13.3,3.05,2.45,14.45,"veneer"),B(12.7,0,13.3,14.1,2.45,14.45,"veneer")])
prop("dresser", [B(1,1,1,15,10.5,13.5,"veneer"),B(.6,10.5,.5,15.4,11.45,14.5,"polished_concrete"),
                 B(1,0,1,15,1,13.4,"trim")] +
     [b for height in (2,4.85,7.7) for b in (B(1.8,height,13.5,14.2,height+2.45,14,"veneer"),
                                            B(6,height+1,14,10,height+1.45,14.55,"chrome"))])
prop("mirror", [B(2.25,3.5,0,13.75,16,.45,"chrome"),B(2.8,4.05,.45,13.2,15.5,.65,"mirror")],False)
prop("curtain", [B(1,15.2,.2,15,15.8,1.1,"chrome"),
                 B(1,.2,.4,5.8,15.3,1.3,"curtain"), B(10,.2,.4,14.8,15.3,1.3,"curtain")] +
     [B(x,0,.5,x+.8,15.3,.8+depth,"curtain") for x,depth in
      ((1,1.4),(2,2.25),(3,1.6),(4,2.35),(5,1.7),(10,1.6),(11,2.35),(12,1.5),(13,2.1),(14,1.45))],False)
prop("luggage_cart", [B(.4,2,2,15.4,3.2,14,"veneer"),B(1.2,3,2,2.1,16,3,"chrome"),
                      B(14,3,2,15,16,3,"chrome"),B(1.35,15.5,2,14.6,16.25,2.8,"chrome"),
                      B(4,3.2,4,11,10.25,10.45,"trim"), B(5.5,10.25,6,9.5,10.9,6.8,"chrome")] +
     [B(x,0,z,x+2.2,2,z+2.1,"black_plastic") for x in (1.5,12.1) for z in (2.5,11.2)])
prop("side_table", [B(3,7.6,3,13,8.7,13,"veneer"),B(3.5,5.5,3.5,12.5,7.6,12.5,"trim"),
                    B(4,6,12.5,12,7.5,13,"veneer"),B(7.3,6.7,13,8.7,7.05,13.35,"chrome")] +
     [B(x,0,z,x+.8,7.6,z+.8,"trim") for x in (3.8,11.4) for z in (3.8,11.4)])
prop("lamp_stand", [B(4,0,4,12,.65,12,"veneer"),B(6.7,.65,6.7,9.3,1.15,9.3,"chrome"),
                    B(7.45,1.15,7.45,8.55,16,8.55,"trim")])
prop("lamp_shade", [B(7.45,0,7.45,8.55,3,8.55,"trim"),B(3.5,2,3.5,12.5,7,12.5,"sconce_shade"),
                    B(4.1,7,4.1,11.9,8.5,11.9,"sconce_shade"),B(3.5,1.8,3.5,12.5,2,12.5,"trim")],False)
prop("street_pole", [B(5.8,0,5.8,10.2,1.3,10.2,"concrete"), B(7,0,7,9,16,9,"industrial_steel")])
prop("street_head", [B(7,0,7,9,13,9,"industrial_steel"), B(6.9,11,1,9.1,13,9,"industrial_steel"),
                     B(5.9,10,0,10.1,12,4.5,"chrome"),B(6.3,9.7,.6,9.7,10,4,"light")],False)
prop("water_cooler", [B(3.7,0,3.3,12.3,10.9,12,"ivory_plastic"),
                      B(3.4,9.6,3,12.6,10.85,12.3,"painted_concrete"),
                      B(5,5.9,12,11,8.8,12.24,"black_plastic"),
                      B(5.4,5.3,11.8,10.6,6.1,13,"chrome"),
                      B(6.4,8.3,12.18,7.15,9.2,13.35,"chrome"),
                      B(8.9,8.3,12.18,9.6,9.2,13.35,"chrome"),
                      B(5.65,10.85,5.05,10.35,11.8,10.15,"chrome"),
                      B(5.45,11.8,4.85,10.55,14.7,10.6,"clear_glass"),
                      B(4.92,12.11,5.54,11.05,14.81,9.72,"clear_glass"),
                      B(5.86,14.7,5.31,10.14,15.31,10.14,"clear_glass"),
                      B(6.37,15.31,6,9.6,15.77,9.5,"clear_glass"),
                      B(6.02,13.32,10.57,10,13.95,10.72,"paper")])
prop("cleaning_cart", [B(1,2.1,2,15,3.5,14,"industrial_steel"),B(2,3.5,3,8,10,11,"vinyl_red"),
                       B(8,3.5,4,14,8,12,"paper"),B(1.4,3.5,12,2.6,13.2,13.3,"chrome"),
                       B(1,12,12,10,13,13.3,"black_plastic")] +
     [B(x,0,z,x+2.6,2.25,z+2.5,"black_plastic") for x in (2,11) for z in (2.1,11)])


def bake_prop(name, boxes, particle):
    # Remap each cuboid face to a face-size rectangle in texture pixels. A full meter
    # uses one tile. Narrow edges use a small portion of the same material.
    elements = []
    for bounds, material in boxes:
        x0,y0,z0,x1,y1,z1 = bounds
        dims = {"north":(x1-x0,y1-y0),"south":(x1-x0,y1-y0),"east":(z1-z0,y1-y0),
                "west":(z1-z0,y1-y0),"up":(x1-x0,z1-z0),"down":(x1-x0,z1-z0)}
        faces = {}
        for side, (width, height) in dims.items():
            if material.endswith("_halo") and side != "down":
                continue
            if material.endswith("_decal") and side != "south":
                continue
            uv = [0,0,16,16] if material.endswith(("_face","_halo","_decal")) else [0,0,width,height]
            faces[side] = {"texture":"#" + material, "uv":uv}
        element = {"from":[x0,y0,z0],"to":[x1,y1,z1],"faces":faces}
        emission = {"light":15, "light_dim":8, "cold_diffuser":13, "flicker":11,
                    "emergency_diffuser":10, "exit_face":10, "sconce_shade":7,
                    "cold_halo":13, "warm_halo":13}.get(material)
        if emission:
            element["light_emission"] = emission
            element["shade"] = False
        elements.append(element)
    textures = {m:f"{NS}:block/{m}" for m in sorted({mat for _,mat in boxes})}
    textures["particle"] = f"{NS}:block/{particle}"
    return {"ambientocclusion":True,"textures":textures,"elements":elements}


def glyph_patterns():
    return {
        "0": "01110 10001 10011 10101 11001 10001 01110",
        "1": "00100 01100 00100 00100 00100 00100 01110",
        "2": "01110 10001 00001 00110 01000 10000 11111",
        "3": "11110 00001 00001 01110 00001 00001 11110",
        "4": "00010 00110 01010 10010 11111 00010 00010",
        "5": "11111 10000 10000 11110 00001 00001 11110",
        "6": "01110 10000 10000 11110 10001 10001 01110",
        "7": "11111 00001 00010 00100 01000 01000 01000",
        "8": "01110 10001 10001 01110 10001 10001 01110",
        "9": "01110 10001 10001 01111 00001 00001 01110",
        "A": "01110 10001 10001 11111 10001 10001 10001",
        "B": "11110 10001 10001 11110 10001 10001 11110",
        "C": "01111 10000 10000 10000 10000 10000 01111",
        "D": "11110 10001 10001 10001 10001 10001 11110",
        "E": "11111 10000 10000 11110 10000 10000 11111",
        "G": "01111 10000 10000 10011 10001 10001 01111",
        "H": "10001 10001 10001 11111 10001 10001 10001",
        "I": "01110 00100 00100 00100 00100 00100 01110",
        "J": "00111 00010 00010 00010 00010 10010 01100",
        "L": "10000 10000 10000 10000 10000 10000 11111",
        "N": "10001 11001 11001 10101 10011 10011 10001",
        "O": "01110 10001 10001 10001 10001 10001 01110",
        "P": "11110 10001 10001 11110 10000 10000 10000",
        "R": "11110 10001 10001 11110 10100 10010 10001",
        "S": "01111 10000 10000 01110 00001 00001 11110",
        "T": "11111 00100 00100 00100 00100 00100 00100",
        "U": "10001 10001 10001 10001 10001 10001 01110",
        "V": "10001 10001 10001 10001 10001 01010 00100",
        "W": "10001 10001 10001 10101 10101 10101 01010",
    }


def field_font():
    glyphs = glyph_patterns()
    atlas = Image.new("RGBA", (8*len(glyphs),8))
    for index, pattern in enumerate(glyphs.values()):
        for y, line in enumerate(pattern.split()):
            for x, value in enumerate(line):
                if value == "1":
                    atlas.putpixel((index*8+x,y), (255,255,255,255))
    (ROOT/"textures/font").mkdir(parents=True, exist_ok=True)
    atlas.save(ROOT/"textures/font/field.png", optimize=True)
    dump(ROOT/"font/field.json", {"providers":[
        {"type":"space","advances":{" ":4}},
        {"type":"bitmap","file":f"{NS}:font/field.png","ascent":7,"height":8,"chars":["".join(glyphs)]}
    ]})


def label_texture(text, background, foreground):
    image = Image.new("RGB", (128, 48), background)
    glyphs = glyph_patterns()
    scale = 2
    pitch = (5+1) * scale
    left = (128 - pitch*len(text) + scale) // 2
    for index, char in enumerate(text):
        if char == " ":
            continue
        for y, row in enumerate(glyphs[char].split()):
            for x, value in enumerate(row):
                if value == "1":
                    start_x = left + index*pitch + scale*x
                    start_y = 15 + scale*y
                    image.paste(foreground, (start_x,start_y,start_x+scale,start_y+scale))
    return image


def glow_tile(rgb):
    y, x = np.mgrid[:64,:64] / 63.0
    horizontal = np.clip(1 - np.abs(x-.5)*2, 0, 1)**1.8
    vertical = np.clip(1 - np.abs(y-.5)*2, 0, 1)**2.6
    alpha = np.uint8(38 * horizontal * vertical)
    image = Image.new("RGBA", (64,64), (*rgb, 0))
    image.putalpha(Image.fromarray(alpha))
    return image

def write_leak(texture_dir):
    # A two-meter stain split into matching sections. All four outer edges
    # feather to transparent so the stain can cross panel courses.
    y, x = np.mgrid[:256,:128]
    y = y / 255.0
    x = x / 127.0
    alpha = np.zeros((256,128))
    rng = np.random.default_rng(517)
    for center in (.24,.31,.355,.44,.52,.565,.67,.71):
        width = rng.uniform(.025,.065)
        reach = rng.uniform(.33,.97)
        drift = .016*np.sin(12*y + rng.uniform(0, 2*np.pi))
        lateral = np.exp(-((x-center-drift)/width)**2)
        vertical = np.clip(1-(y/reach)**1.3,0,1)
        alpha += rng.uniform(24,58)*lateral*vertical
    edge = np.sin(np.pi*x)**2 * np.minimum(1, np.minimum(y*28, (1-y)*18))
    alpha = np.uint8(np.clip(alpha*edge,0,120))
    image = Image.new("RGBA",(128,256),(68,72,50,0))
    image.putalpha(Image.fromarray(alpha))
    image.crop((0,0,128,128)).save(texture_dir/"leak_head_decal.png", optimize=True)
    image.crop((0,128,128,256)).save(texture_dir/"leak_tail_decal.png", optimize=True)


def vignette_texture():
    y, x = (np.mgrid[:128,:128] / 127.0 - .5) * 2
    radius = np.sqrt(.56*x*x + .48*y*y)
    alpha = np.uint8(255 * np.clip((radius-.47)/.55,0,1)**2)
    image = Image.new("RGBA",(128,128),(0,0,0,0))
    image.putalpha(Image.fromarray(alpha))
    path = ROOT/"textures/gui"
    path.mkdir(parents=True, exist_ok=True)
    image.save(path/"vignette.png", optimize=True)


def main():
    texture_dir = ROOT / "textures/block"
    texture_dir.mkdir(parents=True, exist_ok=True)
    for name, (base, style) in PALETTES.items():
        tile(name, base, style).save(texture_dir / (name + ".png"), optimize=True)
        dump(ROOT/f"models/block/{name}.json", {"parent":"minecraft:block/cube_all","textures":{"all":f"{NS}:block/{name}"}})
        dump(ROOT/f"blockstates/{name}.json", {"variants":{"":{"model":f"{NS}:block/{name}"}}})
    glass = tile("clear_glass", (120,150,143), "glass").convert("RGBA")
    glass.putalpha(85)
    glass.save(texture_dir/"clear_glass.png", optimize=True)
    field_font()
    write_leak(texture_dir)
    vignette_texture()
    for name, text, background, foreground in (
        ("reception_face", "RECEPTION", (58,75,66), (220,214,181)),
        ("service_face", "SERVICE", (66,64,53), (233,214,165)),
        ("suite_face", "214", (91,68,47), (226,204,154)),
    ):
        label_texture(text, background, foreground).save(texture_dir/(name + ".png"), optimize=True)
    glow_tile((214,228,201)).save(texture_dir/"warm_halo.png", optimize=True)
    glow_tile((191,219,216)).save(texture_dir/"cold_halo.png", optimize=True)
    # A small original EXIT stencil using a fixed letter matrix. Its texture uses
    # full UVs on the face irrespective of the panel's physical aspect ratio.
    glyphs = {"E":("111","100","110","100","111"),"X":("101","101","010","101","101"),
              "I":("111","010","010","010","111"),"T":("111","010","010","010","010")}
    sign = Image.new("RGB", (64, 32), (52,83,61))
    for i, letter in enumerate("EXIT"):
        for y, row in enumerate(glyphs[letter]):
            for x, pixel in enumerate(row):
                if pixel == "1":
                    for yy in range(3):
                        for xx in range(3):
                            sign.putpixel((8+i*13+x*3+xx,7+y*3+yy),(217,233,204))
    sign.save(texture_dir/"exit_face.png", optimize=True)
    flicker = Image.new("RGB",(128,384))
    for i, color in enumerate(((180,204,175),(100,112,100),(210,226,194))):
        flicker.paste(tile("flicker", color, "diffuser"),(0,i*128))
    flicker.save(texture_dir/"flicker.png", optimize=True)
    dump(texture_dir/"flicker.png.mcmeta", {"animation":{"frames":[{"index":0,"time":85},{"index":1,"time":3},
                                                                    {"index":2,"time":4},{"index":0,"time":36},
                                                                    {"index":1,"time":2}]}})
    geometry = {}
    for name, (boxes, solid, particle) in PROPS.items():
        model = bake_prop(name, boxes, particle)
        if name == "exit_sign":
            model["elements"][-1]["faces"]["south"]["uv"] = [0,0,16,16]
        dump(ROOT/f"models/block/{name}.json", model)
        variants = {}
        if name == "fluorescent_fault":
            powered = [(bounds, "cold_diffuser" if material == "flicker" else material) for bounds, material in boxes]
            dump(ROOT/f"models/block/{name}_surge.json", bake_prop(name, powered, particle))
        for facing, degrees in (("north",0),("east",90),("south",180),("west",270)):
            variant = {"model":f"{NS}:block/{name}"}
            if degrees:
                variant["y"] = degrees
            if name == "fluorescent_fault":
                variants[f"facing={facing},lit=false"] = variant
                variants[f"facing={facing},lit=true"] = {**variant, "model":f"{NS}:block/{name}_surge"}
            else:
                variants["facing="+facing] = variant
        dump(ROOT/f"blockstates/{name}.json", {"variants":variants})
        collision = [list(coords) for coords, mat in boxes if not mat.endswith(("_halo","_decal"))]
        if name == "threshold":
            # Keep the chrome strip as a surface finish. The walking plane is flush.
            collision = [[0, 0, 0, 16, 16, 16]]
        geometry[name] = {"solid":solid,"boxes":collision}
    dump(ROOT/"geometry.json", geometry)

if __name__ == "__main__":
    main()
