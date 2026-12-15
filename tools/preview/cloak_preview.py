"""Draws the beast cloak parts (quads from CloakDump) on a plain player figure, front / side / back / 3-4 views, one row
per beast, so the parts can be checked without the game. Usage: python3 -I cloak_preview.py quads.txt textures_dir out.png"""
import math
import sys

import numpy as np
from PIL import Image, ImageDraw

quads_path, tex_dir, out_path = sys.argv[1:]
BOXES = [  # player + cloak, pixels, y down: (x0, y0, z0, x1, y1, z1, attached to)
    (-4.4, -8.4, -4.4, 4.4, 0.4, 4.4, "head"), (-4.4, -0.4, -2.4, 4.4, 12.4, 2.4, "body"),
    (-8.4, -0.4, -2.4, -3.6, 12.4, 2.4, "body"), (3.6, -0.4, -2.4, 8.4, 12.4, 2.4, "body"),
    (-4.3, 11.6, -2.4, 0.3, 24.4, 2.4, "body"), (-0.3, 11.6, -2.4, 4.3, 24.4, 2.4, "body")]


def box_quads(b):
    x0, y0, z0, x1, y1, z1, _ = b
    c = [(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
    faces = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
    return [[c[i] for i in f] for f in faces]


quads = {}
for line in open(quads_path):
    p = line.split()
    if len(p) != 14:
        continue
    t = int(p[0])
    v = [tuple(map(float, p[2 + i * 3:5 + i * 3])) for i in range(4)]
    quads.setdefault(t, []).append(v)


def colour(t):
    im = Image.open("%s/b%d_l2.png" % (tex_dir, t)).convert("RGB").crop((0, 0, 512, 512)).resize((1, 1))
    return np.array(im.getpixel((0, 0)), dtype=float)


VIEWS = [("front", 180), ("side", 90), ("back", 0), ("3/4 back", 35)]
S = 7  # px per model pixel
W, H = 46 * S, 48 * S
light = np.array([0.4, -0.8, -0.45])
light /= np.linalg.norm(light)
rows = sorted(quads)
img = Image.new("RGB", (W * len(VIEWS), H * len(rows)), (40, 40, 40))
d = ImageDraw.Draw(img)
for r, t in enumerate(rows):
    base = colour(t)
    for c, (name, yaw) in enumerate(VIEWS):
        a = math.radians(yaw)
        polys = []
        for q, col in [(q, base * 0.75) for b in BOXES for q in box_quads(b)] + [(q, np.minimum(255, base * 1.15 + 30)) for q in quads[t]]:
            pts = []
            for x, y, z in q:
                # model y down -> up; turn round y by yaw; view along +z.
                X = x * math.cos(a) + z * math.sin(a)
                Z = -x * math.sin(a) + z * math.cos(a)
                pts.append((X, -y, Z))
            p = np.array(pts)
            n = np.cross(p[1] - p[0], p[2] - p[0])
            ln = np.linalg.norm(n)
            if ln < 1e-6:
                continue
            n /= ln
            shade = 0.45 + 0.55 * abs(float(n @ light))
            polys.append((p[:, 2].mean(), [(W * c + W / 2 + X * S, H * r + H * 0.62 - Y * S) for X, Y, _ in p], tuple(int(v) for v in col * shade)))
        for _, pp, col in sorted(polys, key=lambda k: k[0]):
            d.polygon(pp, fill=col, outline=(20, 20, 20))
        d.text((W * c + 6, H * r + 6), "%d %s" % (t, name), fill=(255, 255, 255))
img.save(out_path)
print(out_path)
