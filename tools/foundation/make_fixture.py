"""Create the original, disposable bench used by the importer tests."""
import binascii
import json
from pathlib import Path
import struct
import zlib

SOURCE = Path(__file__).resolve().parents[2] / 'assets/foundation/source'
NAME = 'test_bench'
data = bytearray()
views, accessors = [], []


def append(raw):
    data.extend(b'\x00' * (-len(data) % 4))
    index = len(views)
    views.append({'buffer': 0, 'byteOffset': len(data), 'byteLength': len(raw)})
    data.extend(raw)
    return index


def vectors(values, width):
    part = append(b''.join(struct.pack('<' + 'f'*width, *value) for value in values))
    index = len(accessors)
    accessors.append({'bufferView': part, 'componentType': 5126, 'count': len(values), 'type': f'VEC{width}'})
    if width == 3:
        accessors[-1].update(min=[min(v[i] for v in values) for i in range(3)],
                             max=[max(v[i] for v in values) for i in range(3)])
    return index


def box(bounds):
    x, y, z, a, b, c = bounds
    points = [(x,y,z), (a,y,z), (a,b,z), (x,b,z), (x,y,c), (a,y,c), (a,b,c), (x,b,c)]
    faces = [(0,3,2,1),(5,6,7,4),(4,7,3,0),(1,2,6,5),(3,7,6,2),(4,0,1,5)]
    pairs = [(0,0),(0,1),(1,1),(1,0)]
    pos, uv = [], []
    for face in faces:
        for k in (0,1,2,0,2,3):
            pos.append(points[face[k]])
            uv.append(pairs[k])
    return {'attributes': {'POSITION': vectors(pos, 3), 'TEXCOORD_0': vectors(uv, 2)}, 'material': 0}


def chunk(kind, contents):
    return struct.pack('>I', len(contents)) + kind + contents + struct.pack('>I', binascii.crc32(kind+contents))


pixel = bytes([186, 111, 50, 255] * 8 + [100, 55, 31, 255] * 8)
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 16, 16, 8, 6, 0, 0, 0))
png += chunk(b'IDAT', zlib.compress(b''.join(b'\x00' + (pixel if row < 8 else pixel[32:] + pixel[:32])
                                             for row in range(16)))) + chunk(b'IEND', b'')
texture = append(png)
boxes = [[0,.72,0,1.65,.86,.72],[.08,0,.08,.21,.72,.64],[1.44,0,.08,1.57,.72,.64]]
meshes = [{'primitives': [box(part)]} for part in boxes]
# An inclined brace verifies non-cardinal triangle import in the fixture.
ramp = [(0, 0, 0), (.24, 0, 0), (.24, .22, 0)]
meshes.append({'primitives': [{'attributes': {'POSITION': vectors(ramp, 3),
                                               'TEXCOORD_0': vectors([(0,0),(1,0),(1,1)], 2)}, 'material': 0}]})
doc = {'asset': {'version': '2.0', 'generator': 'Liminal disposable foundation fixture'}, 'scene': 0,
       'scenes': [{'nodes': [0]}], 'nodes': [
           {'name': 'BenchRoot', 'children': [1, 2, 3, 4]},
           {'name': 'Top', 'mesh': 0, 'extras': {'pivot': [.825,.72,.36]}},
           {'name': 'LeftLeg', 'mesh': 1}, {'name': 'RightLeg', 'mesh': 2},
           {'name': 'Brace', 'mesh': 3, 'translation': [.21,.50,.08],
            'rotation': [0, 0.258819, 0, 0.965926]}],
       'meshes': meshes, 'buffers': [{'byteLength': len(data)}], 'bufferViews': views, 'accessors': accessors,
       'images': [{'bufferView': texture, 'mimeType': 'image/png'}], 'textures': [{'source': 0}],
       'materials': [{'name': 'foundry test swatch', 'pbrMetallicRoughness': {
           'baseColorTexture': {'index': 0}, 'roughnessFactor': .75, 'metallicFactor': 0}}]}
# Offset the brace away from the negative side of the mesh origin.
doc['nodes'][4]['translation'][2] = .18
body = json.dumps(doc, separators=(',', ':')).encode()
body += b' ' * (-len(body) % 4)
data.extend(b'\x00' * (-len(data) % 4))
SOURCE.mkdir(parents=True, exist_ok=True)
(SOURCE / f'{NAME}.glb').write_bytes(struct.pack('<4sII', b'glTF', 2, 28+len(body)+len(data))
    + struct.pack('<I4s', len(body), b'JSON') + body + struct.pack('<I4s', len(data), b'BIN\x00') + data)
(SOURCE / f'{NAME}.furniture.json').write_text(json.dumps({
    'collision': boxes, 'occlusion': boxes,
    'anchors': [{'name': 'top_edge', 'point': [.825,.86,.1]}],
    'clearance': [{'name': 'legroom', 'box': [.22,0,.06,1.43,.71,.66]}],
    'affordances': ['vault_candidate', 'crawl_candidate']
}, indent=2) + '\n')
