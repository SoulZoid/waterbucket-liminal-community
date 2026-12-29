#!/usr/bin/env python3
"""Build private workstation resources from the supplied Meridian integration pack."""
import argparse
import json
from pathlib import Path
import struct
import tempfile
import zipfile

from import_assets import (IDENTITY, NAMESPACE, accessor, compile_asset, load, matrix, multiply, transform)


def mesh_bounds(path):
    document, buffers = load(path)
    parts = []

    def visit(index, parent):
        node = document['nodes'][index]
        world = multiply(parent, matrix(node))
        if 'mesh' in node:
            vertices = [transform(world, vertex)
                        for primitive in document['meshes'][node['mesh']]['primitives']
                        for vertex in accessor(document, buffers, primitive['attributes']['POSITION'])]
            parts.append((node['name'], bounds(vertices)))
        for child in node.get('children', []):
            visit(child, world)

    for root in document['scenes'][document.get('scene', 0)]['nodes']:
        visit(root, IDENTITY)
    return parts


def bounds(vertices):
    columns = list(zip(*vertices))
    return [fn(column) for fn in (min, max) for column in columns]


def combine(boxes):
    return bounds(vertex for box in boxes for vertex in (box[:3], box[3:]))


def select(parts, prefixes):
    return [box for name, box in parts if name.startswith(prefixes)]


def config_for(path, kind):
    parts = mesh_bounds(path)
    overall = combine([box for _, box in parts])
    offset = [-value for value in overall[:3]]

    def local(box):
        return [value + offset[axis % 3] for axis, value in enumerate(box)]

    def grouped(prefixes):
        return combine(select(parts, prefixes))

    anchors = []
    if kind == 'desk':
        boxes = select(parts, ('01 |', '02 |', '03 |', '04 |', '05 |', '06 |', '09 |', '10 |', '12.', '14.'))
        for i in range(1, 4):
            box = local(grouped((f'14.{i} |',)))
            anchors.append({'name': f'drawer_{i}', 'point': [(box[0] + box[3]) / 2, (box[1] + box[4]) / 2, box[5]]})
    elif kind == 'chair':
        boxes = [grouped(prefixes) for prefixes in [('01 |', '02 |', '03 |'), ('04 |', '05 |', '06 |'),
                                                     ('07 |', '08 |'), ('14 |',)]]
        boxes += select(parts, tuple(f'{i:02} |' for i in range(15, 50)))
    elif kind == 'monitor':
        boxes = [grouped(('01 |', '02 |', '04 |')), grouped(('05 |', '06 |'))]
    elif kind == 'panel':
        boxes = [grouped(('01 |', '02 |', '03 |')), grouped(('04 |', '05 |', '06 |'))]
        boxes += select(parts, ('18 |', '19 |', '20 |', '21 |'))
    elif kind == 'door':
        boxes = [box for name, box in parts
                 if name.startswith(('frame_jamb', 'frame_header', 'leaf_1_slab', 'leaf_1_wired_glass'))]
    elif kind == 'window':
        boxes = select(parts, ('jamb_', 'head', 'sill', 'mullion_', 'glass_pane_'))
    elif kind == 'cable':
        boxes = []
    else:
        boxes = [overall]
    collision = [local(box) for box in boxes if all(box[i] < box[i + 3] for i in range(3))]
    config = {'offset': offset, 'collision': collision, 'anchors': anchors}
    if kind in ('window', 'door'):
        config['occlusion'] = [local(box) for name, box in parts
                               if name.startswith(('frame_jamb', 'frame_header', 'leaf_1_slab',
                                                   'jamb_', 'head', 'sill', 'mullion_'))]
    return config


def cable_asset(reference, output, prefix):
    data = reference.read_bytes()
    json_length = struct.unpack_from('<I', data, 12)[0]
    document = json.loads(data[20:20 + json_length])
    roots = [i for i, node in enumerate(document['nodes']) if node.get('name', '').startswith(prefix + ' | ')]
    if len(roots) != 5:
        raise ValueError(f'Unexpected {prefix} power cable node count')
    document['scenes'] = [{'nodes': roots}]
    document['scene'] = 0
    # The connector, strain relief and cable are untextured in the reference.
    used = sorted({primitive['material'] for index in roots
                   for primitive in document['meshes'][document['nodes'][index]['mesh']]['primitives']})
    document['materials'] = [document['materials'][i] for i in used]
    for index in roots:
        for primitive in document['meshes'][document['nodes'][index]['mesh']]['primitives']:
            primitive['material'] = used.index(primitive['material'])
    for key in ('images', 'textures', 'samplers'):
        document.pop(key, None)
    body = json.dumps(document, separators=(',', ':')).encode()
    body += b' ' * (-len(body) % 4)
    chunks = struct.pack('<I4s', len(body), b'JSON') + body + data[20 + json_length:]
    output.write_bytes(struct.pack('<4sII', b'glTF', 2, 12 + len(chunks)) + chunks)


WORKSTATION = {
    'doors/models/Meridian_D_solid.glb': 'door',
    'doors/models/Meridian_D_vision.glb': 'door',
    'doors/demos/solid_open.glb': 'door',
    'windows/models/Meridian_W150_supervisor.glb': 'window',
    'windows/models/Meridian_W270_observation.glb': 'window',
    'architecture/models/F120_recessed_fixture.glb': 'fixture',
    'filing_cabinets/models/Meridian_F200_filing_cabinet.glb': 'cabinet',
    'filing_cabinets/models/Meridian_F400_filing_cabinet.glb': 'cabinet',
    'lockers/models/Meridian_L210_locker.glb': 'locker',
    'workstation/models/Meridian_Series_140_desk_optimized.glb': 'desk',
    'workstation/models/Meridian_M17_CRT_optimized.glb': 'monitor',
    'workstation/models/Meridian_M420_tower.glb': 'tower',
    'workstation/models/Meridian_K104_keyboard.glb': 'keyboard',
    'workstation/models/Meridian_M2_mouse.glb': 'mouse',
    'workstation/models/Meridian_Task_210_chair_optimized.glb': 'chair',
    'cubicles/models/Meridian_P140_panel_150.glb': 'panel',
    'cubicles/models/Meridian_P140_panel_120.glb': 'panel',
    'cubicles/models/Meridian_P140_corner_post.glb': 'post',
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('pack', type=Path)
    parser.add_argument('output', type=Path, help='New output directory for generated resources')
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    with zipfile.ZipFile(args.pack) as archive, tempfile.TemporaryDirectory() as scratch:
        scratch = Path(scratch)
        sources = {}
        for source, kind in WORKSTATION.items():
            name = 'meridian_d_solid_open.glb' if source == 'doors/demos/solid_open.glb' else Path(source).name.lower()
            path = scratch / name
            path.write_bytes(archive.read(source))
            sources[path] = kind
        reference = scratch / 'powered.glb'
        reference.write_bytes(archive.read('cubicles/reference/Meridian_P140_powered_cubicle.glb'))
        for device in ('CRT', 'Tower'):
            path = scratch / f'meridian_{device.lower()}_power_cable.glb'
            cable_asset(reference, path, device)
            sources[path] = 'cable'

        assets = args.output / 'assets' / NAMESPACE
        resources = Path(__file__).resolve().parents[2] / 'src/main/resources'
        entries = json.loads((resources / 'data' / NAMESPACE / 'foundation/catalog.json').read_text())
        cache = {}
        for path, kind in sources.items():
            path.with_suffix('.furniture.json').write_text(json.dumps(config_for(path, kind)))
            entry = compile_asset(path, args.output, cache)
            entries.append(dict(entry, sharedOnly=True))
        blockstates = assets / 'blockstates'
        blockstates.mkdir(parents=True)
        for entry in entries[1:]:
            (blockstates / f'foundation_{entry["id"]}.json').write_text(
                '{"variants":{"":{"model":"minecraft:block/barrier"}}}\n')
        catalog = args.output / 'data' / NAMESPACE / 'foundation/catalog.json'
        catalog.write_text(json.dumps(entries, indent=2) + '\n')
        from door_swing import generate
        generate(args.output)


if __name__ == '__main__':
    main()
