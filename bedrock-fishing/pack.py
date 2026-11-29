#!/usr/bin/env python3
"""Finish the Bedrock pack in <build>/pack (manifest + icon) and zip it to <build>/SlayerShoals-Bedrock.mcpack.
Bedrock clients cache packs by uuid+version, so the version is bumped from the build time every run."""
import json, sys, time, uuid, zipfile
from pathlib import Path
from PIL import Image

b = Path(sys.argv[1])
p = b / 'pack'
t = time.gmtime()
# each part must fit in 16 bits (Bedrock rejects the pack with a 'Block' error otherwise): [yy, mmdd, hhmm]
ver = [int(time.strftime('%y', t)), int(time.strftime('%m%d', t)), int(time.strftime('%H%M', t))]
ns = uuid.UUID('6b1f3c1e-5a0e-4c41-9a51-50f7ad5e0b0a')
manifest = {
    'format_version': 2,
    'header': {'name': 'SoftSlayer Fishing', 'description': 'Slayer Shoals fish, rods and minigames for Bedrock',
               'uuid': str(uuid.uuid5(ns, 'header')), 'version': ver, 'min_engine_version': [1, 21, 0]},
    'modules': [{'type': 'resources', 'uuid': str(uuid.uuid5(ns, 'resources')), 'version': ver}],
}
(p / 'manifest.json').write_text(json.dumps(manifest, indent=1))
icon = p / 'textures/items/ssfish/fish_tuna_fish.png'
if icon.exists():
    Image.open(icon).convert('RGBA').resize((128, 128), Image.NEAREST).save(p / 'pack_icon.png')
out = b / 'SlayerShoals-Bedrock.mcpack'
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
    for f in sorted(p.rglob('*')):
        if f.is_file():
            z.write(f, f.relative_to(p).as_posix())
print(out, ver)
