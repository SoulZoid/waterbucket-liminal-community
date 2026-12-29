"""Fail on vanilla texture dependencies, stock device placements or player prompts."""
import json
import re
import sys
from pathlib import Path
root = Path(__file__).resolve().parents[1]
assets = root / 'src/main/resources/assets/waterbucket_liminal'


def findings(path, text):
    if path.suffix == '.json':
        model = json.loads(text)
        for key, value in model.get('textures', {}).items():
            if not value.startswith(('#', 'waterbucket_liminal:')):
                yield f'foreign texture {key}={value}'
        # cube_all supplies six UV faces only. All visible materials must be local.
        parent = model.get('parent', '')
        if parent and not parent.startswith('waterbucket_liminal:') and parent != 'minecraft:block/cube_all':
            yield f'foreign model {parent}'
    else:
        for number, line in enumerate(text.splitlines(), 1):
            if re.search(r'Blocks\.(?:\w*SIGN|\w*BUTTON|LEVER|CHEST|BARREL|HOPPER|FURNACE)\b', line):
                yield f'line {number} stock interactive asset'
            if 'FieldInteraction.prompt(' in line or 'displayClientMessage(' in line:
                yield f'line {number} player overlay'


def main():
    paths = list((assets / 'models').rglob('*.json'))
    for base, names in [('main', ['server/FreightFeed','server/OfficeFloor','dimension/LiminalBlocks',
                                 'dimension/PlantBlocks','server/LiminalServer']),
                        ('client', ['client/rendering/ExpeditionHud'])]:
        paths.extend(root / f'src/{base}/java/dev/waterbucket/liminal/{n}.java' for n in names)
    errors = [f'{p.relative_to(root)} {issue}' for p in paths for issue in findings(p, p.read_text())]
    print(f'{len(paths)} files, {len(errors)} violations')
    print(*errors, sep='\n')
    return bool(errors)


if __name__ == '__main__':
    sys.exit(main())
