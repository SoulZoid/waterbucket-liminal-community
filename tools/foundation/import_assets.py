#!/usr/bin/env python3
"""Compile local GLB/glTF assets into the Liminal static-furniture format."""
import argparse
import base64
import hashlib
import json
import math
from pathlib import Path
import re
import struct
import subprocess
import tempfile

NAMESPACE = 'waterbucket_liminal'
IDENTIFIER = re.compile(r'[a-z0-9_]+')
IDENTITY = (1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1)


def uri_bytes(root, uri):
    if uri.startswith('data:'):
        header, data = uri.split(',', 1)
        if not header.endswith(';base64'):
            raise ValueError('Only base64 data URIs are supported')
        return base64.b64decode(data, validate=True)
    path = (root / uri).resolve()
    if not path.is_relative_to(root.resolve()):
        raise ValueError('Resource URI must stay within the source directory')
    return path.read_bytes()


def load(path):
    if path.suffix == '.gltf':
        document, binary = json.loads(path.read_text()), None
    else:
        data = path.read_bytes()
        if struct.unpack_from('<4sII', data) != (b'glTF', 2, len(data)):
            raise ValueError('Invalid GLB header')
        chunks, offset = {}, 12
        while offset < len(data):
            size, kind = struct.unpack_from('<I4s', data, offset)
            offset += 8
            chunks[kind] = data[offset:offset + size]
            offset += size
        if offset != len(data):
            raise ValueError('Invalid GLB chunk length')
        document, binary = json.loads(chunks[b'JSON']), chunks.get(b'BIN\x00')
    if document.get('asset', {}).get('version') != '2.0':
        raise ValueError('Expected glTF 2.0')
    buffers = [uri_bytes(path.parent, entry['uri']) if 'uri' in entry else binary
               for entry in document.get('buffers', [])]
    return document, buffers


def view_data(document, buffers, index):
    view = document['bufferViews'][index]
    start = view.get('byteOffset', 0)
    return memoryview(buffers[view['buffer']])[start:start + view['byteLength']], view


def accessor(document, buffers, index):
    entry = document['accessors'][index]
    if 'sparse' in entry:
        raise ValueError('Export with sparse accessors disabled')
    data, view = view_data(document, buffers, entry['bufferView'])
    formats = {5120: 'b', 5121: 'B', 5122: 'h', 5123: 'H', 5125: 'I', 5126: 'f'}
    components = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}
    fmt = struct.Struct('<' + formats[entry['componentType']] * components[entry['type']])
    stride = view.get('byteStride', fmt.size)
    start = entry.get('byteOffset', 0)
    values = [fmt.unpack_from(data, start + stride * i) for i in range(entry['count'])]
    if entry.get('normalized'):
        maximum = {5120: 127, 5121: 255, 5122: 32767, 5123: 65535, 5125: 4294967295}[entry['componentType']]
        values = [tuple(max(-1.0, component / maximum) for component in row) for row in values]
    return values


def multiply(a, b):
    return tuple(sum(a[4 * k + row] * b[4 * column + k] for k in range(4))
                 for column in range(4) for row in range(4))


def matrix(node):
    if 'matrix' in node:
        return tuple(node['matrix'])
    x, y, z, w = node.get('rotation', (0, 0, 0, 1))
    sx, sy, sz = node.get('scale', (1, 1, 1))
    return (sx*(1-2*y*y-2*z*z), sx*2*(x*y+w*z), sx*2*(x*z-w*y), 0,
            sy*2*(x*y-w*z), sy*(1-2*x*x-2*z*z), sy*2*(y*z+w*x), 0,
            sz*2*(x*z+w*y), sz*2*(y*z-w*x), sz*(1-2*x*x-2*y*y), 0,
            *node.get('translation', (0, 0, 0)), 1)


def transform(m, point):
    return tuple(sum(m[i + 4*j] * point[j] for j in range(3)) + m[i+12] for i in range(3))


def cross(a, b):
    return (a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])


def unit(v):
    length = math.sqrt(sum(value * value for value in v))
    return tuple(value / length for value in v) if length else (0, 1, 0)


def clip_uv_polygon(polygon, axis, line, keep_above):
    if not polygon:
        return []
    result = []
    previous = polygon[-1]
    for current in polygon:
        before = previous[axis] - line
        after = current[axis] - line
        if (before > 0 and after < 0) or (before < 0 and after > 0):
            fraction = before / (before - after)
            crossing = [a + fraction * (b - a) for a, b in zip(previous, current)]
            crossing[axis] = line
            result.append(tuple(crossing))
        if (after >= 0 if keep_above else after <= 0):
            result.append(current)
        previous = current
    return result


def uv_regions(vertices, axis, wrap):
    low = min(vertex[axis] for vertex in vertices)
    high = max(vertex[axis] for vertex in vertices)
    if not math.isfinite(low) or not math.isfinite(high):
        raise ValueError('Non-finite texture coordinates')
    if wrap == 33071:  # CLAMP_TO_EDGE
        if high <= 0:
            return [(None, None, 0)]
        if low >= 1:
            return [(None, None, 1)]
        return ([(None, 0, 0)] if low < 0 else []) + [(0, 1, None)] + ([(1, None, 1)] if high > 1 else [])
    if wrap not in (10497, 33648):  # REPEAT, MIRRORED_REPEAT
        raise ValueError(f'Unsupported glTF wrap mode {wrap}')
    first = math.floor(low)
    last = max(first, math.ceil(high) - 1)
    if last - first >= 64:
        raise ValueError('Texture triangle crosses more than 64 repeats on one axis')
    return [(tile, tile + 1, None) for tile in range(first, last + 1)]


def atlas_triangles(vertices, wrapping):
    # Split at sampler discontinuities before mapping each fragment into its atlas sprite.
    # Interpolate the source attributes on the same geometric edge as the UV.
    if all(0 <= vertex[axis] <= 1 for vertex in vertices for axis in (6, 7)):
        yield vertices
        return
    u_regions, v_regions = (uv_regions(vertices, axis, wrap)
                            for axis, wrap in zip((6, 7), wrapping))
    if len(u_regions) * len(v_regions) > 256:
        raise ValueError('Texture triangle crosses more than 256 atlas regions')
    for u_region in u_regions:
        for v_region in v_regions:
            polygon = vertices
            for axis, (low, high, _) in zip((6, 7), (u_region, v_region)):
                if low is not None:
                    polygon = clip_uv_polygon(polygon, axis, low, True)
                if high is not None:
                    polygon = clip_uv_polygon(polygon, axis, high, False)
            for i in range(1, len(polygon) - 1):
                triangle = (polygon[0], polygon[i], polygon[i + 1])
                edge_a, edge_b = (tuple(b - a for a, b in zip(triangle[0][:3], vertex[:3]))
                                  for vertex in triangle[1:])
                if not any(cross(edge_a, edge_b)):
                    continue
                mapped = []
                for vertex in triangle:
                    atlas_uv = []
                    for axis, wrap, (low, _, edge) in zip((6, 7), wrapping, (u_region, v_region)):
                        if wrap == 33071:
                            coordinate = vertex[axis] if edge is None else edge
                        else:
                            coordinate = vertex[axis] - low
                            if wrap == 33648 and low % 2:
                                coordinate = 1 - coordinate
                        atlas_uv.append(coordinate)
                    mapped.append((*vertex[:3], *unit(vertex[3:6]), *atlas_uv))
                yield mapped


def compile_asset(path, output, texture_cache=None):
    if texture_cache is None:
        texture_cache = {}
    doc, buffers = load(path)
    config_path = path.with_suffix('.furniture.json')
    config = json.loads(config_path.read_text()) if config_path.exists() else {}
    asset = config.get('id', path.stem)
    if not IDENTIFIER.fullmatch(asset):
        raise ValueError('Use a lowercase asset ID with letters, digits and underscores')
    scale = float(config.get('blocksPerMeter', 1))
    offset = config.get('offset', [0, 0, 0])
    if not math.isfinite(scale) or scale <= 0 or len(offset) != 3:
        raise ValueError('Invalid scale or offset')
    base = output / 'assets' / NAMESPACE
    texture_directory = base / 'textures/block/foundation'
    texture_directory.mkdir(parents=True, exist_ok=True)
    images = []
    for i, image in enumerate(doc.get('images', [])):
        data = (uri_bytes(path.parent, image['uri']) if 'uri' in image
                else bytes(view_data(doc, buffers, image['bufferView'])[0]))
        digest = hashlib.sha256(data).digest()
        cached = texture_cache.get(digest)
        if cached is not None:
            images.append(cached)
            continue
        name = f'{asset}_{i}'
        target = texture_directory / f'{name}.png'
        if data.startswith(b'\x89PNG\r\n\x1a\n'):
            target.write_bytes(data)
        elif data.startswith(b'\xff\xd8'):
            with tempfile.TemporaryDirectory() as scratch:
                source = Path(scratch) / 'input.jpg'
                source.write_bytes(data)
                subprocess.run(['java', str(Path(__file__).with_name('ConvertTexture.java')), str(source), str(target)],
                               check=True)
        else:
            raise ValueError('Export embedded images as PNG or JPEG')
        width, height = struct.unpack_from('>II', target.read_bytes(), 16)
        if min(width, height) < 16 or width % 16 or height % 16:
            raise ValueError('Atlas images must have dimensions divisible by 16 to preserve block mipmaps')
        resource = f'{NAMESPACE}:block/foundation/{name}'
        texture_cache[digest] = resource
        images.append(resource)

    def texture(info):
        if info is None:
            return None
        if info.get('texCoord', 0) != 0 or info.get('extensions'):
            raise ValueError('Use TEXCOORD_0 and bake texture transforms before exporting')
        return images[doc['textures'][info['index']]['source']]

    materials, wrapping = [], []
    for mat in [*doc.get('materials', []), {}]:
        pbr = mat.get('pbrMetallicRoughness', {})
        base_color = pbr.get('baseColorTexture')
        sampler = {}
        if base_color is not None:
            texture_entry = doc['textures'][base_color['index']]
            if 'sampler' in texture_entry:
                sampler = doc['samplers'][texture_entry['sampler']]
        wrap = (sampler.get('wrapS', 10497), sampler.get('wrapT', 10497))
        wrapping.append(wrap)
        materials.append({
            'wrapS': wrap[0],
            'wrapT': wrap[1],
            'name': mat.get('name', 'default'),
            'baseColor': pbr.get('baseColorFactor', [1, 1, 1, 1]),
            'albedo': texture(pbr.get('baseColorTexture')),
            'normal': texture(mat.get('normalTexture')),
            'metallicRoughness': texture(pbr.get('metallicRoughnessTexture')),
            'metallic': pbr.get('metallicFactor', 1 if mat else 0),
            'roughness': pbr.get('roughnessFactor', 1),
            'occlusion': texture(mat.get('occlusionTexture')),
            'emissive': texture(mat.get('emissiveTexture')),
            'emissiveFactor': mat.get('emissiveFactor', [0, 0, 0]),
            'alphaMode': mat.get('alphaMode', 'OPAQUE'),
            'alphaCutoff': mat.get('alphaCutoff', .5),
            'normalScale': mat.get('normalTexture', {}).get('scale', 1),
            'occlusionStrength': mat.get('occlusionTexture', {}).get('strength', 1),
            'doubleSided': mat.get('doubleSided', False)
        })
    nodes, triangles = [], []
    repeated_materials = set()
    src_nodes = doc.get('nodes', [])

    def visit(index, parent, parent_matrix, ancestry):
        if index in ancestry:
            raise ValueError('Cyclic node hierarchy')
        node = src_nodes[index]
        local = matrix(node)
        world = multiply(parent_matrix, local)
        current = len(nodes)
        nodes.append({'name': node.get('name', f'node_{index}'), 'parent': parent, 'matrix': local,
                      'pivot': node.get('extras', {}).get('pivot', [0, 0, 0])})
        if 'skin' in node:
            raise ValueError('Skinned meshes are outside the static furniture format')
        if 'mesh' in node:
            axes = (world[:3], world[4:7], world[8:11])
            cofactors = [cross(axes[1], axes[2]), cross(axes[2], axes[0]), cross(axes[0], axes[1])]
            determinant = sum(a*b for a, b in zip(axes[0], cofactors[0]))
            if abs(determinant) < 1e-9:
                raise ValueError('A mesh node has a singular transform')
            for primitive in doc['meshes'][node['mesh']]['primitives']:
                if primitive.get('mode', 4) != 4 or 'targets' in primitive:
                    raise ValueError('Export static triangulated primitives')
                attrs = primitive['attributes']
                positions = accessor(doc, buffers, attrs['POSITION'])
                uv = accessor(doc, buffers, attrs['TEXCOORD_0']) if 'TEXCOORD_0' in attrs else [(0, 0)]*len(positions)
                normals = accessor(doc, buffers, attrs['NORMAL']) if 'NORMAL' in attrs else None
                indices = ([i[0] for i in accessor(doc, buffers, primitive['indices'])]
                           if 'indices' in primitive else list(range(len(positions))))
                if len(indices) % 3:
                    raise ValueError('Triangle index count is not divisible by three')
                material = primitive.get('material', len(materials)-1)
                for i in range(0, len(indices), 3):
                    ids = indices[i:i+3]
                    if determinant < 0:
                        ids[1], ids[2] = ids[2], ids[1]
                    pts = [tuple(value*scale+offset[axis] for axis, value in enumerate(transform(world, positions[j])))
                           for j in ids]
                    normal = unit(cross(tuple(b-a for a,b in zip(pts[0],pts[1])), tuple(c-a for a,c in zip(pts[0],pts[2]))))
                    vertices = []
                    for j, pos in zip(ids, pts):
                        n = (unit(tuple(sum(cofactors[k][axis]*normals[j][k] for k in range(3))/determinant
                                        for axis in range(3))) if normals else normal)
                        vertices.append((*pos, *n, *uv[j]))
                    if any(not math.isfinite(value) for vertex in vertices for value in vertex):
                        raise ValueError('Non-finite vertex attributes')
                    for triangle in atlas_triangles(vertices, wrapping[material]):
                        compiled = {'material': material, 'node': current,
                                    'vertices': [value for vertex in triangle for value in vertex]}
                        if triangle is not vertices:
                            repeated_materials.add(material)
                            compiled['sourceUv'] = [coordinate for vertex in vertices for coordinate in vertex[6:]]
                        triangles.append(compiled)
        for child in node.get('children', []):
            visit(child, current, world, (*ancestry, index))

    for root in doc['scenes'][doc.get('scene', 0)]['nodes']:
        visit(root, -1, IDENTITY, ())
    if not triangles:
        raise ValueError('The selected scene has no triangles')
    atlas_regions = {}
    for material in sorted(repeated_materials):
        albedo = materials[material]['albedo']
        if albedo is None:
            continue
        name = albedo.rsplit('/', 1)[-1]
        wrap_s, wrap_t = wrapping[material]
        padded_name = f'{name}_{wrap_s}_{wrap_t}'
        target = texture_directory / f'{padded_name}.png'
        original = texture_directory / f'{name}.png'
        width, height = struct.unpack_from('>II', original.read_bytes(), 16)
        gutter = 16  # One texel at Minecraft's fourth mip level.
        padded_key = (albedo, wrap_s, wrap_t)
        if padded_key not in texture_cache:
            subprocess.run(['java', str(Path(__file__).with_name('ConvertTexture.java')), str(original),
                            str(target), str(gutter), str(wrap_s), str(wrap_t)], check=True)
            texture_cache[padded_key] = f'{NAMESPACE}:block/foundation/{padded_name}'
        materials[material]['albedo'] = texture_cache[padded_key]
        atlas_regions[material] = (width, height, gutter)
    for triangle in triangles:
        region = atlas_regions.get(triangle['material'])
        if region is not None:
            width, height, gutter = region
            vertices = triangle['vertices']
            for i in (6, 14, 22):
                vertices[i] = (gutter + width * vertices[i]) / (width + 2 * gutter)
                vertices[i + 1] = (gutter + height * vertices[i + 1]) / (height + 2 * gutter)

    bounds = [max(tri['vertices'][vertex+axis] for tri in triangles for vertex in (0,8,16)) for axis in range(3)]
    low = [min(tri['vertices'][vertex+axis] for tri in triangles for vertex in (0,8,16)) for axis in range(3)]
    if any(v < -0.00001 for v in low) or max(bounds[0], bounds[2]) > 3.25 or bounds[1] > 3:
        raise ValueError('Move the model into positive coordinates, within 3.25 × 3 × 3.25 blocks')
    collision = config.get('collision', [])
    occlusion = config.get('occlusion', collision)
    for box in [*collision, *occlusion]:
        if (len(box) != 6 or any(not math.isfinite(n) for n in box)
                or any(not 0 <= box[i] < box[i+3] <= 1.00001 * bounds[i] for i in range(3))):
            raise ValueError(f'Invalid box {box}')
    models = base / 'foundation'
    models.mkdir(parents=True, exist_ok=True)
    (models / f'{asset}.json').write_text(json.dumps({'version': 1, 'nodes': nodes, 'materials': materials,
                                                     'triangles': triangles, 'blocksPerMeter': scale,
                                                     'offset': offset}, separators=(',', ':')))
    registry = output / 'data' / NAMESPACE / 'foundation'
    registry.mkdir(parents=True, exist_ok=True)
    return {'id': asset, 'size': bounds, 'collision': collision, 'occlusion': occlusion,
            'anchors': config.get('anchors', []), 'clearance': config.get('clearance', []),
            'affordances': config.get('affordances', [])}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    paths = sorted((*args.source.glob('*.glb'), *args.source.glob('*.gltf')))
    if not paths:
        parser.error('source has no GLB or glTF files')
    try:
        texture_cache = {}
        entries = [compile_asset(path, args.output, texture_cache) for path in paths]
        if len({entry['id'] for entry in entries}) != len(entries):
            raise ValueError('Duplicate furniture asset ID')
    except (ValueError, OSError, KeyError, IndexError, struct.error, subprocess.CalledProcessError) as error:
        parser.error(str(error))
    index = args.output / 'data' / NAMESPACE / 'foundation' / 'catalog.json'
    index.write_text(json.dumps(entries, indent=2) + '\n')
    for entry in entries:
        asset = entry['id']
        blockstates = args.output / 'assets' / NAMESPACE / 'blockstates'
        blockstates.mkdir(parents=True, exist_ok=True)
        (blockstates / f'foundation_{asset}.json').write_text(
            '{"variants":{"":{"model":"minecraft:block/barrier"}}}\n')


if __name__ == '__main__':
    main()
