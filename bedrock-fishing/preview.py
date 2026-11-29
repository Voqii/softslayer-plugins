#!/usr/bin/env python3
"""Side-by-side preview: Java subtitle (true positions) vs the Bedrock tile row the plugin would send.
Usage: preview.py <java pack zip> <build dir> <out.png>"""
import io, json, sys, zipfile
from pathlib import Path
from PIL import Image, ImageDraw

pack, b, outp = zipfile.ZipFile(sys.argv[1]), Path(sys.argv[2]), sys.argv[3]
tb = json.loads((b / 'table.json').read_text())
T = tb['T']
sheets = {}


def cell(cp):
    pg = cp >> 8
    if pg not in sheets:
        sheets[pg] = Image.open(b / f'pack/font/glyph_{pg:02X}.png').convert('RGBA')
    im = sheets[pg]; C = im.width // 16; i = cp & 255
    return im.crop(((i % 16) * C, (i // 16) * C, (i % 16) * C + C, (i // 16) * C + C))


def bedrock_row(cps, H=48, gap=0):
    cells = []
    for cp in cps:
        c = cell(cp); bb = c.getbbox()
        w = bb[2] if bb else 0
        s = H / c.height
        cells.append(c.crop((0, 0, w, c.height)).resize((max(1, round(w * s)), H), Image.NEAREST))
    W = sum(c.width + gap for c in cells)
    row = Image.new('RGBA', (max(W, 1), H), (0, 0, 0, 0)); x = 0
    for c in cells:
        row.alpha_composite(c, (x, 0)); x += c.width + gap
    return row


def tiles_for(bar, ovs):
    """ovs: list of (char hex, java x relative to bar start) in draw order -> list of codepoints"""
    cols = tb['bars'][bar]['cols']; out = []
    for col in range(cols):
        key = f'{bar}|{col}'
        for o, x in ovs:
            s = (x + T // 2) // T
            p = col - s
            if 0 <= p < tb['overlays'][o]:
                key += f'|{o}:{p}'
        out.append(tb['tiles'].get(key, tb['tiles'][f'{bar}|{col}']))
    return out


def font(name):
    j = json.loads(pack.read(f'assets/customfishing/font/{name}.json')); g = {}
    for p in j['providers']:
        ns, path = p['file'].split(':', 1)
        img = Image.open(io.BytesIO(pack.read(f'assets/{ns}/textures/{path}'))).convert('RGBA')
        for ch in p['chars']:
            g[f'{ord(ch):x}'] = (img, p['height'], p['ascent'])
    return g


DEF = font('default')


def java(bar, ovs, scale=3):
    items = [(bar, 0)] + ovs
    top = min(-DEF[c][2] for c, _ in items); bot = max(-DEF[c][2] + DEF[c][1] for c, _ in items)
    W = 260
    im = Image.new('RGBA', (W * scale, (bot - top) * scale), (0, 0, 0, 0))
    for c, x in items:
        img, h, asc = DEF[c]; s = h / img.height * scale
        g = img.resize((round(img.width * s), round(img.height * s)), Image.NEAREST)
        im.alpha_composite(g, (int(x * scale), (-asc - top) * scale))
    return im.crop(im.getbbox())


cases = [
    ('accurate click, bar 1, pointer at 30', 'b002', [('b001', 2 + 30)]),
    ('accurate click, bar 1, pointer at 101', 'b002', [('b001', 2 + 101)]),
    ('accurate click, rainbow, pointer at 64', 'b00b', [('b001', 2 + 64)]),
    ('hold, easy zone at 40, pointer at 20', 'b00c', [('b012', 4 + 40), ('b001', 3 + 20)]),
    ('hold, easy zone at 40, pointer inside at 60', 'b00c', [('b012', 4 + 40), ('b001', 3 + 60)]),
    ('tension, fish at 165', 'b011', [('b00d', 2 + 165)]),
    ('tension, struggling fish at 90', 'b011', [('b00e', 2 + 90)]),
]
rows = []
for title, bar, ovs in cases:
    rows.append((title, java(bar, ovs), bedrock_row(tiles_for(bar, ovs)), bedrock_row(tiles_for(bar, ovs), gap=2)))
W = max(max(j.width, r.width, g.width) for _, j, r, g in rows) + 40
H = sum(j.height + r.height + g.height + 70 for _, j, r, g in rows) + 20
c = Image.new('RGBA', (W, H), (52, 64, 80, 255)); d = ImageDraw.Draw(c); y = 10
for title, j, r, g in rows:
    d.text((20, y), title + '   (Java / Bedrock / Bedrock if the client adds a gap between glyphs)', fill=(255, 255, 255)); y += 16
    c.alpha_composite(j, (20, y)); y += j.height + 8
    c.alpha_composite(r, (20, y)); y += r.height + 8
    c.alpha_composite(g, (20, y)); y += g.height + 30
c.save(outp)
print(outp, c.size)
