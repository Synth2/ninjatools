"""Pick sheet of distinct Lava Release Rasenshuriken concepts (offline, additive on a dark ground, camera slightly above).
A eruption, B flame wall ring, C lava fireball, D molten blade burst, E the ball (molten pinwheel). Usage: python3 lava_concepts.py out.png"""
import math, random, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

W, H = 560, 400
GX, GY = 280, 330   # ground centre of the effect

def canvas():
    img = np.zeros((H, W, 3), float)
    for y in range(H):
        t = y / H
        img[y, :, :] = (10 + 14 * t, 10 + 14 * t, 20 + 14 * t)
    return img

def add(img, layer, gain=1.0):
    img += np.asarray(layer, float) * gain

def layer_from(draw_fn, blur=0.0):
    im = Image.new('RGB', (W, H), (0, 0, 0)); d = ImageDraw.Draw(im, 'RGB'); draw_fn(d)
    if blur: im = im.filter(ImageFilter.GaussianBlur(blur))
    return im

def glow(img, x, y, r, col, a=1.0):
    ys, xs = np.ogrid[:H, :W]
    d2 = ((xs - x) ** 2 + (ys - y) ** 2) / (r * r)
    g = np.exp(-d2 * 3.0) * a * 0.10
    for c in range(3): img[:, :, c] += g * col[c] * 255

def ground_ring(img, rx=190, ry=48, col=(255, 110, 25), a=0.9, w=5):
    def f(d):
        d.ellipse([GX - rx, GY - ry, GX + rx, GY + ry], outline=tuple(int(c * a) for c in col), width=w)
    add(img, layer_from(f, 2.0), 0.45); add(img, layer_from(f, 0.5), 0.5)

def pool(img, rx=170, ry=42):
    glow(img, GX, GY, rx * 0.9, (255, 80, 12), 0.7)

def concept_A(rnd):
    img = canvas(); pool(img); ground_ring(img)
    # geyser column
    for i in range(70):
        t = i / 69
        y = GY - 10 - t * 250
        w = 38 * (1 - t) ** 0.7 + 8
        glow(img, GX + 6 * math.sin(t * 9), y, w, (255, 150 + 90 * (1 - t), 40 + 120 * (1 - t) ** 2), 0.22)
    # arcing blobs
    for i in range(90):
        ang = rnd.uniform(0, 2 * math.pi); sp = rnd.uniform(60, 190); h = rnd.uniform(110, 260)
        t = rnd.random()
        x = GX + math.cos(ang) * sp * t * 1.0
        y = GY - 4 * h * t * (1 - t) + math.sin(ang) * sp * t * 0.25
        glow(img, x, y, rnd.uniform(5, 10), (255, rnd.randint(110, 200), 40), 0.9)
    return img

def concept_B(rnd):
    img = canvas(); pool(img); ground_ring(img, a=1.0, w=6)
    def flames(d):
        for i in range(70):
            a = 2 * math.pi * i / 70 + rnd.uniform(-.03, .03)
            bx = GX + math.cos(a) * 185; by = GY + math.sin(a) * 46
            h = rnd.uniform(60, 130) * (0.6 + 0.4 * math.sin(a * 3 + 1) ** 2)
            sway = rnd.uniform(-14, 14)
            d.polygon([(bx - 9, by), (bx + 9, by), (bx + sway * 0.5, by - h * 0.6), (bx + sway, by - h)], fill=(255, 120 + rnd.randint(0, 80), 20))
    add(img, layer_from(flames, 3.5), 0.9); add(img, layer_from(flames, 0.8), 0.5)
    glow(img, GX, GY - 40, 120, (255, 160, 60), 0.18)
    glow(img, GX, GY - 30, 38, (255, 240, 200), 0.55)
    return img

def concept_C(rnd):
    img = canvas(); pool(img); ground_ring(img, rx=150, ry=38)
    # billowing fireball
    for i in range(160):
        a = rnd.uniform(0, 2 * math.pi); r = rnd.uniform(0, 1) ** 0.6
        x = GX + math.cos(a) * 95 * r; y = GY - 120 + math.sin(a) * 85 * r - 25 * r
        heat = 1 - r
        glow(img, x, y, rnd.uniform(24, 46), (255, 70 + 150 * heat, 10 + 130 * heat ** 2), 0.12)
    glow(img, GX, GY - 120, 55, (255, 245, 210), 0.65)
    # rising smoke-dark top (subtract a little)
    for i in range(14):
        x = GX + rnd.uniform(-70, 70); y = GY - 215 - rnd.uniform(0, 40)
        glow(img, x, y, 36, (60, 20, 10), 0.3)
    return img

def concept_D(rnd):
    img = canvas(); pool(img); ground_ring(img, rx=210, ry=54, a=0.7)
    def blades(d):
        for k in range(18):
            a0 = 2 * math.pi * k / 18 + 0.1
            pts = []
            for s in range(14):
                t = s / 13
                a = a0 + 0.9 * t; r = 40 + 170 * t
                pts.append((GX + math.cos(a) * r, GY - 70 + math.sin(a) * r * 0.26 - 40 * math.sin(t * math.pi)))
            wid = [(0.2 + 5.5 * math.sin(math.pi * min(1, i / 13 * 1.1))) for i in range(14)]
            up = [(p[0], p[1] - w) for p, w in zip(pts, wid)]; dn = [(p[0], p[1] + w * 0.6) for p, w in zip(pts, wid)]
            d.polygon(up + dn[::-1], fill=(255, 130, 25))
            d.line(up, fill=(255, 235, 150), width=2)
    add(img, layer_from(blades, 2.0), 0.9); add(img, layer_from(blades, 0.5), 0.7)
    glow(img, GX, GY - 78, 60, (255, 200, 110), 0.55); glow(img, GX, GY - 78, 22, (255, 250, 230), 0.9)
    for i in range(50):
        x = GX + rnd.uniform(-190, 190); y = GY - rnd.uniform(0, 140)
        glow(img, x, y, rnd.uniform(3, 6), (255, 150, 40), 0.9)
    return img

def concept_E(rnd):
    img = canvas()
    cx, cy, R = GX, 190, 135
    glow(img, cx, cy, R * 1.3, (255, 80, 10), 0.22)
    def arms(d, scale=1.0, col=(255, 105, 20)):
        for k in range(4):
            base = 0.3 + k * math.pi / 2
            L, Rr = [], []
            for i in range(15):
                t = i / 14; r = R * scale * (0.10 + 0.90 * t); th = base + 1.0 * t
                hw = 0.80 * (0.12 + 0.88 * math.sin(min(1, t * 1.5) * math.pi / 2))
                L.append((r, th + hw * 0.55)); Rr.append((r, th - hw * 0.45))
            pl = lambda p: (cx + p[0] * math.cos(p[1]), cy - p[0] * math.sin(p[1]) * 0.62)
            a_l, a_r = L[-1][1], Rr[-1][1]
            cap = [pl((R * scale, a_l + (a_r - a_l) * j / 8)) for j in range(9)]
            d.polygon([pl(p) for p in L] + cap + [pl(p) for p in reversed(Rr)], fill=col)
    add(img, layer_from(lambda d: arms(d, 1.0, (255, 95, 15)), 3.0), 0.9)
    add(img, layer_from(lambda d: arms(d, 0.86, (255, 175, 50)), 1.5), 0.7)
    add(img, layer_from(lambda d: arms(d, 0.6, (255, 240, 170)), 1.2), 0.6)
    glow(img, cx, cy, 34, (255, 250, 220), 1.0)
    # drips and embers falling off it
    for i in range(36):
        x = cx + rnd.uniform(-R, R); y = cy + rnd.uniform(R * 0.1, R * 1.1)
        glow(img, x, y, rnd.uniform(2.5, 5), (255, 140, 30), 0.85)
        for j in range(4): glow(img, x, y + j * 6, 2.2, (255, 100, 20), 0.5 / (j + 1))
    return img

def label(img, text):
    tone = 255.0 * (1.0 - np.exp(-1.0 * np.clip(img, 0, None) / 255.0))
    im = Image.fromarray(np.clip(tone, 0, 255).astype(np.uint8)); d = ImageDraw.Draw(im)
    d.rectangle([0, 0, W, 26], fill=(0, 0, 0)); d.text((8, 7), text, fill=(255, 235, 200))
    return im

if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else 'lava_concepts.png'
    rnd = random.Random(5)
    panels = [
        ('A  LAVA ERUPTION - geyser of lava + falling magma, pool/ring', concept_A),
        ('B  WALL OF FLAME - flame curtain round the 6-block magma ring', concept_B),
        ('C  LAVA FIREBALL - billowing molten fireball over the ring', concept_C),
        ('D  MOLTEN BLADE BURST - the shuriken flies apart in lava slashes', concept_D),
        ('E  THE BALL - molten pinwheel, orange arms, hot edges, drips', concept_E),
    ]
    sheet = Image.new('RGB', (W * 2, H * 3))
    for i, (t, f) in enumerate(panels):
        sheet.paste(label(f(rnd), t), ((i % 2) * W, (i // 2) * H))
    sheet.save(out); print('wrote', out)
