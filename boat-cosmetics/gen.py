"""Generates the boat cosmetics resource pack (MC 26.3, pack format 97).

  pack/                      the resource pack folder
  BoatCosmetics-pack.zip     zipped pack

Contents
  boats:jet_engine   item model (item_model component) - blocky jet engine with animated flames,
                     meant to ride on a boat inside an item_display
  rainbow boat       re-texture of the vanilla pale oak boat (+ chest boat), vanilla shape kept
"""
import json, os, random, shutil, zipfile, colorsys
from PIL import Image

ROOT = os.path.dirname(os.path.abspath(__file__))
PACK = os.path.join(ROOT, 'pack')
NS = 'boats'
CLIENT = os.path.join(ROOT, 'ref', 'client.jar')  # vanilla 26.3 client jar, for the boat textures
RAINBOW_WOOD = 'pale_oak'  # which vanilla boat type the rainbow skin replaces

rnd = random.Random(7)


def put(path, data):
    full = os.path.join(PACK, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    if isinstance(data, Image.Image):
        data.save(full)
    elif isinstance(data, (dict, list)):
        with open(full, 'w') as f:
            json.dump(data, f, indent=2)
    else:
        with open(full, 'wb') as f:
            f.write(data)


def clamp(c):
    return tuple(max(0, min(255, int(v))) for v in c)


def shade(c, k):
    return clamp((c[0] * k, c[1] * k, c[2] * k) + tuple(c[3:]))

# ------------------------------------------------------------------ textures (16x16, vanilla style)

def tex_body():
    """Gunmetal casing: panel seams, rivets, a red racing band."""
    im = Image.new('RGBA', (16, 16))
    base = (92, 96, 106)
    for y in range(16):
        for x in range(16):
            k = 1.0 + rnd.uniform(-0.06, 0.06)
            if y in (0, 15):
                k *= 0.7            # rounded edge darkening
            elif y in (1, 2):
                k *= 1.18           # top highlight
            c = shade(base + (255,), k)
            if x in (5, 11):
                c = shade(base + (255,), 0.62)  # panel seams
            if 7 <= x <= 8:
                c = clamp((178 * k, 38 * k, 34 * k, 255))  # racing band
            im.putpixel((x, y), c)
    for (x, y) in [(2, 4), (2, 11), (13, 4), (13, 11)]:
        im.putpixel((x, y), (168, 172, 180, 255))
        im.putpixel((x, y + 1), (52, 54, 60, 255))
    return im


def tex_intake():
    """Front: dark ring with a fan."""
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = (dx * dx + dy * dy) ** 0.5
            if r > 7.2:
                c = (70, 72, 80)
            elif r > 6.0:
                c = (130, 134, 142)       # lip
            elif r < 1.6:
                c = (190, 190, 196)       # spinner
            elif r > 4.6:
                c = (38, 40, 46)          # dark gap
            elif r > 3.4:
                c = (96, 100, 108)        # inner ring
            else:
                c = (54, 56, 64)          # hub
            if 1.6 < r < 6.0 and (abs(dx) < 0.6 or abs(dy) < 0.6):
                c = (110, 114, 124)       # 4 fan spokes
            im.putpixel((x, y), clamp(c + (255,)))
    return im


def tex_nozzle():
    """Heat-blued exhaust cone: steel -> purple -> straw going back."""
    im = Image.new('RGBA', (16, 16))
    bands = [(118, 120, 128), (104, 98, 126), (92, 78, 128), (120, 84, 110),
             (160, 112, 84), (186, 146, 86), (150, 118, 70), (84, 70, 58)]
    for y in range(16):
        for x in range(16):
            c = bands[min(7, x // 2)]
            k = 1.0 + rnd.uniform(-0.05, 0.05)
            if y in (0, 15):
                k *= 0.7
            im.putpixel((x, y), shade(c + (255,), k))
    return im


def tex_exhaust():
    """Back face: glowing hot ring around a white core."""
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = (dx * dx + dy * dy) ** 0.5
            if r > 7.2:
                c = (60, 50, 46)
            elif r > 5.6:
                c = (110, 70, 52)
            elif r > 4.0:
                c = (255, 120, 30)
            elif r > 2.2:
                c = (255, 200, 70)
            else:
                c = (255, 248, 210)
            im.putpixel((x, y), clamp(c + (255,)))
    return im


def tex_trim():
    """Dark steel for the fins and mounting strut."""
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            k = 1.0 + rnd.uniform(-0.07, 0.07)
            if x in (0, 15) or y in (0, 15):
                k *= 0.75
            im.putpixel((x, y), shade((58, 60, 68, 255), k))
    return im


FLAME_FRAMES = 12


def tex_flame():
    """Animated flame, FLAME_FRAMES frames of 16x16 stacked vertically.
    u = 0 is the nozzle end (hot, white/yellow), u = 15 the tip (red, ragged). v = 8 is the centre line.
    """
    im = Image.new('RGBA', (16, 16 * FLAME_FRAMES), (0, 0, 0, 0))
    ramp = [(255, 252, 228), (255, 240, 150), (255, 212, 80), (255, 168, 40),
            (250, 120, 28), (226, 76, 22), (180, 42, 20)]
    fr = random.Random(11)
    for f in range(FLAME_FRAMES):
        # flame length and per-column wobble change every frame
        length = 12 + fr.randint(-2, 3)
        wob = [fr.uniform(-0.8, 0.8) for _ in range(16)]
        for u in range(16):
            t = u / max(1, length)
            if t > 1.0:
                continue
            half = 6.8 * (1 - t) ** 0.8 + 0.6 + wob[u] * 0.6   # half-height of the flame at this column
            centre = 7.5 + wob[(u + 3) % 16] * t * 1.5
            for v in range(16):
                d = abs(v - centre) / half
                if d > 1.0:
                    continue
                heat = (1 - d) * (1 - t * 0.85)          # 1 = hottest
                if fr.random() < 0.10 * t and d > 0.5:
                    continue                              # ragged holes near the edges/tip
                i = int((1 - heat) * (len(ramp) - 1) + fr.uniform(-0.4, 0.4))
                i = max(0, min(len(ramp) - 1, i))
                im.putpixel((u, f * 16 + v), ramp[i] + (255,))
        # stray embers past the tip
        for _ in range(2):
            u = fr.randint(length, 15)
            v = fr.randint(4, 11)
            im.putpixel((u, f * 16 + v), (255, 150, 40, 255))
    return im

# ------------------------------------------------------------------ model
# Units are pixels (16 = 1 block); centre of the block (8,8,8) is the display entity's origin.
# The engine points along +Z: intake at z=0, exhaust at z=15, flames from z=15 back to z=31.


def box(frm, to, tex, faces=None, uv=None, **extra):
    faces = faces or ['north', 'south', 'east', 'west', 'up', 'down']
    out = {'from': frm, 'to': to, 'faces': {}}
    for f in faces:
        t = tex[f] if isinstance(tex, dict) else tex
        face = {'texture': '#' + t}
        if uv and f in uv:
            face['uv'] = uv[f]
        out['faces'][f] = face
    out.update(extra)
    return out


def model():
    E = []
    side_uv = {'east': [0, 3, 16, 13], 'west': [0, 3, 16, 13], 'up': [3, 0, 13, 16], 'down': [3, 0, 13, 16]}
    # casing: two overlapping boxes give an octagon-ish round body
    E.append(box([4, 3.5, 1], [12, 10.5, 12], {'north': 'intake', 'south': 'trim', 'east': 'body', 'west': 'body',
                                                'up': 'body', 'down': 'body'}, uv=side_uv))
    E.append(box([4.5, 3, 1.01], [11.5, 11, 11.99], {'north': 'intake', 'south': 'trim', 'east': 'body',
                                                     'west': 'body', 'up': 'body', 'down': 'body'}, uv=side_uv))
    # intake lip, slightly bigger, at the front
    E.append(box([3.5, 2.5, 0], [12.5, 11.5, 1.5], {'north': 'intake', 'south': 'trim', 'east': 'trim', 'west': 'trim',
                                                     'up': 'trim', 'down': 'trim'}))
    # exhaust cone: steps down in two pieces
    E.append(box([4.5, 3.5, 12], [11.5, 10.5, 14], {'north': 'nozzle', 'south': 'exhaust', 'east': 'nozzle',
                                                     'west': 'nozzle', 'up': 'nozzle', 'down': 'nozzle'},
                 uv={'east': [0, 2, 8, 14], 'west': [0, 2, 8, 14], 'up': [0, 0, 8, 16], 'down': [0, 0, 8, 16]}))
    E.append(box([5, 4, 14], [11, 10, 15.5], {'north': 'nozzle', 'south': 'exhaust', 'east': 'nozzle',
                                              'west': 'nozzle', 'up': 'nozzle', 'down': 'nozzle'},
                 uv={'east': [8, 2, 16, 14], 'west': [8, 2, 16, 14], 'up': [8, 0, 16, 16], 'down': [8, 0, 16, 16]},
                 light_emission=10))
    # tail fin on top and two side fins
    E.append(box([7.5, 11, 6], [8.5, 14, 12], 'trim'))
    E.append(box([1.5, 6.5, 7], [3.5, 7.5, 12], 'trim'))
    E.append(box([12.5, 6.5, 7], [14.5, 7.5, 12], 'trim'))
    # mounting strut under the engine (sits on the boat's back seat)
    E.append(box([6.5, 0, 4], [9.5, 3.5, 9], 'trim'))

    # flames: three crossed planes (0, +45, -45 around the engine axis) from the nozzle backwards.
    # West face: u runs +z, so uv as-is puts u=0 (hot end) at the nozzle. East face runs -z, so flip u.
    for ang in (0, 45, -45):
        el = {'from': [8, 1, 15.5], 'to': [8, 13, 31.5],
              'shade': False, 'light_emission': 15,
              'faces': {'west': {'texture': '#flame', 'uv': [0, 0, 16, 16]},
                        'east': {'texture': '#flame', 'uv': [16, 0, 0, 16]}}}
        if ang:
            el['rotation'] = {'origin': [8, 7, 15.5], 'axis': 'z', 'angle': ang}
        E.append(el)
    # short white-hot core plane, inside the bigger flames
    E.append({'from': [8, 4.5, 15.5], 'to': [8, 9.5, 22], 'shade': False, 'light_emission': 15,
              'rotation': {'origin': [8, 7, 15.5], 'axis': 'z', 'angle': 22.5},
              'faces': {'west': {'texture': '#flame', 'uv': [0, 4, 5, 12]},
                        'east': {'texture': '#flame', 'uv': [5, 4, 0, 12]}}})

    t = lambda n: f'{NS}:item/jet/{n}'
    return {
        'textures': {'body': t('body'), 'intake': t('intake'), 'nozzle': t('nozzle'), 'exhaust': t('exhaust'),
                     'trim': t('trim'), 'flame': t('flame'), 'particle': t('body')},
        'elements': E,
        'display': {
            'gui': {'rotation': [25, -135, 0], 'translation': [0, 0, 0], 'scale': [0.62, 0.62, 0.62]},
            'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.7, 0.7, 0.7]},
            'fixed': {'rotation': [0, 90, 0], 'translation': [0, 0, 0], 'scale': [1.0, 1.0, 1.0]},
            'head': {'rotation': [0, 0, 0], 'translation': [0, 4, 0], 'scale': [1.0, 1.0, 1.0]},
            'thirdperson_righthand': {'rotation': [0, 90, 0], 'translation': [0, 3, 3], 'scale': [0.75, 0.75, 0.75]},
            'thirdperson_lefthand': {'rotation': [0, 90, 0], 'translation': [0, 3, 3], 'scale': [0.75, 0.75, 0.75]},
            'firstperson_righthand': {'rotation': [0, 110, 0], 'translation': [2, 2, 0], 'scale': [0.8, 0.8, 0.8]},
            'firstperson_lefthand': {'rotation': [0, 70, 0], 'translation': [-2, 2, 0], 'scale': [0.8, 0.8, 0.8]},
        },
    }

# ------------------------------------------------------------------ rainbow boat


RAINBOW = [(228, 52, 52), (240, 140, 40), (244, 214, 56), (84, 196, 72), (56, 156, 226), (92, 84, 214), (178, 76, 206)]


def rainbow(src):
    """Paints the vanilla OAK grain (its brightness, contrast-stretched) in pixel rainbow stripes.
    Hull panels get diagonal 7-colour stripes; the two paddles get one colour each."""
    im = src.convert('RGBA')
    px = [(x, y) for y in range(im.height) for x in range(im.width) if im.getpixel((x, y))[3]]
    lums = {p: sum(w * c for w, c in zip((0.3, 0.59, 0.11), im.getpixel(p)[:3])) for p in px}
    lo, hi = min(lums.values()), max(lums.values())
    out = Image.new('RGBA', im.size, (0, 0, 0, 0))
    for (x, y) in px:
        n = (lums[(x, y)] - lo) / max(1, hi - lo)      # 0 = darkest grain, 1 = lightest
        if x < 62:
            col = RAINBOW[((x + y) // 6) % 7]
        else:
            col = RAINBOW[4] if y < 18 else RAINBOW[0]
        k = 0.45 + 0.75 * n
        out.putpixel((x, y), clamp((col[0] * k, col[1] * k, col[2] * k, im.getpixel((x, y))[3])))
    return out


# ------------------------------------------------------------------ build


def build():
    shutil.rmtree(PACK, ignore_errors=True)
    put('pack.mcmeta', {'pack': {'description': 'Boat cosmetics: jet engine + rainbow boat',
                                 'min_format': 97, 'max_format': [97, 1]}})
    base = f'assets/{NS}/textures/item/jet/'
    put(base + 'body.png', tex_body())
    put(base + 'intake.png', tex_intake())
    put(base + 'nozzle.png', tex_nozzle())
    put(base + 'exhaust.png', tex_exhaust())
    put(base + 'trim.png', tex_trim())
    put(base + 'flame.png', tex_flame())
    put(base + 'flame.png.mcmeta', {'animation': {'frametime': 1}})
    put(f'assets/{NS}/models/item/jet_engine.json', model())
    put(f'assets/{NS}/items/jet_engine.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/jet_engine'}})
    # Boat-mounted version: held by an invisible villager riding in the back seat. A mob passenger is turned
    # with the boat by the driver's own client every frame (an item_display is not), and a villager's crossed
    # arms never animate, so the held item stays locked to the boat. The villager renders held items with the
    # GROUND transform; this one cancels the arm pose and places the engine at scale 1.5, 0.9 up, 0.3 back.
    put(f'assets/{NS}/models/item/jet_engine_mount.json', {
        'parent': f'{NS}:item/jet_engine',
        'display': {'ground': {'rotation': [0, 180, 0], 'translation': [0, -4.10, -10.86], 'scale': [1.402, 1.402, 1.402]}},
    })
    put(f'assets/{NS}/items/jet_engine_mount.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/jet_engine_mount'}})

    z = zipfile.ZipFile(CLIENT)
    import io
    for kind in ('boat', 'chest_boat'):
        src = Image.open(io.BytesIO(z.read(f'assets/minecraft/textures/entity/{kind}/oak.png')))  # oak has the best grain
        put(f'assets/minecraft/textures/entity/{kind}/{RAINBOW_WOOD}.png', rainbow(src))

    zp = os.path.join(ROOT, 'BoatCosmetics-pack.zip')
    if os.path.exists(zp):
        os.remove(zp)
    with zipfile.ZipFile(zp, 'w', zipfile.ZIP_DEFLATED) as out:
        for dp, _, files in os.walk(PACK):
            for fn in sorted(files):
                full = os.path.join(dp, fn)
                out.write(full, os.path.relpath(full, PACK))
    print('wrote', zp)


if __name__ == '__main__':
    build()
