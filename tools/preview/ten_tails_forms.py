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

quads_path, tdir, out = (sys.argv[1:] + [None, None, None])[:3]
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


def pyramid(base, half_w, half_d, tip):
    """4-sided pointed spike: square base centred at base (half sizes along x / z), tip point. Triangles = quads with the tip twice."""
    b = np.array(base, float); t = np.array(tip, float)
    c = [b + [-half_w, 0, -half_d], b + [half_w, 0, -half_d], b + [half_w, 0, half_d], b + [-half_w, 0, half_d]]
    q = []
    for i in range(4):
        q.append(np.hstack([np.array([c[i], c[(i + 1) % 4], t, t]), np.zeros((4, 2))]))
    q.append(np.hstack([np.array(c), np.zeros((4, 2))]))
    return q


def hair_cap(back_to=-1.0):
    """White cap hugging the head: top + back + sides down to the ears, slightly bigger than the head."""
    return (box(-4.45, -8.45, -4.45, 4.45, -7.9, 4.45) + box(-4.45, -8.45, 1.5, 4.45, back_to, 4.45)
            + box(-4.45, -8.45, -2.0, -4.1, -4.5, 4.45) + box(4.1, -8.45, -2.0, 4.45, -4.5, 4.45))


def tuft(x, y, z, dx, dy, dz, w=1.5):
    """One spiky strand from a point on the cap, pointing along (dx, dy, dz)."""
    return pyramid((x, y, z), w, w, (x + dx, y + dy, z + dz))


def obito_hair():
    """Short messy spikes, mostly up and back, uneven heights (refs: Obito forms 1/2)."""
    q = hair_cap()
    rng = np.random.default_rng(34)
    for k in range(22):
        x = rng.uniform(-3.6, 3.6); z = rng.uniform(-3.4, 4.0)
        front = z < -1.5
        up = (1.8 if front else 2.8) + rng.uniform(0, 1.8)
        back = (0.6 if front else 1.6) + (z + 3.5) * 0.45 + rng.uniform(0, 1.0)
        q += tuft(x, -8.3, z, x * 0.45 + rng.uniform(-0.9, 0.9), -up, back, rng.uniform(1.0, 1.5))
    for k in range(7):    # back of the head sticking out
        x = rng.uniform(-3.6, 3.6); y = rng.uniform(-7.5, -3.5)
        q += tuft(x, y, 4.3, x * 0.3 + rng.uniform(-0.6, 0.6), rng.uniform(-1.4, 0.4), 2.2 + rng.uniform(0, 1.2), rng.uniform(1.0, 1.4))
    for x in (-3.0, -1.2, 0.8, 2.8):   # short fringe over the forehead
        q += tuft(x, -8.1, -4.25, rng.uniform(-0.8, 0.8), 1.2 + rng.uniform(0, 1.0), -0.5, 0.9)
    return q


def madara_mane():
    """Big wild mane (ref): cap, top swept back, long uneven locks down to the waist, big volume out to the sides."""
    q = hair_cap(back_to=2.0)
    rng = np.random.default_rng(9)
    for k in range(14):           # top, swept back
        x = rng.uniform(-3.8, 3.8); z = rng.uniform(-3.0, 2.0)
        q += tuft(x, -8.3, z, x * 0.4 + rng.uniform(-0.8, 0.8), -1.8 - rng.uniform(0, 1.6), 3.0 + rng.uniform(0, 2.0), rng.uniform(1.2, 1.8))
    for k in range(26):           # long locks falling down the back, fanning out
        x = rng.uniform(-4.4, 4.4); y = rng.uniform(-8.0, -1.0)
        q += tuft(x, y, 4.5, x * 0.55 + rng.uniform(-1.5, 1.5), 9.0 + rng.uniform(0, 8.0), 1.5 + rng.uniform(0, 2.5), rng.uniform(1.4, 2.3))
    for side in (-1, 1):          # side volume flaring out and down
        for k in range(7):
            y = rng.uniform(-8.0, -1.0)
            q += tuft(side * 4.4, y, rng.uniform(-1.0, 3.5), side * (2.5 + rng.uniform(0, 2.5)), 2.0 + rng.uniform(0, 5.0), rng.uniform(0, 2.0), rng.uniform(1.2, 1.8))
    for side in (-1, 1):          # long front locks framing the face
        q += tuft(side * 3.9, -8.0, -3.9, side * 1.2, 10.0, -0.3, 1.2)
        q += tuft(side * 3.2, -8.2, -4.0, side * 0.6, 5.0, -0.8, 1.0)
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


def orbs(n=9, r=2.0, R=10.5, cy=2.0, cz=9.0, arc=360.0):
    """Truth-Seeking Orbs floating behind the back: a full ring, or an arc over the head (arc degrees)."""
    if arc >= 360:
        angs = [2 * math.pi * k / n for k in range(n)]
    else:
        angs = [math.radians(-arc / 2 + arc * k / (n - 1)) for k in range(n)]
    return [(R * math.sin(a), cy - R * math.cos(a), cz, r, (30, 28, 34)) for a in angs]


def skirt(colour_seed=1, top_y=10.5, bot_y=24.6, n=28):
    """Long ragged skirt from the waist to the feet, flaring out, jagged hem (refs: Obito forms 1 and 2)."""
    rng = np.random.default_rng(colour_seed)
    q = []
    hem = bot_y - rng.uniform(0, 2.6, n)
    for k in range(n):
        a0, a1 = 2 * math.pi * k / n, 2 * math.pi * (k + 1) / n
        t0 = np.array([4.6 * math.cos(a0), top_y, 2.7 * math.sin(a0)]); t1 = np.array([4.6 * math.cos(a1), top_y, 2.7 * math.sin(a1)])
        b0 = np.array([7.2 * math.cos(a0), hem[k], 5.0 * math.sin(a0)]); b1 = np.array([7.2 * math.cos(a1), hem[(k + 1) % n] if k + 1 < n else hem[0], 5.0 * math.sin(a1)])
        q.append(np.hstack([np.array([t0, t1, b1, b0]), np.zeros((4, 2))]))
        tip = (b0 + b1) / 2; tip[1] = max(hem[k], hem[(k + 1) % n]) + rng.uniform(1.0, 2.4)  # ragged points
        q.append(np.hstack([np.array([b0, b1, tip, tip]), np.zeros((4, 2))]))
    return q


def cracks(tex, seed, count, colour=0.12, region=None):
    """Thin dark crack lines over a texture (refs: cracked grey skin). region = (x0, y0, x1, y1) in 64-units."""
    t = tex.copy(); H, W = t.shape[:2]; s = W // 64
    x0, y0, x1, y1 = region or (0, 0, 64, 64)
    rng = np.random.default_rng(seed)
    w = max(s // 8, 1)
    for _ in range(count):
        x, y = rng.uniform(x0, x1) * s, rng.uniform(y0, y1) * s
        ang = rng.uniform(0, math.pi)
        for _ in range(int(rng.uniform(1.0, 2.5) * s)):
            xi, yi = int(x), int(y)
            if 0 <= yi < H and 0 <= xi < W and t[yi, xi, 3] > 0.1:
                t[yi:yi + w, xi:xi + w, :3] = t[yi:yi + w, xi:xi + w, :3] * 0.3 + colour * 0.7
            ang += rng.uniform(-0.5, 0.5); x += math.cos(ang); y += math.sin(ang)
    return t


def shakujo():
    """Staff with a big ring on top and six small rings hanging inside it (ref: Obito form 2)."""
    q = staff()
    for j in range(6):
        cx = -6.5 + (j - 2.5) * 1.15
        for k in range(8):
            a = 2 * math.pi * k / 8
            q += box(cx + 0.55 * math.cos(a) - 0.18, -19.6 + 1.1 * math.sin(a) - 0.18, -0.18, cx + 0.55 * math.cos(a) + 0.18, -19.6 + 1.1 * math.sin(a) + 0.18, 0.18)
    return q


def crescent_staff():
    """Madara's staff (ref): straight black rod, an open crescent hook on top (gap facing out to the side)."""
    q = box(-7.1, -18, -0.6, -5.9, 27, 0.6)
    for k in range(16):
        a = math.radians(70 + 250 * k / 15)
        x, y = -6.5 + 3.0 * math.cos(a), -21.2 + 3.0 * math.sin(a)
        q += box(x - 0.55, y - 0.55, -0.55, x + 0.55, y + 0.55, 0.55)
    return q


def headband():
    return box(-5.0, -6.3, -5.0, 5.0, -4.5, 5.0)


def mane():
    """Madara's big wild white mane (ref): long slab down the back, wide spiky sides."""
    q = short_hair() + box(-5.6, -8.6, 3.0, 5.6, 13.0, 6.4) + box(-5.6, -7, -2.0, -4.3, 6, 4) + box(4.3, -7, -2.0, 5.6, 6, 4)
    rng = np.random.default_rng(5)
    for k in range(14):
        side = -1 if k % 2 else 1
        y = -7 + k * 1.4
        q += spike(side * 5.2, y, 3.0 + rng.uniform(-1, 1.5), 4.5 + rng.uniform(0, 2.5), 2.0, 20, side * (70 + rng.uniform(0, 30)))
    for x in (-4.5, -2, 0.5, 3, 5):
        q += spike(x, 12.5, 4.8, -4.5, 2.2, 0, 0)
    return q


def black_arms(skin):
    t = skin.copy(); s = t.shape[1] // 64
    t[16 * s:32 * s, 40 * s:56 * s, :3] = 0.07   # right arm
    t[48 * s:64 * s, 32 * s:48 * s, :3] = 0.07   # left arm
    return t


def necklace():
    """Six black magatama across the bare chest (ref: Obito form 2)."""
    return [(x, 2.6 + 0.08 * x * x, -2.75, 0.62, (18, 18, 20)) for x in (-3.4, -2.05, -0.7, 0.7, 2.05, 3.4)]


def collar_spikes():
    return spike(-3.6, 0.6, -1.2, 10, 2.6, -12, -22) + spike(3.6, 0.6, -1.2, 10, 2.6, -12, 22)


def front_open(qs):
    """Drop the faces of the robe that point to the front (-z) so the bare chest shows (open coat)."""
    out = []
    for q in qs:
        n = np.cross(q[1, :3] - q[0, :3], q[2, :3] - q[0, :3])
        if np.linalg.norm(n) > 1e-9 and abs(n[2]) / np.linalg.norm(n) > 0.9 and q[:, 2].mean() < -1.5 and q[:, 1].mean() < 13:
            continue
        out.append(q)
    return out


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
crown = tr.pick(Q, 'dojutsu', lambda p: p.startswith('head/crown/'))  # horns only, not SC's crown band
horn_left = tr.pick(Q, 'dojutsu', lambda p: p.startswith('head/crown/hornLeft'))
big_spikes = [q * np.array([1.3, 1.3, 1.3, 1, 1]) + np.array([0, -0.8, 0, 0, 0]) for q in tr.pick(Q, 'robe', lambda p: 'backSpikes' in p)]

oh = tex_obito(HELM); oh2 = tex_obito(HELM, True)
SKIN_CR = cracks(np.kron(SKIN, np.ones((4, 4, 1))), 11, 160)
ROBE_CR = cracks(ROBE, 12, 260, region=(16, 16, 56, 32))       # bare torso area of madara_jinchuriki.png
body_only = tr.pick(Q, 'robe', lambda p: p == 'body')
coat = tr.pick(Q, 'robe', lambda p: p.startswith('body/robe') or 'robeRightArm' in p or 'robeLeftArm' in p)
oh = cracks(tex_obito(HELM), 13, 12, region=(8, 9, 16, 16)); oh1 = tex_obito(HELM)
PURPLE, INK = (52, 36, 70), (24, 22, 28)
FORMS = [
    ("OBITO - FORM 1  (your ref)", "two Rinnegans, bare cracked torso, big bone spikes on back + shoulders, ripple + 9 magatama on back, long ragged dark purple skirt",
     [(player, SKIN_CR, 1), (body_only, ROBE_CR, 1), (big_spikes, ROBE, 1), (head, oh1, 1), (eyes, oh1, 1), (crown, oh1, 1),
      (skirt(1), PURPLE, 1)], []),
    ("OBITO - FORM 2  (your ref)", "two Rinnegans, no coat, bare cracked chest + 6 magatama necklace, black ragged skirt, ringed staff, 6 orbs, lines on face",
     [(player, SKIN_CR, 1), (body_only, ROBE_CR, 1), 
      (head, oh, 1), (eyes, oh, 1), (crown, oh, 1), (skirt(2, top_y=11.0), INK, 1), (shakujo(), BLACK, 1)],
     necklace() + orbs(6, r=2.1, R=13.0, cy=-1.0, cz=6.0, arc=230)),
    ("MADARA  (your ref)", "3rd stage: two Rinnegans + Rinne Sharingan third eye, robe with black collar + 6 magatama, black arms + pants, horns, crescent staff, 9 orbs",
     [(player, black_arms(SKIN), 1), (robed, ROBE, 1), (head, HELM, 1), (eyes, HELM, 1), (third, HELM, 1),
      (horn_left + mirror_x(horn_left), HELM, 1), (crescent_staff(), BLACK, 1)],
     orbs(9, r=2.1, R=13.0, cy=-1.0, cz=7.0, arc=250)),
]
def main():
    VIEWS = [("front", 0), ("3/4", 40), ("side", 90), ("back", 180)]
    CW, CH, TOP = 300, 400, 34
    sheet = Image.new('RGB', (CW * 4, (CH + TOP) * len(FORMS)), (30, 30, 34))
    d = ImageDraw.Draw(sheet)
    for r, (name, info, layers, sph) in enumerate(FORMS):
        y = r * (CH + TOP)
        d.text((10, y + 4), name, fill=(255, 210, 120)); d.text((10, y + 18), info, fill=(190, 190, 190))
        for c, (vn, yaw) in enumerate(VIEWS):
            im = tr.draw(layers, yaw, pitch=10, scale=7.2, size=(CW, CH), spheres=sph, centre=(0, 2.5, 0))
            sheet.paste(im, (c * CW, y + TOP))
            d.text((c * CW + 8, y + TOP + 6), vn, fill=(150, 150, 150))
    sheet.save(out)
    print('saved', out)


if out:
    main()
