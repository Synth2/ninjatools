"""Ten Tails transformation orb preview (user clip ~/Videos/edit/Replay_2026-11-16_02-18-57...: form -> sealed white
low-poly orb -> shatters into its triangles). Real speed GIF (20 t/s), low 3rd-person camera like the clip.
usage: python3 -I tt_orb_preview.py out.gif"""
import math, random, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 640, 360
FORM, SEAL, SHATTER, DIM_END = 12, 20, 44, 54
R = 1.6                      # orb radius (blocks)
C = np.array([0.0, 1.0, 0.0])
rnd = random.Random(3)


def icosphere(sub=2):
    t = (1 + 5 ** 0.5) / 2
    v = [(-1, t, 0), (1, t, 0), (-1, -t, 0), (1, -t, 0), (0, -1, t), (0, 1, t), (0, -1, -t), (0, 1, -t), (t, 0, -1), (t, 0, 1), (-t, 0, -1), (-t, 0, 1)]
    v = [np.array(p, float) / np.linalg.norm(p) for p in v]
    f = [(0, 11, 5), (0, 5, 1), (0, 1, 7), (0, 7, 10), (0, 10, 11), (1, 5, 9), (5, 11, 4), (11, 10, 2), (10, 7, 6), (7, 1, 8), (3, 9, 4), (3, 4, 2),
         (3, 2, 6), (3, 6, 8), (3, 8, 9), (4, 9, 5), (2, 4, 11), (6, 2, 10), (8, 6, 7), (9, 8, 1)]
    for _ in range(sub):
        nf = []; cache = {}
        def mid(a, b):
            k = tuple(sorted((a, b)))
            if k not in cache:
                m = v[a] + v[b]; v.append(m / np.linalg.norm(m)); cache[k] = len(v) - 1
            return cache[k]
        for a, b, c in f:
            ab, bc, ca = mid(a, b), mid(b, c), mid(c, a)
            nf += [(a, ab, ca), (b, bc, ab), (c, ca, bc), (ab, bc, ca)]
        f = nf
    return [np.array([v[a], v[b], v[c]]) for a, b, c in f]


TRIS = icosphere(1)                      # 80 faces: low-poly like the clip
# like the clip: a few faces punch out first (holes), the rest break off over ~0.6 s and mostly drop and drift
SHARD = [dict(delay=rnd.uniform(0, 1.5) if i % 6 == 0 else rnd.uniform(3, 13), spin=np.array([rnd.uniform(-1, 1) for _ in range(3)]) * 0.35,
              out=rnd.uniform(0.02, 0.07), up=rnd.uniform(-0.01, 0.04), hole=(i % 6 == 0)) for i in range(len(TRIS))]
INWARD = [dict(a=rnd.uniform(0, 2 * math.pi), r=rnd.uniform(3, 6), y=rnd.uniform(0, 3), s=rnd.uniform(0.3, 0.7)) for _ in range(26)]
TENDRILS = [dict(a=rnd.uniform(0, 2 * math.pi), r=rnd.uniform(0.8, 2.2), h=rnd.uniform(1.5, 3.5), ph=rnd.uniform(0, 6)) for _ in range(12)]


def cam(eye, look):
    eye = np.array(eye, float); f = np.array(look, float) - eye; f /= np.linalg.norm(f)
    r = np.cross(f, [0, 1, 0]); r /= np.linalg.norm(r); u = np.cross(r, f)
    return eye, f, r, u


def proj(c, p, fov=60):
    eye, f, r, u = c
    d = np.asarray(p, float) - eye; z = d @ f
    if z < 0.05:
        return None
    k = (W / 2) / math.tan(math.radians(fov) / 2)
    return (W / 2 + (d @ r) / z * k, H / 2 - (d @ u) / z * k, z)


def rot(v, axis, ang):
    axis = axis / (np.linalg.norm(axis) + 1e-9)
    return v * math.cos(ang) + np.cross(axis, v) * math.sin(ang) + axis * (axis @ v) * (1 - math.cos(ang))


def frame(c, t, form_done):
    img = Image.new('RGB', (W, H), (120, 165, 220)); d = ImageDraw.Draw(img, 'RGBA')
    hz = proj(c, c[0] + c[1] * 200 * np.array([1, 0, 1]))
    hy = min(max(hz[1] if hz else H / 2, 0), H)
    d.rectangle([0, hy, W, H], fill=(170, 160, 140))
    # the player (new form once the orb is sealed)
    feet, head = proj(c, (0, 0, 0)), proj(c, (0, 1.9, 0))
    w = (feet[1] - head[1]) * 0.25
    d.rectangle([head[0] - w, head[1], head[0] + w, feet[1]], fill=(225, 225, 232) if t >= SEAL else (200, 120, 90))
    light = np.array([0.4, 0.8, -0.4]); light /= np.linalg.norm(light)
    if t < FORM:
        k = t / FORM
        for td in TENDRILS:                       # black tendrils bursting up, curling in
            pts = []
            for s in np.linspace(0, 1, 9):
                rr = td['r'] * (1 - 0.6 * s * k)
                a = td['a'] + 0.8 * s + math.sin(t * 0.6 + td['ph'] + s * 4) * 0.25
                p = proj(c, (rr * math.cos(a), td['h'] * s * min(1, k * 1.6), rr * math.sin(a)))
                if p:
                    pts.append(p[:2])
            if len(pts) > 2:
                d.line(pts, fill=(8, 6, 12, 255), width=int(9 - 4 * k))
        for sd in INWARD:                         # light-purple triangles flying in onto the shell
            rr = sd['r'] * (1 - k) + R * k; a = sd['a'] + k * 2.0
            p = np.array([rr * math.cos(a), sd['y'] * (1 - k) + (C[1] + (sd['y'] / 3 - 0.5) * R) * k, rr * math.sin(a)])
            pts = [proj(c, p + np.array([math.cos(sd['a'] + j * 2.1), math.sin(j * 2.1 + t), math.sin(sd['a'] + j * 2.1)]) * sd['s'] * 0.5) for j in range(3)]
            if all(pts):
                d.polygon([q[:2] for q in pts], fill=(200, 160, 255, 230))
    # the orb: whole while sealed, its triangles flying apart while it shatters
    if FORM <= t < SHATTER:
        faces = []
        for i, tri in enumerate(TRIS):
            sh = SHARD[i]; age = t - SEAL - sh['delay']
            pts = tri * R + C
            if t < FORM + 3:
                pts = C + (pts - C) * (1.25 - 0.25 * (t - FORM) / 3)        # snaps shut
            if age > 0:
                cen = pts.mean(0); n = (cen - C) / np.linalg.norm(cen - C)
                if sh['hole'] and age > 1.5:
                    continue                                               # punched out: a hole
                move = n * sh['out'] * age + np.array([0, sh['up'] * age - 0.009 * age * age, 0])
                scale = max(0.0, 1 - age / 26)
                pts = np.array([cen + rot(p - cen, sh['spin'], age * 0.25) * scale for p in pts]) + move
                if scale <= 0:
                    continue
            P = [proj(c, p) for p in pts]
            if not all(P):
                continue
            n = np.cross(pts[1] - pts[0], pts[2] - pts[0]); n /= np.linalg.norm(n) + 1e-9
            if (pts.mean(0) - c[0]) @ n > 0 and age <= 0:
                continue                                                    # back faces of the closed orb
            shade = 0.82 + 0.18 * abs(n @ light)
            col = tuple(int(255 * shade) for _ in range(3))
            faces.append((np.mean([q[2] for q in P]), [q[:2] for q in P], col))
        for _, poly, col in sorted(faces, key=lambda f: -f[0]):
            d.polygon(poly, fill=col + (255,), outline=(205, 205, 212, 255))
    if t < FORM:                                                        # purple screen tint while it forms
        img = Image.blend(img, Image.new('RGB', (W, H), (110, 40, 170)), 0.55)
    elif SHATTER <= t < DIM_END:                                        # brief dim after
        img = Image.blend(img, Image.new('RGB', (W, H), (0, 0, 0)), 0.35 * (1 - (t - SHATTER) / (DIM_END - SHATTER)))
    return img


def main(out):
    c = cam((2.2, 0.6, 5.5), (0, 1.3, 0))
    frames = []
    for t in range(DIM_END + 6):
        im = frame(c, t, t >= FORM)
        ImageDraw.Draw(im).text((8, 6), "t=%d  %s" % (t, "forming" if t < FORM else "sealed" if t < SEAL else "shatter" if t < SHATTER else "end"), fill=(255, 255, 0))
        frames.append(im)
    frames[0].save(out, save_all=True, append_images=frames[1:], duration=50, loop=0)
    strip = Image.new('RGB', (W * 3, H * 2))
    for i, t in enumerate((5, 11, 16, 24, 30, 38)):
        strip.paste(frames[t].resize((W, H)), ((i % 3) * W, (i // 3) * H))
    strip.save(out.replace('.gif', '_strip.png'))


main(sys.argv[1])
