"""Offline preview of the plain Rasenshuriken blast: a sphere wound with thin white wind bands (user reference: banded cyan-white wind ball).
Usage: python3 rasenshuriken_blast_preview.py out.png   (frames at several ages, camera slightly above, inside-out not shown)"""
import math, random, sys
from PIL import Image, ImageDraw, ImageFilter

W = H = 420

def rot_x(p, a):
    x, y, z = p
    return (x, y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a))

def project(p, cam_el=0.35, dist=4.2):
    x, y, z = rot_x(p, cam_el)
    k = dist / (dist + z)
    return (W / 2 + x * k * 150, H / 2 - y * k * 150), z

def frame(age, bands=22, seed=3):
    rnd = random.Random(seed)
    img = Image.new('RGBA', (W, H), (92, 150, 70, 255))
    d = ImageDraw.Draw(img, 'RGBA')
    # sky-ish backdrop noise
    for _ in range(40):
        x, y = rnd.randint(0, W), rnd.randint(0, H)
        d.ellipse([x - 30, y - 30, x + 30, y + 30], fill=(70 + rnd.randint(0, 30), 130 + rnd.randint(0, 30), 60, 60))
    R = 1.0
    # body: cyan-white gradient sphere
    body = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    bd = ImageDraw.Draw(body, 'RGBA')
    c, _ = project((0, 0, 0))
    pr = 150 * 4.2 / 4.2
    for i in range(40, 0, -1):
        t = i / 40
        rr = pr * t
        a = int(70 * (1 - t) + 40)
        col = (int(150 + 100 * (1 - t)), int(225 + 30 * (1 - t)), 255, a)
        bd.ellipse([c[0] - rr, c[1] - rr, c[0] + rr, c[1] + rr], fill=col)
    img = Image.alpha_composite(img, body)
    layer = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer, 'RGBA')
    segs = []
    for i in range(bands):
        phi = math.radians(-78 + 156 * i / (bands - 1))
        rho = R * math.cos(phi)
        y0 = R * math.sin(phi)
        tilt = 0.10 * math.sin(age * 0.11 + i * 1.7)
        speed = (0.07 + 0.05 * ((i * 7) % 5) / 5) * (1 if i % 2 else -1)
        width = 1.2 + 2.6 * ((i * 13) % 7) / 7
        # gaps: 2 arcs with random gaps
        n = 3
        base = rnd.random() * 6.28
        for k in range(n):
            a0 = base + k * 6.28 / n + age * speed
            span = 6.28 / n * (0.55 + 0.35 * rnd.random())
            pts = []
            for s in range(14):
                th = a0 + span * s / 13
                p = (rho * math.cos(th), y0 + rho * math.sin(th) * math.sin(tilt), rho * math.sin(th))
                pr_, z = project(p)
                pts.append((pr_, z))
            for (p0, z0), (p1, z1) in zip(pts, pts[1:]):
                front = z0 < 0
                alpha = 235 if front else 70
                ld.line([p0, p1], fill=(255, 255, 255, alpha), width=int(width * (1.0 if front else 0.6)))
    # loose big arcs outside, like the reference's trailing wind
    for k in range(3):
        rad = 1.18 + 0.12 * k
        a0 = age * (0.05 + 0.02 * k) + k * 2.1
        tl = 0.5 + 0.3 * k
        pts = []
        for s in range(30):
            th = a0 + 2.4 * s / 29
            p = (rad * math.cos(th), 0.35 * k * math.sin(th) * 0.2 + rad * math.sin(th) * math.sin(tl) * 0.5, rad * math.sin(th) * math.cos(tl))
            pts.append(project(p)[0])
        ld.line(pts, fill=(255, 255, 255, 190), width=5 - k)
    layer = layer.filter(ImageFilter.GaussianBlur(0.6))
    img = Image.alpha_composite(img, layer)
    return img.convert('RGB')

if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else 'blast_preview.png'
    ages = [4, 12, 30, 60]
    sheet = Image.new('RGB', (W * len(ages), H))
    for i, a in enumerate(ages):
        sheet.paste(frame(a), (i * W, 0))
    sheet.save(out)
    print('wrote', out)
