"""Generate original short-repeat field fabrics and optical coatings."""
from pathlib import Path
import random, zlib, struct

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/waterbucket_liminal'
PALETTE = dict(canvas=(57,72,72), webbing=(65,64,60), leather=(105,78,55),
               thread=(167,162,144), gauze=(210,208,190), paper=(181,174,151),
               red=(154,48,29), green=(103,144,86), lens=(74,105,110))


def chunk(kind, payload):
    return struct.pack('>I', len(payload)) + kind + payload + struct.pack('>I', zlib.crc32(kind + payload))


for name, color in PALETTE.items():
    rng = random.Random(name)
    pixels = bytearray()
    for y in range(32):
        pixels.append(0)
        for x in range(32):
            grain = rng.randrange(-5, 6)
            if name in ('canvas', 'webbing', 'thread', 'gauze'):
                grain += (6 if (x + y // 2) % 3 == 0 else -3) + (y % 2) * 5
            if name in ('red', 'green', 'lens'):
                grain += int(28 * max(0, 1 - abs(x + y - 14) / 7))
            pixels.extend(channel + grain for channel in color)
    png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 32, 32, 8, 2, 0, 0, 0))
    (ROOT / f'textures/block/field_{name}.png').write_bytes(
        png + chunk(b'IDAT', zlib.compress(pixels)) + chunk(b'IEND', b''))
