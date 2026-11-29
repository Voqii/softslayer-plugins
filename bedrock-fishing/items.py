#!/usr/bin/env python3
"""Bedrock (Geyser) side of ResourcePackSlayer, part 1: custom item textures.

Reads the Java pack's 1.21.4 item definitions (cod / fishing_rod / paper / shears range_dispatch on
custom_model_data) and writes, into the build dir:
  pack/textures/items/ssfish/<name>.png + pack/textures/item_texture.json   (Bedrock resource pack content)
  custom_mappings/slayershoals.json                                          (Geyser format_version 2, "legacy")
Usage: items.py <java pack zip> <out dir>
"""
import io, json, re, sys, zipfile
from pathlib import Path
from PIL import Image

src, out = sys.argv[1], Path(sys.argv[2])
z = zipfile.ZipFile(src)
names = set(z.namelist())
OVERLAY = 'slayershoals_1_21_4/'
JAVA_ITEMS = ['cod', 'fishing_rod', 'paper', 'shears']
TOOLS = {'fishing_rod', 'shears'}


def res(path, kind, ext):
    ns, p = path.split(':', 1) if ':' in path else ('minecraft', path)
    for base in (OVERLAY, ''):
        f = f'{base}assets/{ns}/{kind}/{p}{ext}'
        if f in names:
            return f
    return None


def layer0(model, depth=0):
    f = res(model, 'models', '.json')
    if not f or depth > 8:
        return None
    j = json.loads(z.read(f))
    t = j.get('textures', {})
    if 'layer0' in t:
        return t['layer0']
    if 'parent' in j:
        return layer0(j['parent'], depth + 1)
    return None


def plain_model(m):
    # rods: {"type":"condition", on_false:{model}} ; others: {"type":"model","model":...}
    if m.get('type', '').endswith('condition'):
        return plain_model(m['on_false'])
    return m.get('model')


tex_dir = out / 'pack/textures/items/ssfish'
tex_dir.mkdir(parents=True, exist_ok=True)
texture_data, mappings, seen = {}, {}, {}
for item in JAVA_ITEMS:
    j = json.loads(z.read(f'{OVERLAY}assets/minecraft/items/{item}.json'))['model']
    assert j['type'] == 'range_dispatch' and j['property'] == 'custom_model_data'
    lst = mappings.setdefault(f'minecraft:{item}', [])
    for e in j['entries']:
        model = plain_model(e['model'])
        tex = layer0(model)
        png = tex and res(tex, 'textures', '.png')
        if not png:
            print('no texture for', item, e['threshold'], model, file=sys.stderr)
            continue
        short = re.sub(r'[^a-z0-9_]', '_', model.split(':')[-1].removeprefix('item/').lower())
        if short in seen:  # every custom_model_data needs its own bedrock id (textures may be shared)
            short = f'{short}_{int(e["threshold"])}'
        seen[short] = png
        img = Image.open(io.BytesIO(z.read(png))).convert('RGBA')
        if img.height > img.width:  # animated strip -> first frame
            img = img.crop((0, 0, img.width, img.width))
        img.save(tex_dir / f'{short}.png')
        icon = f'ssfish_{short}'
        texture_data[icon] = {'textures': f'textures/items/ssfish/{short}'}
        pretty = ' '.join(w.capitalize() for w in model.split('/')[-1].split('_'))
        entry = {'type': 'legacy', 'custom_model_data': int(e['threshold']),
                 'bedrock_identifier': f'ssfish:{short}', 'display_name': pretty,
                 'bedrock_options': {'icon': icon, 'allow_offhand': True}}
        if item in TOOLS:
            entry['bedrock_options']['display_handheld'] = True
        if short.startswith('potion_fish') or '/potion_fish' in model:
            entry['components'] = {'minecraft:consumable': {'animation': 'drink', 'consume_seconds': 1.6},
                                   'minecraft:food': {'nutrition': 0, 'saturation': 0, 'can_always_eat': True}}
        lst.append(entry)

(out / 'pack/textures').mkdir(parents=True, exist_ok=True)
(out / 'pack/textures/item_texture.json').write_text(json.dumps(
    {'resource_pack_name': 'slayershoals', 'texture_name': 'atlas.items', 'texture_data': texture_data}, indent=1))
(out / 'custom_mappings').mkdir(exist_ok=True)
(out / 'custom_mappings/slayershoals.json').write_text(json.dumps({'format_version': 2, 'items': mappings}, indent=1))
print({k: len(v) for k, v in mappings.items()}, 'textures:', len(texture_data))
