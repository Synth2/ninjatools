"""Ten Tails host forms preview (Obito 1, Obito 2, Madara) on ShinobiCraft's real parts:
ModelSixPathRobe (bare torso + bone spikes / robe) with madara_jinchuriki.png, ModelDojutsu head (pale face, Rinnegan
highlight, crown horns, third eye) with rinnesharinganhelmet.png; hair, staff and Truth-Seeking Orbs are mine.
usage: python3 -I ten_tails_forms.py <ModelDump quads.txt> <SC textures dir> <out.png>"""
import math
import sys
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, __import__('os').path.dirname(__file__))
import tex_render as tr

quads_path, tdir, out = sys.argv[1:]
Q = tr.load_quads(quads_path)
T = lambda f: np.asarray(Image.open(tdir + '/' + f).convert('RGBA'), float) / 255
ROBE = T('madara_jinchuriki.png')
HELM = T('rinnesharinganhelmet.png')
HAIR = (236, 236, 242)
BLACK = (22, 22, 26)


def rot(p, ax, deg, o):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    p = p - o
    i, j = {'x': (1, 2), 'y': (0, 2), 'z': (0, 1)}[ax]
    pi, pj = p[..., i].copy(), p[..., j].copy()
    p[..., i] = pi * c - pj * s; p[..., j] = pi * s + pj * c
    return p + o


def box(x0, y0, z0, x1, y1, z1, rots=(), pivot=None):
    c = np.array([[x, y, z] for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)], float)
    pivot = np.array(pivot if pivot is not None else [(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2], float)
    for ax, deg in rots:
        c = rot(c, ax, deg, pivot)
    faces = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
    return [np.hstack([c[list(f)], np.zeros((4, 2))]) for f in faces]


def spike(x, y, z, length, w, rx, rz, ry=0):
    """A tapering spike of 3 boxes pointing up (-y) from (x, y, z), tilted by rx (back) / rz (side)."""
    q = []
    for k, f in enumerate((1.0, 0.7, 0.4)):
        h = length / 3
        q += box(x - w * f / 2, y - h * (k + 1), z - w * f / 2, x + w * f / 2, y - h * k, z + w * f / 2,
                 rots=[('x', rx), ('z', rz), ('y', ry)], pivot=[x, y, z])
    return q


def short_hair():
    q = box(-4.4, -8.6, -4.4, 4.4, -6.4, 4.4) + box(-4.4, -8.6, 2.0, 4.4, -2.0, 4.6)
    for i, (x, z, rx, rz, L) in enumerate([(-3, -2, -30, -35, 4), (0, -3, -40, 0, 4.5), (3, -2, -30, 35, 4), (-3, 1, 10, -40, 4.5),
                                          (0, 1, 5, 0, 5), (3, 1, 10, 40, 4.5), (-2, 3.5, 45, -20, 5), (2, 3.5, 45, 20, 5), (0, 4, 60, 0, 5)]):
        q += spike(x, -8.2, z, L, 2.6, rx, rz)
    return q


def long_hair():
    q = short_hair() + box(-5.0, -8.4, 3.2, 5.0, 14.0, 6.0) + box(-5.2, -6, -2.5, -4.2, 4, 3.5) + box(4.2, -6, -2.5, 5.2, 4, 3.5)
    for x in (-4, -1.5, 1, 3.5):
        q += spike(x + 0.5, 13.5, 4.6, -4.5, 2.4, 0, 0)  # jagged ends hanging down
    for x, rz in ((-4.8, -25), (4.8, 25)):
        q += spike(x, -5, 0.5, 6, 2.2, 15, rz * 2)
    return q


def staff():
    q = box(-7.1, -18, -0.6, -5.9, 27, 0.6)
    for k in range(14):
        a = 2 * math.pi * k / 14
        q += box(-6.5 + 3.2 * math.cos(a) - 0.45, -21 + 3.2 * math.sin(a) - 0.45, -0.45, -6.5 + 3.2 * math.cos(a) + 0.45, -21 + 3.2 * math.sin(a) + 0.45, 0.45)
    return q


def orbs(n=9, r=2.0, R=10.5, cy=2.0, cz=9.0):
    """A ring of Truth-Seeking Orbs floating behind the back."""
    return [(R * math.sin(2 * math.pi * k / n), cy - R * math.cos(2 * math.pi * k / n), cz, r, (30, 28, 34)) for k in range(n)]


def mirror_x(qs):
    out = []
    for q in qs:
        q = q.copy(); q[:, 0] *= -1; out.append(q)
    return out


def tex_obito(helm, form2=False):
    h = helm.copy()
    H, W = h.shape[:2]; s = W // 64
    face = h[8 * s:16 * s, 8 * s:16 * s]          # front face
    skin = face[int(0.9 * s), int(0.9 * s)].copy()
    face[int(1.6 * s):int(4.3 * s), int(2.7 * s):int(5.3 * s)] = skin  # no third eye
    hl = h[:, :]
    # highlight eyes sit in the hat region: tint the viewer-left one (Obito's right eye) Sharingan red
    ey = slice(int(4.3 * s), int(6.2 * s)); ex = slice(int(28.8 * s), int(31.4 * s))
    e = hl[ey, ex]; m = e[..., 3] > 0.1
    e[..., 0][m] = np.clip(e[..., 0][m] * 1.25 + 0.15, 0, 1); e[..., 1][m] *= 0.25; e[..., 2][m] *= 0.25
    if form2:
        rng = np.random.default_rng(3)
        for _ in range(9):   # black cracks creeping up the face
            x, y = rng.integers(s, 7 * s), 8 * s - 1
            for _ in range(int(2.2 * s)):
                face[max(y, 0):y + max(s // 6, 1), max(x, 0):x + max(s // 6, 1), :3] = 0.08
                y -= 1; x += rng.integers(-1, 2)
    return h


def tex_obito2_robe(robe):
    r = robe.copy(); H, W = r.shape[:2]; s = W // 64
    rng = np.random.default_rng(7)
    for _ in range(140):   # the black of the legs climbing up the bare torso and arms as cracks
        x = rng.integers(16 * s, 56 * s); y = rng.integers(26 * s, 32 * s)
        for _ in range(int(rng.integers(3, 9) * s)):
            if 0 <= y < H and 0 <= x < W and r[y, x, 3] > 0.1:
                r[y:y + max(s // 5, 1), x:x + max(s // 5, 1), :3] = 0.07
            y -= 1; x += rng.integers(-1, 2)
    return r


player = tr.pick(Q, 'player', lambda p: p in ('body', 'right_arm', 'left_arm', 'right_leg', 'left_leg'))
SKIN = np.zeros((64, 64, 4)); SKIN[..., :3] = (0.8, 0.8, 0.82); SKIN[..., 3] = 1
bare = tr.pick(Q, 'robe', lambda p: not (p.startswith('body/robe') or 'robeRightArm' in p or 'robeLeftArm' in p))
robed = tr.pick(Q, 'robe', lambda p: 'backSpikes' not in p)
head = tr.pick(Q, 'dojutsu', lambda p: p == 'head')
eyes = tr.pick(Q, 'dojutsu', lambda p: p == 'highlight')
third = tr.pick(Q, 'dojutsu', lambda p: p == 'forehead')
crown = tr.pick(Q, 'dojutsu', lambda p: p.startswith('head/crown'))
horn_left = tr.pick(Q, 'dojutsu', lambda p: p.startswith('head/crown/hornLeft'))
big_spikes = [q * np.array([1.6, 1.6, 1.6, 1, 1]) + np.array([0, -1.5, 0, 0, 0]) for q in tr.pick(Q, 'robe', lambda p: 'backSpikes' in p)]

oh = tex_obito(HELM); oh2 = tex_obito(HELM, True)
FORMS = [
    ("OBITO - FORM 1", "SC bare torso + bone spikes, uneven horns, Rinnegan + Sharingan, short white hair, staff, 9 orbs",
     [(player, SKIN, 1), (bare, ROBE, 1), (head, oh, 1), (eyes, oh, 1), (crown, oh, 1), (short_hair(), HAIR, 1), (staff(), BLACK, 1)], orbs()),
    ("OBITO - FORM 2  (my guess, need a ref)", "black cracks spreading over body + face, bigger back spikes, no staff",
     [(player, SKIN, 1), (tr.pick(Q, 'robe', lambda p: p == 'body' or p in ('left_arm', 'right_arm', 'left_leg', 'right_leg')), tex_obito2_robe(ROBE), 1),
      (big_spikes, ROBE, 1), (head, oh2, 1), (eyes, oh2, 1), (crown, oh2, 1), (short_hair(), HAIR, 1)], orbs()),
    ("MADARA", "SC robe + magatama, Rinnegan + Rinne Sharingan third eye, two even horns, long white hair, staff, 9 orbs",
     [(player, SKIN, 1), (robed, ROBE, 1), (head, HELM, 1), (eyes, HELM, 1), (third, HELM, 1),
      (horn_left + mirror_x(horn_left), HELM, 1), (long_hair(), HAIR, 1), (staff(), BLACK, 1)], orbs()),
]
VIEWS = [("front", 0), ("3/4", 40), ("side", 90), ("back", 180)]
CW, CH, TOP = 300, 400, 34
sheet = Image.new('RGB', (CW * 4, (CH + TOP) * len(FORMS)), (30, 30, 34))
d = ImageDraw.Draw(sheet)
for r, (name, info, layers, sph) in enumerate(FORMS):
    y = r * (CH + TOP)
    d.text((10, y + 4), name, fill=(255, 210, 120)); d.text((10, y + 18), info, fill=(190, 190, 190))
    for c, (vn, yaw) in enumerate(VIEWS):
        im = tr.draw(layers, yaw, pitch=10, scale=8.5, size=(CW, CH), spheres=sph, centre=(0, 6, 0))
        sheet.paste(im, (c * CW, y + TOP))
        d.text((c * CW + 8, y + TOP + 6), vn, fill=(150, 150, 150))
sheet.save(out)
print('saved', out)
