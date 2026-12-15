"""Obito Ten Tails forms v2 preview: ShinobiCraft's bare-torso model + spikes with the reference-styled textures
(tools/ten_tails/obito_v2.py), head recoloured to match, skirt of overlapping ragged panels.
usage: python3 -I obito_v2_preview.py <quads.txt> <SC textures dir> <v2 dir> <out.png>"""
import math, sys
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, __import__('os').path.dirname(__file__))
import tex_render as tr

qpath, scdir, v2, out = sys.argv[1:]
Q = tr.load_quads(qpath)
T = lambda f: np.asarray(Image.open(f).convert('RGBA'), float) / 255
BODY = T(v2 + '/tt_body_v2.png'); SKIRT = T(v2 + '/tt_skirt_v2.png'); HELM = T(scdir + '/rinnesharinganhelmet.png')
SHADOW, MID, LIT = np.array([112, 114, 122]) / 255, np.array([192, 194, 200]) / 255, np.array([236, 237, 241]) / 255   # white-grey (anime/manga), not the fan art lighting


def recolour_head(h):
    h = h.copy(); s = h.shape[1] // 64
    face = h[8 * s:16 * s, 8 * s:16 * s]
    face[int(1.6 * s):int(4.3 * s), int(2.7 * s):int(5.3 * s)] = face[int(0.9 * s), int(0.9 * s)]   # no third eye
    L = h[..., :3].mean(-1); m = (h[..., 3] > 0.1) & (L > 0.45)
    m[:, 32 * s:] = False   # the whole head box (all 6 faces)...
    m[:8 * s, 24 * s:] = False   # ...but not the Rinnegan eye layer (unused corner 24..32 x 0..8)
    k = np.clip((L[m] - 0.45) / 0.55, 0, 1)[:, None]
    h[m, :3] = MID + (LIT - MID) * k
    return h


def panels(seed, top=10.5, n=14):
    rng = np.random.default_rng(seed)
    q = []
    for k in range(n):
        a = 2 * math.pi * k / n + rng.uniform(-0.08, 0.08)
        ring = 1.0 if k % 2 else 1.12          # alternate inner / outer layer so they overlap
        cx, cz = 4.4 * ring * math.cos(a), 2.6 * ring * math.sin(a)
        nx, nz = math.cos(a) / 4.4, math.sin(a) / 2.6
        nn = math.hypot(nx, nz); nx, nz = nx / nn, nz / nn       # outward normal of the waist ellipse
        tx, tz = -nz, nx                                          # along the waist
        w0, w1 = 1.9, 2.7 + rng.uniform(0, 0.6)
        L = 14.0 + rng.uniform(-1.0, 1.0)
        tilt = math.radians(14 + rng.uniform(0, 8))
        bx, by, bz = cx + nx * L * math.sin(tilt), top + L * math.cos(tilt), cz + nz * L * math.sin(tilt)
        u0 = rng.uniform(0, 0.7); u1 = u0 + 0.3
        P = np.array([[cx - tx * w0, top, cz - tz * w0], [cx + tx * w0, top, cz + tz * w0],
                      [bx + tx * w1, by, bz + tz * w1], [bx - tx * w1, by, bz - tz * w1]])
        UV = np.array([[u0, 0], [u1, 0], [u1, 1], [u0, 1]])
        q.append(np.hstack([P, UV]))
    return q


def bare_parts(p):
    return not (p.startswith('body/robe') or 'robeRightArm' in p or 'robeLeftArm' in p or 'backSpikes' in p)


body = tr.pick(Q, 'robe', bare_parts)
spikes = [q * np.array([1.3, 1.3, 1.3, 1, 1]) + np.array([0, -0.8, 0, 0, 0]) for q in tr.pick(Q, 'robe', lambda p: 'backSpikes' in p)]
head = tr.pick(Q, 'dojutsu', lambda p: p in ('head', 'highlight'))
horns = tr.pick(Q, 'dojutsu', lambda p: p.startswith('head/crown/'))
h1 = recolour_head(HELM)
rows = [("OBITO FORM 1  v2 (textures styled from your ref)", [(body, BODY, 1), (spikes, BODY, 1), (head, h1, 1), (horns, h1, 1), (panels(1), SKIRT, 1)]),
        ("OBITO FORM 2  v2", [(tr.pick(Q, 'robe', lambda p: bare_parts(p)), BODY, 1), (head, h1, 1), (horns, h1, 1),
                               (panels(2), np.concatenate([SKIRT[..., :3] * 0.45, SKIRT[..., 3:]], -1), 1)])]
CW, CH, TOP = 300, 400, 24
sheet = Image.new('RGB', (CW * 4, (CH + TOP) * len(rows)), (30, 30, 34)); d = ImageDraw.Draw(sheet)
for r, (name, layers) in enumerate(rows):
    d.text((10, r * (CH + TOP) + 6), name, fill=(255, 210, 120))
    sph = []
    if r == 1:
        sph = [(x, 2.6 + 0.08 * x * x, -2.75, 0.62, (18, 18, 20)) for x in (-3.4, -2.05, -0.7, 0.7, 2.05, 3.4)]
        sph += [(13 * math.sin(math.radians(-115 + 230 * k / 5)), -1 - 13 * math.cos(math.radians(-115 + 230 * k / 5)), 6, 2.1, (30, 28, 34)) for k in range(6)]
    for c, yaw in enumerate((0, 40, 90, 180)):
        sheet.paste(tr.draw(layers, yaw, pitch=10, scale=7.6, size=(CW, CH), spheres=sph, centre=(0, 5, 0)), (c * CW, r * (CH + TOP) + TOP))
sheet.save(out)
print('saved', out)
