#!/usr/bin/env python3
"""Bedrock (Geyser) side of ResourcePackSlayer, part 2: CustomFishing minigame bars as Bedrock font tiles.

Java draws a minigame bar as one subtitle: the bar image, then negative-space characters to step back, then the
pointer / judgment area / fish image on top. Bedrock text can't step backwards, so instead every bar is cut into
T-pixel columns and each column is pre-drawn as its own glyph, once plain and once for every overlay piece that
can land on it (overlays snap to the column grid). The BedrockFishing plugin rebuilds a Bedrock player's subtitle
as a row of those glyphs.

Writes <out>/pack/font/glyph_XX.png and <out>/table.json (key -> codepoint, read by the plugin).
Usage: glyphs.py <java pack zip> <CustomFishing contents/minigame dir> <out dir>
"""
import hashlib, io, json, math, sys, zipfile
from pathlib import Path
import yaml
from PIL import Image

pack, mgdir, out = zipfile.ZipFile(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
FIRST_PAGE = 0xE5          # glyph pages E5.. (E0/E1 are vanilla Bedrock button icons)
W = 48                     # column (tile) width in Java pixels: Bedrock leaves 1 sheet pixel after every glyph,
                           # so wide tiles = few seams
S = 4                      # overlay position step in Java pixels (pointer / judgment area / fish precision)
C = 64                     # cell size (1024px sheets). Bedrock draws a cell at a fixed height, so a bigger cell with
K = 1                      # the same art = smaller on screen (32px cells at k=2 were ~4x too big on an iPad)


def font(name):
    j = json.loads(pack.read(f'assets/customfishing/font/{name}.json'))
    g = {}
    for p in j['providers']:
        if p.get('type') != 'bitmap':
            continue
        ns, path = p['file'].split(':', 1)
        img = Image.open(io.BytesIO(pack.read(f'assets/{ns}/textures/{path}'))).convert('RGBA')
        for ch in p['chars']:
            g[ch] = {'img': img, 'h': p['height'], 'asc': p['ascent']}
    return g


DEF, ICONS = font('default'), font('icons')


def jw(gl):  # drawn width in Java px (actual glyph width * scale)
    bb = gl['img'].getbbox()
    return (bb[2] if bb else 0) * gl['h'] / gl['img'].height


def adv(gl):  # vanilla BitmapProvider advance
    return int(0.5 + jw(gl)) + 1


# ---- which bars / overlays the minigame configs actually use
games = {}  # bar char -> {'type', 'overlays': [[chars drawn first], [chars drawn second]]}
for f in sorted(mgdir.glob('*.yml')):
    for name, g in (yaml.safe_load(f.read_text(encoding='utf-8')) or {}).items():
        if not isinstance(g, dict) or 'subtitle' not in g or not isinstance(g['subtitle'], dict):
            continue
        t, s = g.get('game-type'), g['subtitle']
        if s.get('font', 'customfishing:default') != 'customfishing:default' or 'bar' not in s:
            continue
        e = games.setdefault(s['bar'], {'type': t, 'layers': [set(), set()]})
        if t == 'accurate_click':
            e['layers'][0].add(s['pointer'])
        elif t == 'hold':
            e['layers'][0].add(s['judgment-area']); e['layers'][1].add(s['pointer'])
        elif t == 'tension':
            e['layers'][0].add(s['fish']); e['layers'][0].update(s.get('struggling-fish', []))
        else:
            print('skip game type', t, name, file=sys.stderr)

# ---- glyph sheets: one page = 16x16 cells. k = sheet pixels per Java pixel, C = cell size.
pages = {}       # page byte -> (C, Image)
next_slot = {}   # C -> (page, index)
page_order = [FIRST_PAGE]
by_hash = {}


def alloc(C):
    pg, i = next_slot.get(C, (None, 256))
    if i >= 256:
        pg = max(pages) + 1 if pages else FIRST_PAGE
        assert pg <= 0xF7, 'out of private-use pages (F8 = CustomFishing offset chars)'
        pages[pg] = (C, Image.new('RGBA', (16 * C, 16 * C), (0, 0, 0, 0)))
        i = 0
    next_slot[C] = (pg, i + 1)
    return pg, i


def put(cell, C):
    h = hashlib.sha1(cell.tobytes() + bytes([C])).hexdigest()
    if h in by_hash:
        return by_hash[h]
    pg, i = alloc(C)
    pages[pg][1].paste(cell, ((i % 16) * C, (i // 16) * C))
    cp = (pg << 8) | i
    by_hash[h] = cp
    return cp


def scaled(gl, k):
    s = gl['h'] / gl['img'].height * k
    im = gl['img']
    return im.resize((max(1, round(im.width * s)), max(1, round(im.height * s))), Image.NEAREST)


def edge_mark(cell, w):
    # Bedrock sizes a glyph by its outermost visible columns: keep both edge columns non-empty so every tile
    # has the same width. Bedrock Wiki's spacing trick uses 5-10% opacity, so use alpha 20 (~8%): barely visible
    px = cell.load()
    for x in (0, w - 1):
        if not any(px[x, y][3] >= 20 for y in range(cell.height)):
            px[x, cell.height // 2] = (0, 0, 0, 20)


table = {'W': W, 'S': S, 'bars': {}, 'overlays': {}, 'adv': {}, 'tiles': {}, 'icons': {}}
for ch, gl in DEF.items():
    table['adv'][f'{ord(ch):x}'] = adv(gl)

for bar, e in games.items():
    layers = [sorted(l) for l in e['layers']]
    allch = [bar] + [c for l in layers for c in l]
    top = min(-DEF[c]['asc'] for c in allch)
    bot = max(-DEF[c]['asc'] + DEF[c]['h'] for c in allch)
    band = bot - top
    k = K
    assert band * k <= C, (bar, band)
    pad = int(C - band * k) // 2
    cols = math.ceil(jw(DEF[bar]) / W)
    ow = {c: math.ceil(jw(DEF[c])) for l in layers for c in l}
    imgs = {c: scaled(DEF[c], k) for c in allch}
    table['bars'][f'{ord(bar):x}'] = {'cols': cols, 'type': e['type']}
    for c, n in ow.items():
        table['overlays'][f'{ord(c):x}'] = n
    tw = int(W * k)
    # overlay offsets (in S steps from the column's left edge) that put part of the overlay inside the column
    offs = {c: [o for o in range(1 - (ow[c] + S - 1) // S, W // S) if o * S < W and o * S + ow[c] > 0] for c in ow}

    def tile(col, ovs):
        full = Image.new('RGBA', ((cols + 2) * tw + 256 * 4, C), (0, 0, 0, 0))
        x0 = 128  # room for overlays hanging off the left edge
        def draw(c, xj):
            full.alpha_composite(imgs[c], (x0 + round(xj * k), round((-DEF[c]['asc'] - top) * k) + pad))
        draw(bar, 0)
        for c, off in ovs:
            draw(c, col * W + off * S)
        cell = Image.new('RGBA', (C, C), (0, 0, 0, 0))
        cell.paste(full.crop((x0 + col * tw, 0, x0 + col * tw + tw, C)), (0, 0))
        edge_mark(cell, tw)
        key = f'{ord(bar):x}|{col}' + ''.join(f'|{ord(c):x}:{p}' for c, p in ovs)
        table['tiles'][key] = put(cell, C)

    for col in range(cols):
        tile(col, [])
        opts0 = [(c, o) for c in layers[0] for o in offs[c]]
        opts1 = [(c, o) for c in layers[1] for o in offs[c]]
        for a in opts0:
            tile(col, [a])
        for b in opts1:
            tile(col, [b])
            for a in opts0:
                tile(col, [a, b])

# title icons (progress / strain): one glyph each, 26px art at k=2 in a 64 cell
for ch, gl in ICONS.items():
    im = scaled(gl, 2)
    cell = Image.new('RGBA', (C, C), (0, 0, 0, 0))
    cell.alpha_composite(im, ((C - im.width) // 2, (C - im.height) // 2))
    table['icons'][f'{ord(ch):x}'] = put(cell, C)

# ---- fixed sprite page for our own minigames (DDR / Dino Bedrock mode). Slots are hard-coded in those plugins.
SPRITE_PAGE = 0xE4
UNIFONT = {}
for line in open(Path(sys.argv[0]).parent / 'src/unifont_all_no_pua-17.0.01.hex'):
    cp, hx = line.strip().split(':')
    UNIFONT[int(cp, 16)] = hx


def uni(cp, color, scale=2):
    hx = UNIFONT[cp]; w = len(hx) // 4  # 16 rows
    im = Image.new('RGBA', (w, 16), (0, 0, 0, 0)); px = im.load()
    for y in range(16):
        row = int(hx[y * w // 4:(y + 1) * w // 4], 16)
        for x in range(w):
            if row >> (w - 1 - x) & 1:
                px[x, y] = color
    return im.resize((w * scale, 16 * scale), Image.NEAREST)


def rgb(h):
    h = h.lstrip('#'); return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


SC = 64
sprite_page = Image.new('RGBA', (16 * SC, 16 * SC), (0, 0, 0, 0))


def slot(i, cell, w):
    edge_mark(cell, w)
    big = Image.new('RGBA', (SC, SC), (0, 0, 0, 0)); big.paste(cell, (0, (SC - 32) // 2))
    sprite_page.paste(big, ((i % 16) * SC, (i // 16) * SC))


def blank(w):
    return Image.new('RGBA', (32, 32), (0, 0, 0, 0))


# DDR (one glyph per track cell, all 24px wide so the line never changes width)
DDR_COLORS = ['#c77dff', '#4cc9f0', '#80ed99', '#ff6b6b']   # left, down, up, right
DDR_ARROWS = [0x2190, 0x2193, 0x2191, 0x2192]
dot = blank(24); dot.alpha_composite(uni(0xB7, rgb('#555555')), (4, 0)); slot(0, dot, 24)
for d in range(4):
    for i, col in ((1 + d, DDR_COLORS[d]), (5 + d, '#ffffff')):
        c = blank(24); c.alpha_composite(uni(DDR_ARROWS[d], rgb(col)), (4, 0)); slot(i, c, 24)
slot(9, blank(24), 24)
for i, col in enumerate(['#aaaaaa', '#ffaa00', '#55ff55', '#ff5555']):    # idle, perfect, good, miss
    for j, ch in enumerate((0x5B, 0x5D)):
        c = blank(12); g = uni(ch, rgb(col)); c.alpha_composite(g, (12 - g.width if j == 0 else 0, 0))
        slot(10 + i + 4 * j, c, 12)

# Dino: 16px tiles (4 Java px); sprites are 32px = 2 tiles. 32 = empty air, 33 = empty ground,
# 34 + sprite*4 + part*2 + ground: sprites runner, duck, cactus, bird, high bird, cloud, runner hit, duck hit
DINO = [(0x1F996, '#e0e0e0'), (0x1F996, '#e0e0e0'), (0x1F335, '#6fcf6f'), (0x1F426, '#e0b070'),
        (0x1F985, '#d08060'), (0x1F325, '#6c7a96'), (0x1F996, '#ff4040'), (0x1F996, '#ff4040')]
GROUND = rgb('#8a8a8a')


def ground(c):
    for x in range(16):
        c.putpixel((x, 30), GROUND); c.putpixel((x, 31), GROUND)
    return c


slot(32, blank(16), 16)
slot(33, ground(blank(16)), 16)
for si, (cp, col) in enumerate(DINO):
    g = uni(cp, rgb(col))
    if si in (1, 7):  # duck: squash to the bottom half
        g = g.resize((g.width, g.height // 2), Image.NEAREST)
        full = Image.new('RGBA', (32, 32), (0, 0, 0, 0)); full.alpha_composite(g, (0, 16)); g = full
    for part in range(2):
        for gr in range(2):
            c = blank(16)
            if gr:
                ground(c)
            c.alpha_composite(g.crop((part * 16, 0, part * 16 + 16, 32)), (0, 0))
            slot(34 + si * 4 + part * 2 + gr, c, 16)
pages[SPRITE_PAGE] = (SC, sprite_page)

(out / 'pack/font').mkdir(parents=True, exist_ok=True)
for old in (out / 'pack/font').glob('glyph_*.png'):
    old.unlink()
for pg, (C, im) in pages.items():
    im.save(out / f'pack/font/glyph_{pg:02X}.png')
(out / 'table.json').write_text(json.dumps(table, separators=(',', ':')))
print('bars', {f'{ord(b):x}': (v['type'], len(v['layers'][0]), len(v['layers'][1])) for b, v in games.items()})
print('tiles', len(table['tiles']), 'unique glyphs', len(by_hash), 'pages', [f'{p:02X}:{c}' for p, (c, _) in pages.items()])
