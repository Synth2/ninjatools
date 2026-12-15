"""Renders WoodPreview dumps: python3 -I wood_preview.py blocks.txt out.png camx camy camz lookx looky lookz [people x,y,z;...]"""
import math
import sys
from PIL import Image, ImageDraw

COL = {0: (196, 160, 112), 1: (92, 70, 46), 2: (214, 186, 140), 3: (232, 228, 210), 4: (30, 22, 16),
       5: (88, 64, 40), 6: (96, 112, 44), 7: (190, 104, 112), 8: (226, 150, 170), 9: (236, 196, 90), 10: (80, 92, 40),
       100: (60, 60, 200), 101: (200, 40, 40)}
SHADE = {(0, 1, 0): 1.0, (0, -1, 0): 0.5, (1, 0, 0): 0.8, (-1, 0, 0): 0.7, (0, 0, 1): 0.85, (0, 0, -1): 0.65}


def main():
    blocks = {}
    for line in open(sys.argv[1]):
        x, y, z, k, t = map(int, line.split())
        blocks[(x, y, z)] = k
    cam = tuple(map(float, sys.argv[3:6]))
    look = tuple(map(float, sys.argv[6:9]))
    if len(sys.argv) > 9:
        for i, p in enumerate(sys.argv[9].split(';')):
            x, y, z = map(int, p.split(','))
            for dy in (0, 1):
                blocks[(x, y + dy, z)] = 100 + i
    W, H = 1400, 900
    f = [look[i] - cam[i] for i in range(3)]
    fl = math.sqrt(sum(c * c for c in f)); f = [c / fl for c in f]
    r = [-f[2], 0, f[0]]; rl = math.sqrt(sum(c * c for c in r)); r = [c / rl for c in r]
    u = [r[1] * f[2] - r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1] - r[1] * f[0]]
    focal = W * 0.75

    def proj(p):
        d = [p[i] - cam[i] for i in range(3)]
        z = sum(d[i] * f[i] for i in range(3))
        if z < 0.5:
            return None
        return (W / 2 - sum(d[i] * r[i] for i in range(3)) / z * focal, H / 2 - sum(d[i] * u[i] for i in range(3)) / z * focal, z)

    faces = []
    for (x, y, z), k in blocks.items():
        for n, s in SHADE.items():
            if (x + n[0], y + n[1], z + n[2]) in blocks:
                continue
            c = (x + 0.5 + n[0] * 0.5, y + 0.5 + n[1] * 0.5, z + 0.5 + n[2] * 0.5)
            if sum((cam[i] - c[i]) * n[i] for i in range(3)) <= 0:
                continue
            ax = [i for i in range(3) if n[i] == 0]
            pts = []
            for a, b in ((-0.5, -0.5), (0.5, -0.5), (0.5, 0.5), (-0.5, 0.5)):
                p = list(c); p[ax[0]] += a; p[ax[1]] += b
                q = proj(p)
                if q is None:
                    break
                pts.append(q)
            if len(pts) < 4:
                continue
            depth = sum(q[2] for q in pts) / 4
            col = tuple(int(v * s) for v in COL.get(k, (255, 0, 255)))
            faces.append((depth, [(q[0], q[1]) for q in pts], col))
    img = Image.new('RGB', (W, H), (150, 180, 210))
    d = ImageDraw.Draw(img)
    # Ground grid at y = 0.
    for g in range(-60, 61, 4):
        for a0, b0, a1, b1 in ((g, -60, g, 60), (-60, g, 60, g)):
            p0 = proj((a0, 0, b0)); p1 = proj((a1, 0, b1))
            if p0 and p1:
                d.line([p0[:2], p1[:2]], fill=(120, 150, 110))
    faces.sort(key=lambda t: -t[0])
    for _, pts, col in faces:
        d.polygon(pts, fill=col, outline=tuple(max(0, v - 30) for v in col))
    img.save(sys.argv[2])
    print(len(blocks), 'blocks,', len(faces), 'faces')


if __name__ == '__main__':
    main()
