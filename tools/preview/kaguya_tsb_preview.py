"""Kaguya's giant Expansive Truth-Seeking Ball, storyboard (user plan 2026-11-16): 5th Kaguya dimension (orange cracked
ground, manga panel ref), the opener casts SC's Expansive TSB -> a 200-block ball forms high up and sinks for 60 s;
hits drain its health bar and lift it a little; a Tailed Beast Bomb clash (mash) won = it bursts; landing = everyone but
the caster dies. Six stills from a contestant's view. usage: python3 -I kaguya_tsb_preview.py out.png"""
import math, random, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 560, 340
rnd = random.Random(2)
CRACKS = []
for _ in range(260):
    x, z = rnd.uniform(-300, 300), rnd.uniform(5, 400)
    a = rnd.uniform(0, math.pi); L = rnd.uniform(2, 12)
    CRACKS.append((x, z, a, L))


def cam(eye, look):
    eye = np.array(eye, float); f = np.array(look, float) - eye; f /= np.linalg.norm(f)
    r = np.cross(f, [0, 1, 0]); r /= np.linalg.norm(r); u = np.cross(r, f)
    return eye, f, r, u


def proj(c, p, fov=95):
    eye, f, r, u = c
    d = np.asarray(p, float) - eye; z = d @ f
    if z < 0.1:
        return None
    k = (W / 2) / math.tan(math.radians(fov) / 2)
    return (W / 2 + (d @ r) / z * k, H / 2 - (d @ u) / z * k, z)


def scene(c, ball_y, ball_r, hp, caption, clash=None, burst=0.0, landed=False, forming=0.0):
    img = Image.new('RGB', (W, H), (206, 150, 96)); d = ImageDraw.Draw(img, 'RGBA')
    hz = proj(c, c[0] + c[1] * 1000 * np.array([1, 0, 1]))
    hy = min(max(hz[1] if hz else H / 2, 0), H)
    for y in range(int(hy)):                                             # dusty orange-white sky
        k = y / max(hy, 1); d.line([(0, y), (W, y)], fill=(int(236 - 30 * k), int(214 - 40 * k), int(170 - 50 * k)))
    for y in range(int(hy), H):                                          # cracked orange ground
        k = (y - hy) / max(H - hy, 1); d.line([(0, y), (W, y)], fill=(int(214 - 40 * k), int(140 - 30 * k), int(80 - 20 * k)))
    for (x, z, a, L) in CRACKS:
        p, q = proj(c, (x, 0, z)), proj(c, (x + math.cos(a) * L, 0, z + math.sin(a) * L))
        if p and q:
            d.line([p[:2], q[:2]], fill=(120, 70, 40, 200), width=1)
    # people: caster far, contestants near
    for (x, z, col) in ((0, 120, (230, 230, 235)), (-6, 18, (240, 140, 40)), (5, 22, (60, 80, 200))):
        p, q = proj(c, (x, 0, z)), proj(c, (x, 1.9, z))
        if p and q:
            w = max(1, (p[1] - q[1]) * 0.25); d.rectangle([q[0] - w, q[1], q[0] + w, p[1]], fill=col)
    # the ball
    if ball_r > 0 and burst < 1.0:
        ctr = proj(c, (0, ball_y, 140))
        if ctr:
            rr = ball_r * (W / 2) / math.tan(math.radians(47.5)) / ctr[2] * (1 + 0.15 * burst)
            layer = Image.new('RGBA', (W, H), (0, 0, 0, 0)); ld = ImageDraw.Draw(layer)
            ld.ellipse([ctr[0] - rr * 1.08, ctr[1] - rr * 1.08, ctr[0] + rr * 1.08, ctr[1] + rr * 1.08], fill=(60, 20, 80, int(110 * (1 - burst))))
            ld.ellipse([ctr[0] - rr, ctr[1] - rr, ctr[0] + rr, ctr[1] + rr], fill=(10, 8, 14, int(255 * (1 - burst))))
            ld.ellipse([ctr[0] - rr * 0.98, ctr[1] - rr * 0.98, ctr[0] - rr * 0.2, ctr[1] - rr * 0.2], fill=(40, 34, 50, int(90 * (1 - burst))))
            img = Image.alpha_composite(img.convert('RGBA'), layer.filter(ImageFilter.GaussianBlur(1.5))).convert('RGB')
            d = ImageDraw.Draw(img, 'RGBA')
            if forming > 0:
                for k in range(40):                                      # black matter streaming up into it
                    a = k / 40 * 2 * math.pi
                    p = proj(c, (math.cos(a) * 3, 2, 120 + math.sin(a) * 3))
                    if p:
                        d.line([p[:2], (ctr[0] + math.cos(a) * rr * 0.9, ctr[1] + rr * 0.9)], fill=(15, 10, 20, 150), width=2)
            if burst > 0:
                rngb = random.Random(5)
                for k in range(140):                                     # it breaks apart: shards + flash
                    a = rngb.uniform(0, 2 * math.pi); dist = rr * (0.6 + burst * rngb.uniform(0.4, 1.4))
                    x, y = ctr[0] + math.cos(a) * dist, ctr[1] + math.sin(a) * dist
                    s = rngb.uniform(3, 12) * (1 - burst * 0.5)
                    d.polygon([(x, y - s), (x + s * 0.7, y + s * 0.5), (x - s * 0.7, y + s * 0.5)], fill=(12, 10, 16, 230))
                img = Image.blend(img, Image.new('RGB', (W, H), (255, 255, 255)), 0.45 * (1 - burst))
                d = ImageDraw.Draw(img, 'RGBA')
            if clash:
                src = proj(c, (-6, 1.5, 18))
                top = (ctr[0] - rr * 0.2, ctr[1] + rr * 0.95)
                mid = (src[0] + (top[0] - src[0]) * clash, src[1] + (top[1] - src[1]) * clash)
                d.line([src[:2], mid], fill=(255, 170, 60, 255), width=9)
                d.line([mid, top], fill=(30, 10, 40, 255), width=9)
                d.ellipse([mid[0] - 18, mid[1] - 18, mid[0] + 18, mid[1] + 18], fill=(255, 255, 255, 230))
    if landed:
        img = Image.blend(img, Image.new('RGB', (W, H), (0, 0, 0)), 0.85)
        d = ImageDraw.Draw(img, 'RGBA')
    # boss-style bar
    if hp is not None:
        d.rectangle([W * 0.2, 14, W * 0.8, 26], fill=(30, 20, 30, 200))
        d.rectangle([W * 0.2 + 2, 16, W * 0.2 + 2 + (W * 0.6 - 4) * hp, 24], fill=(150, 60, 200, 255))
        d.text((W * 0.2, 30), "EXPANSIVE TRUTH-SEEKING BALL", fill=(255, 255, 255))
    d.rectangle([0, H - 20, W, H], fill=(0, 0, 0, 170)); d.text((8, H - 16), caption, fill=(255, 230, 120))
    return img


c = cam((0, 1.7, -60), (0, 95, 140))
shots = [scene(c, 210, 100, None, "1  the opener casts it: black matter pours up into a sphere high above", forming=1.0),
         scene(c, 200, 100, 1.00, "2  it starts sinking (60 s to land); a health bar for everyone in the dimension"),
         scene(c, 150, 100, 0.62, "3  big attacks drain the bar and push it up a little"),
         scene(c, 130, 100, 0.55, "4  a jinchuriki fires a Tailed Beast Bomb: CLASH (mash)", clash=0.55),
         scene(c, 130, 100, 0.0, "5  clash won or bar empty: it BURSTS in the sky", burst=0.35),
         scene(c, 100, 100, 0.2, "6  nobody stops it: it lands - everyone but the caster dies", landed=True)]
sheet = Image.new('RGB', (W * 2, H * 3))
for i, im in enumerate(shots):
    sheet.paste(im, ((i % 2) * W, (i // 2) * H))
sheet.save(sys.argv[1])
print('ok')
