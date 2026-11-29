"""Software preview of the jet engine model using Minecraft's face/UV conventions (no game client here).
Writes preview/engine.png (3 angles) and preview/engine.gif (animated flames), preview/rainbow.png."""
import json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.abspath(__file__))
PACK = os.path.join(ROOT, 'pack')
OUT = os.path.join(ROOT, 'preview')
os.makedirs(OUT, exist_ok=True)

mdl = json.load(open(f'{PACK}/assets/boats/models/item/jet_engine.json'))


def load_tex(ref):
    ns, path = ref.split(':')
    return Image.open(f'{PACK}/assets/{ns}/textures/{path}.png').convert('RGBA')


TEX = {k: load_tex(v) for k, v in mdl['textures'].items()}


def frame(img, f):
    n = img.height // img.width
    f %= max(1, n)
    return img.crop((0, f * img.width, img.width, (f + 1) * img.width))


def default_uv(face, a, b):
    x1, y1, z1 = a; x2, y2, z2 = b
    return {'north': [16 - x2, 16 - y2, 16 - x1, 16 - y1], 'south': [x1, 16 - y2, x2, 16 - y1],
            'east': [16 - z2, 16 - y2, 16 - z1, 16 - y1], 'west': [z1, 16 - y2, z2, 16 - y1],
            'up': [x1, z1, x2, z2], 'down': [x1, 16 - z2, x2, 16 - z1]}[face]


def face_corners(face, a, b):
    """Corners in texture order: (u0,v0) top-left, (u1,v0) top-right, (u1,v1), (u0,v1)."""
    x1, y1, z1 = a; x2, y2, z2 = b
    return {
        'north': [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)],
        'south': [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)],
        'east': [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)],
        'west': [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)],
        'up': [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)],
        'down': [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)],
    }[face]


NORMALS = {'north': (0, 0, -1), 'south': (0, 0, 1), 'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
SHADE = {'up': 1.0, 'down': 0.5, 'north': 0.8, 'south': 0.8, 'east': 0.6, 'west': 0.6}


def rot_mat(axis, ang):
    c, s = math.cos(math.radians(ang)), math.sin(math.radians(ang))
    return {'x': np.array([[1, 0, 0], [0, c, -s], [0, s, c]]),
            'y': np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]]),
            'z': np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])}[axis]


def quads(fr):
    """All texel quads: (3D corners[4], rgba, shade_on, emissive)."""
    out = []
    for el in mdl['elements']:
        a, b = el['from'], el['to']
        R = None
        if 'rotation' in el:
            r = el['rotation']; R = (rot_mat(r['axis'], r['angle']), np.array(r['origin'], float))
        for face, fd in el['faces'].items():
            uv = fd.get('uv') or default_uv(face, a, b)
            tex = frame(TEX[fd['texture'][1:]], fr)
            cs = [np.array(c, float) for c in face_corners(face, a, b)]
            # flat faces of zero-thickness planes still count
            u0, v0, u1, v1 = uv
            nu = max(1, int(round(abs(u1 - u0)))); nv = max(1, int(round(abs(v1 - v0))))
            for i in range(nu):
                for j in range(nv):
                    tu = u0 + (u1 - u0) * (i + 0.5) / nu; tv = v0 + (v1 - v0) * (j + 0.5) / nv
                    px = tex.getpixel((min(15, int(tu)), min(15, int(tv))))
                    if px[3] < 128:
                        continue
                    def P(s, t):
                        top = cs[0] + (cs[1] - cs[0]) * s
                        bot = cs[3] + (cs[2] - cs[3]) * s
                        return top + (bot - top) * t
                    q = [P(i / nu, j / nv), P((i + 1) / nu, j / nv), P((i + 1) / nu, (j + 1) / nv), P(i / nu, (j + 1) / nv)]
                    n = np.array(NORMALS[face], float)
                    if R is not None:
                        q = [R[0] @ (p - R[1]) + R[1] for p in q]
                        n = R[0] @ n
                    out.append((q, px, face, el.get('shade', True), el.get('light_emission', 0), n))
    return out


def render(fr, yaw, pitch, size=420, scale=11):
    img = Image.new('RGBA', (size, size), (40, 44, 52, 255))
    d = ImageDraw.Draw(img)
    Ry = rot_mat('y', yaw); Rx = rot_mat('x', pitch)
    M = Rx @ Ry
    centre = np.array([8, 7, 16], float)
    items = []
    for q, px, face, sh, em, n in quads(fr):
        pts = [M @ (p - centre) for p in q]
        nn = M @ n
        depth = sum(p[2] for p in pts) / 4
        k = SHADE[face] if sh and not em else 1.0
        if em:
            k = 1.0
        col = tuple(int(c * k) for c in px[:3])
        poly = [(size / 2 + p[0] * scale, size / 2 - p[1] * scale) for p in pts]
        items.append((depth, poly, col))
    items.sort(key=lambda t: t[0])  # far first (camera looks down -z, bigger z = nearer)
    for _, poly, col in items:
        d.polygon(poly, fill=col)
    return img


if __name__ == '__main__':
    views = [(-140, 20), (-60, 25), (180, 5)]  # 3/4 rear, 3/4 front, straight from behind
    imgs = [render(0, y, p) for y, p in views]
    sheet = Image.new('RGBA', (420 * 3, 420))
    for i, im in enumerate(imgs):
        sheet.paste(im, (420 * i, 0))
    sheet.save(f'{OUT}/engine.png')
    frames = [render(f, -115, 18, 360, 9).convert('P', palette=Image.ADAPTIVE) for f in range(12)]
    frames[0].save(f'{OUT}/engine.gif', save_all=True, append_images=frames[1:], duration=50, loop=0)
    # rainbow vs vanilla texture sheet
    a = Image.open(f'{ROOT}/ref/pale_oak.png').convert('RGBA') if os.path.exists(f'{ROOT}/ref/pale_oak.png') else None
    b = Image.open(f'{PACK}/assets/minecraft/textures/entity/boat/pale_oak.png').convert('RGBA')
    s = Image.new('RGBA', (128 * 4 * 2 + 16, 64 * 4), (40, 44, 52, 255))
    if a: s.paste(a.resize((512, 256), Image.NEAREST), (0, 0), a.resize((512, 256), Image.NEAREST))
    bb = b.resize((512, 256), Image.NEAREST); s.paste(bb, (528, 0), bb)
    s.save(f'{OUT}/rainbow.png')
    print('ok')
