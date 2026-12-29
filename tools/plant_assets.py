#!/usr/bin/env python3
"""Write the Meridian plant models, material tiles and matching server proxies.

Run with Python 3, Pillow and DejaVu Sans. Coordinates are sixteenths of a metre.
The front faces north. Cable ports are at y=14, centered on each horizontal face.
Panel inputs and drops align on x=z=8 except the breaker's paired live terminals.
"""
import json
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/waterbucket_liminal"
NS = "waterbucket_liminal:block/plant_"
FACES = ("north", "east", "south", "west", "up", "down")
PARTS = []
INK = (32, 40, 39)
BONE = (230, 221, 193)
RED = (143, 46, 31)
OCHRE = (211, 153, 48)
PALETTE = dict(glass=(153, 169, 171), graphite=(43, 46, 45), seal=(27, 31, 30), nickel=(167, 169, 157),
               steel=(99, 110, 110), enamel=(144, 151, 136), ivory=BONE, ochre=OCHRE,
               walnut=(119, 79, 55), copper=(171, 90, 52), burgundy=RED, conduit=(74, 91, 88), soot=(53, 40, 30))


def texture(name, image):
    """Subtle horizontal tool marks, fine pitting and edge wear, seeded per material."""
    rng = random.Random(name)
    pixels = image.load()
    w, h = image.size
    for y in range(h):
        line = rng.uniform(-4, 4)
        for x in range(w):
            value = int(line + rng.gauss(0, 3) + (12 if min(x, y) == 0 else 0)
                        - (15 if min(w - 1 - x, h - 1 - y) == 0 else 0))
            pixels[x, y] = tuple(min(255, max(0, c + value)) for c in pixels[x, y])
    image.save(ROOT / "textures/block" / f"plant_{name}.png")


def label(name, width, height, rows, base=BONE, ink=INK):
    # Rasterize at the plate aspect ratio before packing into a square atlas sprite.
    image = Image.new("RGB", (width, height), base)
    draw = ImageDraw.Draw(image)
    for size, y, text in rows:
        font = ImageFont.truetype("DejaVuSans-Bold.ttf", size)
        assert draw.textlength(text, font=font) <= width - 6, text
        draw.text((width / 2 + 1, y + 2), text, font=font, anchor="mm", fill=(151, 150, 131))
        draw.text((width / 2, y), text, font=font, anchor="mm", fill=ink)
    texture(name, image.resize((256, 256), Image.Resampling.LANCZOS))


def dial(active):
    image = Image.new("RGB", (256, 256), BONE)
    draw = ImageDraw.Draw(image)
    def point(i, r):
        a = math.radians(218 + 104 * i / 30)
        return 128 + math.cos(a) * r, 204 + math.sin(a) * r
    for i in range(31):
        draw.line((point(i, 114), point(i, 129 if i % 6 == 0 else 124)), INK, 3)
        if i in (0, 6, 12, 18, 24, 30):
            draw.text(point(i, 143), str(i), fill=INK, anchor="mm",
                      font=ImageFont.truetype("DejaVuSans-Bold.ttf", 19))
    for i in range(22, 26):
        draw.line((point(i, 109), point(i + 1, 109)), (46, 101, 79), 6)
    draw.text((128, 25), "F  /  DC", font=ImageFont.truetype("DejaVuSansMono-Bold.ttf", 17),
              fill=INK, anchor="mm")
    draw.text((128, 139), "V", font=ImageFont.truetype("DejaVuSans-Bold.ttf", 30), fill=INK, anchor="mm")
    draw.line((point(0, 0), point(24 if active else 0, 134)), RED, 6)
    draw.ellipse((113, 189, 143, 219), fill=INK)
    texture("dial_live" if active else "dial_zero", image)


class Model:
    def __init__(self):
        self.boxes = []
        self.elements = []
        self.materials = {"particle": NS + "steel"}

    def box(self, mat, bounds, front=None, solid=False):
        x, y, z, u, v, w = bounds
        assert 0 <= x < u <= 16 and 0 <= y < v <= 16 and 0 <= z < w <= 16, bounds
        faces = {}
        for direction in FACES:
            slot = front if front and direction == "north" else mat
            self.materials[slot] = NS + slot
            faces[direction] = {"texture": "#" + slot, "uv": [0, 0, 16, 16]}
        self.elements.append({"from": [x, y, z], "to": [u, v, w], "faces": faces})
        if solid:
            self.boxes.append(bounds)

    def write(self, name, control=False):
        filename = "plant_" + name + ".json"
        model = dict(ambientocclusion=False, textures=self.materials, elements=self.elements)
        states = {"variants": {"facing=" + face: {"model": NS + name, "y": 90 * turn}
                               for turn, face in enumerate(FACES[:4])}}
        for path, obj in (("models/block", model), ("blockstates", states)):
            (ROOT / path / filename).write_text(json.dumps(obj, separators=(",", ":")) + "\n")
        assert self.boxes and all((ROOT / "textures/block" / (s.split("/")[-1] + ".png")).exists()
                                  for s in self.materials.values())
        PARTS.append(dict(id=name, control=control, boxes=self.boxes))

    def pipe(self, axis, start, end, a, b, radius=.58, mat="conduit"):
        low, high = [a - radius, b - radius], [a + radius, b + radius]
        low.insert(axis, start)
        high.insert(axis, end)
        self.box(mat, [round(c, 4) for c in low + high], solid=True)

    def lead(self, x):
        self.pipe(1, 13.6, 16, x, 8)
        self.pipe(2, 7.42, 14.9, x, 13.6)
        self.pipe(1, 12.45, 13.6, x, 14.6)
        self.pipe(1, 12.4, 13.05, x, 14.6, .84, "steel")
        self.pipe(2, 10.25, 10.68, x, 13.6, .66, "ochre")

    def bolts(self, xs, ys, z):
        for x in xs:
            for y in ys:
                self.box("nickel", (x-.15, y-.15, z-.05, x+.15, y+.15, z))
                self.box("graphite", (x-.10, y-.025, z-.06, x+.1, y+.025, z-.05))

    def plate(self, name, x, y, z, width, height):
        self.box("steel", (x-width/2, y-height/2, z-.06, x+width/2, y+height/2, z), front=name)

    def chassis(self, title, double=False):
        for x in ([5.6, 10.4] if double else [8]):
            self.lead(x)
        self.box("steel", (3.95, 3.55, 15.4, 12.05, 12.45, 16), solid=True)
        self.box("graphite", (4.06, 3.66, 14, 11.94, 12.34, 15.4), solid=True)
        self.box("enamel", (4.14, 3.74, 13.83, 11.86, 12.26, 14), solid=True)
        self.bolts([4.57, 11.43], [4.19, 11.80], 13.83)
        self.plate(title, 8, 11.12, 13.83, 5.85, 1.26)
        self.box("steel", (4.3, 10.06, 13.79, 11.7, 10.12, 13.83))


def instruments():
    for active in (False, True):
        m = Model()
        m.chassis("breaker_label", True)
        m.box("seal", (6.46, 5.34, 13.18, 9.54, 9.44, 13.84), solid=True)
        m.box("steel", (6.68, 5.54, 13.13, 9.32, 9.24, 13.18))
        m.box("graphite", (7.34, 5.7, 13.01, 8.66, 9.09, 13.13))
        m.plate("marks", 10.34, 7.41, 13.83, .94, 3.58)
        m.box("nickel", (7.47, 7.13 if active else 6.36, 12.62, 8.53,
                         8.48 if active else 7.66, 13.03))
        y = 8.51 if active else 6.30
        m.box("graphite", (6.8, y-.57, 12.10, 9.2, y+.57, 12.75), solid=True)
        m.box("ochre", (6.92, y-.12, 12.06, 9.08, y+.12, 12.10))
        m.plate("current", 8, 4.62, 13.83, 3.45, .76)
        m.write("breaker_on" if active else "breaker_off", True)
        m = Model()
        m.chassis("meter_label")
        m.box("graphite", (5.26, 4.52, 13.24, 10.74, 9.86, 13.84), solid=True)
        m.plate("dial_live" if active else "dial_zero", 8, 7.19, 13.24, 5.02, 4.92)
        m.write("meter_live" if active else "meter_zero")
    for status in ("empty", "charged", "dead"):
        m = Model()
        m.chassis("socket_label")
        m.box("seal", (6.77, 5.38, 13.29, 9.23, 9.47, 13.85), solid=True)
        for x in [6.79, 8.91]:
            m.box("steel", (x, 5.38, 12.32, x+.30, 9.47, 13.3), solid=True)
        for y in [5.67, 8.92]:
            m.box("copper", (7.61, y, 12.74, 8.39, y+.27, 13.31))
        m.plate("polarity", 10.16, 7.46, 13.83, .81, 3.63)
        m.plate("cell_label", 8, 4.58, 13.83, 3.62, .72)
        if status != "empty":
            m.box("graphite", (7.36, 6.14, 12.2, 8.64, 8.63, 13.24), solid=True)
            m.box("nickel", (7.36, 6.14, 12.19, 8.64, 6.34, 13.25))
            m.box("ochre", (7.35, 8.18, 12.19, 8.65, 8.53, 13.25))
            m.box("nickel", (7.69, 8.63, 12.41, 8.31, 8.93, 13.03))
            m.plate("cell_stamp", 8, 7.28, 12.2, 1.14, .61)
        m.write("socket_" + status, True)
    for failed in (False, True):
        m = Model()
        m.chassis("transformer_label")
        m.box("steel", (4.83, 6.32, 13.14, 11.17, 9.7, 13.84), solid=True)
        for j in range(6):
            y = 6.64 + j*.51
            m.box("seal", (5.23, y, 13.08, 10.77, y+.23, 13.14))
        m.plate("spec", 8.9, 5.1, 13.83, 4.12, 1.43)
        m.box("soot" if failed else "steel", (5, 4.46, 13.33, 6.29, 5.74, 13.83))
        m.box("seal" if failed else "ochre", (5.18, 4.65, 13.25, 6.11, 5.55, 13.33))
        if failed:
            for i in range(4):
                m.box("soot", (5.17+i*.31, 5.64, 13.76, 5.41+i*.31, 6.38-i*.17, 13.84))
        m.write("source_fault" if failed else "source")
    m = Model()
    m.chassis("motor_label")
    m.box("graphite", (5.57, 5.88, 13.04, 10.43, 9.52, 13.83), solid=True)
    for i in range(9):
        x = 6.41 + i*.36
        m.box("copper", (x, 6.11, 12.78, x+.30, 9.29, 13.04))
    m.plate("coil_label", 8, 4.89, 13.83, 3.71, .88)
    m.write("motor")
    m.boxes = list(m.boxes)
    m.box("copper", (7.25, 9.53, 13.1, 7.80, 10.35, 13.79))
    m.box("copper", (8.20, 9.53, 13.1, 8.75, 10.35, 13.79))
    m.box("seal", (6.84, 11.15, 12.34, 9.16, 12.08, 13.83), solid=True)
    m.write("motor_loose", True)


def conduits():
    m = Model()
    m.pipe(2, 0, 16, 8, 14)
    m.pipe(2, 7.5, 8.5, 8, 14, .72, "steel")
    m.box("steel", (7.5, 14.68, 7.8, 8.5, 16, 8.2))
    m.write("cable")
    m = Model()
    m.pipe(1, 0, 16, 8, 8)
    m.pipe(1, 7.5, 8.5, 8, 8, .72, "steel")
    m.write("riser")
    for name in ("elbow", "drop", "junction"):
        m = Model()
        if name != "junction":
            m.pipe(2, 0, 7, 8, 14)
        if name != "drop":
            m.pipe(0, 9, 16, 14, 8)
        if name == "junction":
            m.pipe(0, 0, 7, 14, 8)
        if name != "elbow":
            m.pipe(1, 0, 13, 8, 8)
            m.pipe(1, 11.75, 12.48, 8, 8, .65, "ochre")
        m.box("steel", (7, 13, 7, 9, 15, 9), solid=True)
        m.box("nickel", (7.54, 15, 7.54, 8.46, 16, 8.46))
        m.write(name)
    m = Model()
    for x, start, end in [(5.6, 0, 5.6), (10.4, 10.4, 16)]:
        m.pipe(0, start, end, 14, 8)
        m.pipe(1, 0, 14, x, 8)
        m.pipe(1, 13.33, 14.67, x, 8, .67, "steel")
        m.pipe(1, 11.75, 12.48, x, 8, .65, "ochre")
    m.write("split")
    m = Model()
    for start, end, contact, tip in [(0, 4, 4, 5.75), (12, 16, 10.3, 12)]:
        m.pipe(0, start, end, 14, 8)
        m.pipe(0, contact, tip, 14, 8, .27, "copper")
    m.write("gap")


def dispatch_stations():
    # The record readers and the mechanical service branch use different controls.
    screens = {
        "manifest": ("PRINT   /   04", "K2   FREIGHT", "SCAN TO EXEC", "COPY FILED"),
        "endorse": ("EXECUTIVE", "PRINT 04 REQD", "SIGN RELEASE", "SENT TO LIFT"),
        "priority": ("PRIORITY UPS", "EXEC RELEASE", "ENABLE K2", "K2 ENGAGED"),
        "isolate": ("STORES   /   V1", "K3   LIFT AIR", "CLOSE DRAIN", "DRAIN SHUT"),
        "prime": ("SERVER   /   P2", "K3   LIFT AIR", "PRIME PUMP", "PUMP PRIMED"),
        "service": ("LIFT   /   AIR", "STORES + SERVER", "ENGAGE K3", "K3 ENGAGED"),
    }
    for index, (key, (name, source, action, result)) in enumerate(screens.items()):
        wait = {"endorse": "NO MANIFEST", "priority": "NO RELEASE", "service": "LOW PRESSURE"}.get(key)
        for suffix in (["_idle", "_set", "_wait"] if wait else ["_idle", "_set"]):
            id = key + suffix
            live = suffix == "_set"
            mechanical = index >= 3
            m = Model()
            m.box("steel", (1, 1, 14, 15, 14, 16), solid=True)
            m.box("graphite", (1.3, 1.3, 13.6, 14.7, 13.7, 14))
            m.box("enamel", (1.6, 1.6, 13.4, 14.4, 13.4, 13.6))
            label(id, 540, 284, [(50, 49, name), (43, 138, source), (48, 230, wait if suffix == "_wait" else result if live else action)],
                  BONE if mechanical else INK, INK if mechanical else (168, 221, 179))
            m.plate(id, 8, 9.52, 13.4, 12, 6.4)
            m.box("seal", (3, 2.1, 13, 13, 5.9, 13.4))
            m.box("ivory" if live else "burgundy", (11.1, 3.35, 12.8, 12.2, 4.45, 13))
            if mechanical:
                m.box("nickel", (6, 3, 11.5, 8, 5, 13), solid=True)
                x = 7 if live else 3.6
                m.box("ochre", (x, 3.45, 10.8, x+3.4, 4.55, 11.6), solid=True)
            else:
                m.box("nickel", (4, 3, 12.8 if live else 12, 9.5, 5, 13), solid=True)
                m.box("graphite", (4.5, 5.3, 12.9, 9, 5.6, 13))
            m.write(id, suffix == "_idle")


def wayfinding():
    # North-facing boards read east to west from the corridor.
    north = ["OPERATIONS", "PRINT", "BREAK", "WC", "ELECTRICAL", "SERVER"]
    south = ["RECEPTION", "CONFERENCE", "STORES", "OFFICES", "EXECUTIVE", "FREIGHT"]
    for ops_east in (0, 1):
        for lobby_east in (0, 1):
            name = f"index_{ops_east}{lobby_east}"
            im = Image.new("RGB", (768, 600), BONE)
            draw = ImageDraw.Draw(im)

            def centered(x, y, words, size, color=INK):
                font = ImageFont.truetype("DejaVuSans-Bold.ttf", size)
                draw.text((x, y), words, font=font, anchor="mm", fill=color)

            draw.rectangle((0, 0, 767, 99), fill=INK)
            draw.rectangle((27, 22, 80, 75), fill=OCHRE)
            centered(53, 48, "M", 40)
            centered(270, 48, "MERIDIAN", 53, BONE)
            centered(622, 48, "DEPARTMENTS", 27, BONE)
            centered(79, 142, "EAST", 26)
            centered(688, 142, "WEST", 26)
            centered(384, 142, "SOUTH WING", 26)
            for row, (wing, forward) in enumerate(((south, lobby_east), (north, ops_east))):
                y = 182 + 202 * row
                for i, text in enumerate(wing if forward else reversed(wing)):
                    x = 27 + 120 * i
                    service = text in ("FREIGHT", "STORES", "SERVER", "ELECTRICAL")
                    draw.rectangle((x, y, x+112, y+104), fill=INK if service else (191, 189, 159))
                    draw.rectangle((x, y, x+112, y+7), fill=OCHRE if service else (88, 119, 112))
                    centered(x+56, y+55, text, 14 if len(text) > 9 else 18, BONE if service else INK)
            draw.line((30, 335, 736, 335), fill=INK, width=4)
            draw.rectangle((222, 304, 546, 366), fill=BONE)
            centered(384, 335, "MAIN CORRIDOR", 29)
            centered(384, 524, "NORTH WING", 26)
            draw.rectangle((0, 558, 767, 599), fill=INK)
            centered(384, 579, "FACILITIES     /     BUILDING SERVICES", 19, BONE)
            texture(name, im.resize((512, 512), Image.Resampling.LANCZOS))
            m = Model()
            m.box("steel", (.4, 1.3, 15.2, 15.6, 13.5, 16), solid=True)
            m.box("graphite", (.55, 1.45, 15, 15.45, 13.35, 15.2))
            m.plate(name, 8, 7.4, 15, 14.5, 11.4)
            m.write(name)


def service_card():
    # The annunciator is wired to the three independent dispatch relays.
    for code, fault in {
        "service_card": "DISPATCH INHIBITED", "main": "BUILDING POWER LOST",
        "breaker": "K1  /  BREAKER OPEN", "transformer": "K1  /  SUPPLY FAULT",
        "line": "K1  /  FEED OPEN", "spent": "K1  /  CELL DEPLETED", "coil": "K1  /  ISOLATE & SEAT PLUG",
        "idle": "K1  /  NO VOLTAGE", "normal": "K1  /  LINE ACTIVE",
        "reserve": "K1  /  RESERVE ACTIVE", "priority": "K2  /  UPS ACTIVE",
        "air": "K3  /  AIR ACTIVE",
    }.items():
        name = "service_card" if code == "service_card" else "fault_" + code
        live = code in ("normal", "reserve", "priority", "air")
        paper = Image.new("RGB", (512, 610), BONE)
        draw = ImageDraw.Draw(paper)
        draw.rectangle((0, 0, 512, 162), fill=INK)
        lamp = (149, 228, 178) if live else (255, 168, 90)
        for y, size, words in [(29, 25, "MERIDIAN   /   FREIGHT 01"),
                (78, 36, "READY" if live else "CALL LOCKOUT"), (128, 30, fault),
                (207, 29, "K1    LOCAL CONTROL"), (244, 23, "24 V bus   /   Print reserve stock"),
                (313, 29, "K2    PRIORITY UPS"), (352, 23, "Print manifest   /   Executive seal"),
                (424, 29, "K3    SERVICE AIR"), (462, 23, "Stores drain   /   Server pump"),
                (556, 24, "ONE RELAY REQUIRED")]:
            font = ImageFont.truetype("DejaVuSans-Bold.ttf" if size >= 24 else "DejaVuSans.ttf", size)
            assert draw.textlength(words, font=font) < 490
            draw.text((256, y), words, font=font, anchor="mm", fill=lamp if y < 162 else INK)
        for y in (278, 390, 510):
            draw.line((18, y, 494, y), fill=INK, width=2)
        texture(name, paper.resize((512, 512), Image.Resampling.LANCZOS))
        m = Model()
        m.box("steel", (.6, .2, 15, 15.4, 15.8, 16), solid=True)
        m.plate(name, 8, 8, 15, 13.8, 15)
        m.write(name)


def office_records():
    # Analogue desk extension. The line enters a grommet in the credenza behind the cradle.
    m = Model()
    m.box("seal", (5, 0, 5, 11, .65, 11), solid=True)
    m.box("enamel", (5.1, .65, 5.2, 10.9, 1.05, 10.9), solid=True)
    m.box("graphite", (7.3, 1.05, 8.8, 10.2, 1.17, 10.3))
    m.box("ochre", (9.6, 1.17, 9.3, 10, 1.23, 9.7))
    for row in range(4):
        for col in range(3):
            x, z = 7.55 + .84 * col, 5.5 + .76 * row
            m.box("ivory", (x, 1.05, z, x+.64, 1.23, z+.54))
    for z in (5, 9.4):
        m.box("graphite", (5, 1.05, z, 6.9, 1.8, z+1.6), solid=True)
    m.box("graphite", (5.3, 1.8, 5.3, 6.6, 2.25, 10.7), solid=True)
    m.pipe(0, 4.1, 5.4, 1.38, 5.7, .12, "seal")
    m.pipe(1, .2, 1.38, 4.2, 5.7, .12, "seal")
    m.pipe(2, 5.6, 9.8, 4.2, .2, .18, "seal")
    m.pipe(0, 4.1, 5.1, .2, 9.7, .12, "seal")
    m.pipe(2, 11, 13.5, 9, .15, .14, "graphite")
    m.box("seal", (8.5, 0, 13, 9.5, .24, 14))
    m.write("extension")

    # A single meeting place setting, with marked-up minutes and a pen on the table.
    m = Model()
    m.box("walnut", (0, 11, 0, 16, 12, 16), solid=True)
    m.box("graphite", (0, 10.5, .22, 16, 11, 16))
    m.box("burgundy", (4, 12, 2, 8.5, 12.13, 8), solid=True)
    m.box("ivory", (4.3, 12.13, 2.2, 8.2, 12.18, 7.8))
    for i in range(6):
        m.box("steel", (4.7, 12.18, 6.9-i*.52, 7.8-(i%3)*.4, 12.2, 7.01-i*.52))
    m.box("graphite", (9.2, 12, 2.4, 9.45, 12.23, 5.1))
    m.box("nickel", (9.2, 12, 5.1, 9.45, 12.23, 5.5))
    m.write("minutes")


def interiors():
    # Accessible service chases run behind the sanitary fittings.
    m = Model()
    m.box("enamel", (0, 0, 13, 16, 16, 16), solid=True)
    m.box("ivory", (3, 8, 10, 13, 14, 13), solid=True)
    m.box("nickel", (7, 14, 11, 9, 14.3, 12))
    m.box("ivory", (5, 0, 5, 11, 5, 12), solid=True)
    m.box("ivory", (3.5, 4, 2, 12.5, 7, 11), solid=True)
    m.box("steel", (5, 7, 3.5, 11, 7.12, 9.8))
    for x in (3.5, 11):
        m.box("ivory", (x, 7, 2, x+1.5, 7.8, 11))
    m.box("ivory", (5, 7, 2, 11, 7.8, 3.5))
    m.pipe(1, 0, 8, 4, 12, .36, "nickel")
    m.write("wc_pan")
    for upper in (False, True):
        m = Model()
        m.box("enamel", (0, 0, 13, 16, 16, 16), solid=True)
        if upper:
            m.box("steel", (.7, 1, 12, 15.3, 15.6, 13))
            m.box("glass", (1.2, 1.5, 11.8, 14.8, 15, 12))
            m.box("ivory", (12, 1.6, 10, 15, 6, 12), solid=True)
            m.box("graphite", (13, 1, 10.3, 14, 1.6, 11.5))
        else:
            m.box("ivory", (0, 11, 3, 16, 13, 13), solid=True)
            m.box("steel", (2, 13, 4, 14, 13.1, 10))
            m.box("nickel", (7, 13, 11, 9, 15.8, 12))
            m.box("nickel", (7, 15, 8, 9, 15.8, 11))
            m.pipe(1, 0, 11, 8, 8, .7, "nickel")
            for x in (4, 12):
                m.pipe(1, 0, 11, x, 12, .32, "copper")
        m.write("basin_top" if upper else "basin_base")
        m = Model()
        m.box("steel", (7, 0, 0, 8, 16, 16), solid=True)
        m.box("nickel", (6.8, 0, 0, 8.2, 16, .6))
        m.write("partition_top" if upper else "partition_base")
    m = Model()
    m.box("graphite", (0, 0, 14, 16, 16, 16), solid=True)
    m.box("ivory", (0, .6, 13.7, 16, 15.4, 14))
    m.write("projection")
    m = Model()
    m.box("steel", (0, 0, 3, 16, 10, 15), solid=True)
    m.box("seal", (1, 1, 2.6, 12, 9, 3))
    m.box("nickel", (11, 2, 2, 11.6, 8, 2.6))
    for y in (2, 4, 6):
        m.box("graphite", (13, y, 2.8, 15, y+1, 3))
    m.write("microwave")
    m = Model()
    m.box("walnut", (1, 11, 1, 15, 12, 15), solid=True)
    m.box("steel", (7, 1, 7, 9, 11, 9), solid=True)
    m.box("seal", (3, 0, 3, 13, 1, 13))
    m.write("cafe_table")
    m = Model()
    m.box("walnut", (2, 6, 2, 14, 7.5, 14), solid=True)
    m.box("walnut", (2, 7.5, 13, 14, 15.8, 14), solid=True)
    for x in (3, 12):
        for z in (3, 12):
            m.box("steel", (x, 0, z, x+1, 6, z+1), solid=True)
    m.write("cafe_chair")
    # Every ladder module sits directly over a rack. Vertical drops bond to its roof.
    for kind in ("network", "power"):
        m = Model()
        for z in (6, 12):
            m.box("steel", (0, 9, z, 16, 11, z+.6), solid=True)
        for x in (1, 5, 9, 13):
            m.box("nickel", (x, 9, 6, x+.7, 9.6, 12.6))
        for i, mat in enumerate(("seal", "copper", "ochre" if kind == "network" else "graphite")):
            m.pipe(0, 0, 16, 10, 7.4+i*1.7, .42, mat)
            m.pipe(1, 0, 10, 5+i*2, 7.4+i*1.7, .42, mat)
        m.box("graphite", (3, 0, 6, 12, 2, 12), solid=True)
        m.write(kind + "_tray")


def equipment():
    for upper in (False, True):
        m = Model()
        m.box("graphite", (1.7, 0, 1.3, 14.3, 16, 15), solid=True)
        for x in (1.5, 13.6):
            m.box("steel", (x, 0, 1, x+.9, 16, 15.2))
        for k in range(7):
            y = .68 + k * 2.09
            m.box("seal", (2.6, y, .96, 13.4, y+1.9, 1.31))
            for x in (3, 4.4, 5.8, 7.2):
                m.box("steel", (x, y+.21, .8, x+1.12, y+1.63, .97))
            m.box("nickel", (9.6, y+.38, .91, 11.4, y+1.15, .96))
            m.box("ochre" if k == 4 else "enamel", (12.4, y+.6, .88, 12.8, y+1, .96))
        if upper:
            label("rack_tag", 312, 45, [(33, 21, "M   /   DATA")])
            m.plate("rack_tag", 8, 15.44, 1.26, 6.3, .85)
        m.write("rack_top" if upper else "rack_base")

        m = Model()
        m.box("steel", (.3, 0, 6, 15.7, 16, 15.9), solid=True)
        m.box("enamel", (.7, .2, 5.72, 15.3, 15.8, 6))
        if upper:
            for k in range(4):
                m.box("seal", (2, 2+3*k, 5.42, 10, 4+3*k, 5.72))
                for x in range(5):
                    m.box("graphite", (2.4+x*1.46, 2.45+3*k, 5, 3.6+x*1.46, 3.46+3*k, 5.42))
                m.box("ivory", (11, 2+3*k, 5.66, 14, 4+3*k, 5.72))
        else:
            for k in range(5):
                m.box("graphite", (3, 3+k, 5.67, 13, 3.44+k, 5.72))
            m.box("nickel", (13, 11, 5, 14, 14, 5.72))
        m.write("distribution_top" if upper else "distribution_base")

    for end in (False, True):
        m = Model()
        m.box("walnut", (0, 11, 0, 16, 12, 16), solid=True)
        m.box("graphite", (0, 10.5, .22, 16, 11, 16))
        if end:
            m.box("walnut", (6.8, .48, 3, 9.2, 10.5, 16), solid=True)
            m.box("seal", (5, 0, 2, 11, .48, 16))
        m.write("table_end" if end else "table_span")

    m = Model()
    m.box("seal", (.5, 0, 5, 15.5, 1.7, 16))
    m.box("enamel", (0, 1.6, 4, 16, 13, 16), solid=True)
    for x in (.17, 8.17):
        m.box("ivory", (x, 1.9, 3.8, x+7.66, 12.8, 4))
        m.box("steel", (x+2, 10.6, 3.3, x+5.66, 11.2, 3.8))
    m.box("graphite", (0, 13, 3, 16, 14, 16), solid=True)
    m.box("graphite", (0, 14, 3, 16, 16, 16), solid=True)
    m.write("counter")
    m = Model()
    m.box("steel", (2, 0, 2, 14, 16, 14), solid=True)
    m.box("ivory", (2.2, .4, 1.65, 13.8, 15.6, 2))
    m.box("nickel", (3, 8, 1, 3.6, 14, 1.65))
    m.write("cooler")
    m = Model()
    m.box("steel", (2, 0, 2, 14, 13, 14), solid=True)
    m.box("ivory", (2.2, .3, 1.65, 13.8, 12.6, 2))
    m.box("nickel", (3, 1, 1, 3.6, 7, 1.65))
    m.box("ochre", (8, 4, 1.52, 11, 7, 1.65))
    m.write("freezer")


def directory():
    for room, words in {"print": "PRINT ROOM", "conference": "CONFERENCE",
                        "electrical": "ELECTRICAL", "freight": "FREIGHT LIFT",
                        "reception": "RECEPTION", "server": "SERVER", "break": "BREAK ROOM",
                        "executive": "EXECUTIVE", "operations": "OPERATIONS", "wc": "WC"}.items():
        m = Model()
        label(room, 512, 108, [(56, 53, words)], INK, BONE)
        m.box("steel", (2.18, 6.58, 15.68, 13.82, 9.42, 16), solid=True)
        m.plate(room, 8, 8, 15.68, 11.46, 2.52)
        m.box("ochre", (2.30, 6.74, 15.56, 2.49, 9.26, 15.62))
        m.write("plate_" + room)


if __name__ == "__main__":
    for name, color in PALETTE.items():
        texture(name, Image.new("RGB", (64, 64), color))
    for kind, text in {"breaker": "K1  /  F01", "socket": "24 V  DC", "meter": "K1  /  BUS",
                       "transformer": "T  /  24 V", "motor": "LIFT  /  K1", "coil": "24 V  DC",
                       "cell": "CELL   24 V"}.items():
        label(kind + "_label", 360, 80, [(49, 39, text)])
    label("marks", 80, 292, [(56, 46, "I"), (50, 234, "O")])
    label("polarity", 80, 292, [(56, 40, "+"), (56, 244, "−")])
    label("spec", 320, 110, [(36, 27, "AC  230 V"), (36, 80, "DC    24 V")])
    label("cell_stamp", 160, 84, [(47, 43, "24 V")])
    label("current", 280, 62, [(38, 30, "DC   /   24 V")])
    dial(False)
    dial(True)
    instruments()
    conduits()
    directory()
    dispatch_stations()
    wayfinding()
    service_card()
    equipment()
    interiors()
    office_records()
    (ROOT / "plant_geometry.json").write_text(json.dumps(PARTS, indent=2) + "\n")
    print(len(PARTS), "plant components")
