"""Offline preview of the Ten Tails stage 2 -> 3 transformation pillar (user ref: DBFZ Galaxy Breaker; picked
white core + black edges, knockback only, ~40-block crater). Animated GIF, real speed (20 t/s), two cameras:
left = someone watching 28 blocks away, right = the caster's own 3rd-person camera (4 back, 1.5 up).
usage: python3 -I stage3_pillar_preview.py out.gif"""
import math
import random
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 480, 360
TICKS = 80
CHARGE, ERUPT, FADE = 12, 14, 62      # charge 0-12, pillar shoots up 12-14, holds, fades 62-80
CRATER_R = 20.0
rnd = random.Random(4)

ROCKS = [dict(a=rnd.uniform(0, 2 * math.pi), r=rnd.uniform(1, CRATER_R), v=rnd.uniform(0.6, 1.4), up=rnd.uniform(0.6, 1.5),
              s=rnd.uniform(0.4, 1.0), col=rnd.choice([(110, 84, 58), (92, 92, 92), (70, 120, 50), (126, 98, 66)])) for _ in range(140)]
BOLTS_SEED = 9
TREES = [(rnd.uniform(-60, 60), rnd.uniform(-60, 60)) for _ in range(40)]


def cam_basis(eye, look):
    eye = np.array(eye, float); f = np.array(look, float) - eye; f /= np.linalg.norm(f)
    r = np.cross(f, [0, 1, 0]); r /= np.linalg.norm(r); u = np.cross(r, f)
    return eye, f, r, u


def proj(cam, p, fov=70):
    eye, f, r, u = cam
    d = np.array(p, float) - eye
    z = d @ f
    if z < 0.1:
        return None
    k = (W / 2) / math.tan(math.radians(fov) / 2)
    return (W / 2 + (d @ r) / z * k, H / 2 - (d @ u) / z * k, z)


def crater_depth(dist, t):
    if t < ERUPT:
        return 0.0
    grow = min(1.0, (t - CHARGE) / 6.0)
    R = CRATER_R * grow
    return 0.0 if dist > R else 7.0 * (1 - (dist / R) ** 2)


def frame(cam, t, inside=False):
    img = Image.new('RGB', (W, H), (130, 170, 215))
    d = ImageDraw.Draw(img, 'RGBA')
    hz = proj(cam, (cam[0][0] + cam[1][0] * 500, 0, cam[0][2] + cam[1][2] * 500))
    hy = min(max(hz[1] if hz else H / 2, 0), H)
    erupt = CHARGE <= t < TICKS
    dark = 0.0 if t < CHARGE else (min(1.0, (t - CHARGE) / 4) if t < FADE else max(0.0, 1 - (t - FADE) / 12))
    # sky darkens while the pillar is up
    sky = tuple(int(c * (1 - 0.55 * dark)) for c in (130, 170, 215))
    d.rectangle([0, 0, W, hy], fill=sky)
    d.rectangle([0, hy, W, H], fill=tuple(int(c * (1 - 0.35 * dark)) for c in (88, 140, 62)))
    # crater: concentric dark rings on the ground
    if t >= ERUPT:
        for k in range(14, 0, -1):
            rr = CRATER_R * min(1.0, (t - CHARGE) / 6.0) * k / 14
            pts = [proj(cam, (rr * math.cos(a), -crater_depth(rr, t), rr * math.sin(a))) for a in np.linspace(0, 2 * math.pi, 48)]
            pts = [(p[0], p[1]) for p in pts if p]
            if len(pts) > 3:
                shade = int(40 + 50 * k / 14)
                d.polygon(pts, fill=(shade + 20, shade, shade - 10))
    # trees (blocky green dots) - the ones inside the crater are gone
    for (x, z) in TREES:
        if t >= ERUPT and math.hypot(x, z) < CRATER_R:
            continue
        p = proj(cam, (x, 3, z)); q = proj(cam, (x, 0, z))
        if p and q:
            s = max(2, 160 / p[2])
            d.rectangle([q[0] - s * 0.15, p[1], q[0] + s * 0.15, q[1]], fill=(90, 64, 40))
            d.rectangle([p[0] - s * 0.6, p[1] - s * 0.9, p[0] + s * 0.6, p[1] + s * 0.2], fill=(46, 100, 34))
    # the caster: rises 2 blocks, floats inside
    lift = 0 if t < CHARGE else min(2.0, (t - CHARGE) * 0.3)
    feet = proj(cam, (0, lift, 0)); head = proj(cam, (0, lift + 1.9, 0))
    if feet and head and not inside:
        w = max(2, (feet[1] - head[1]) * 0.28)
        d.rectangle([head[0] - w, head[1], head[0] + w, feet[1]], fill=(225, 225, 230))
    # dust ring rolling out
    if t >= ERUPT:
        age = t - ERUPT
        R = min(45.0, 4 + age * 2.2)
        alpha = int(max(0, 170 - age * 3))
        for a in np.linspace(0, 2 * math.pi, 70):
            p = proj(cam, (R * math.cos(a), 1.2, R * math.sin(a)))
            if p:
                s = 260 / p[2]
                d.ellipse([p[0] - s, p[1] - s * 0.7, p[0] + s, p[1] + s * 0.5], fill=(150, 130, 110, alpha))
    # rocks thrown out of the crater
    if t >= ERUPT:
        age = (t - ERUPT) / 20.0
        for r in ROCKS:
            dist = r['r'] + r['v'] * 14 * age
            y = r['up'] * 18 * age - 9.8 * age * age * 1.4
            if y < -1:
                continue
            p = proj(cam, (dist * math.cos(r['a']), y + 1, dist * math.sin(r['a'])))
            if p:
                s = max(1, r['s'] * 120 / p[2])
                d.rectangle([p[0] - s, p[1] - s, p[0] + s, p[1] + s], fill=r['col'])
    # the pillar: additive layer, white core, black rim + dark glow
    if erupt:
        layer = Image.new('RGBA', (W, H), (0, 0, 0, 0))
        ld = ImageDraw.Draw(layer, 'RGBA')
        grow = min(1.0, (t - CHARGE) / 2.0)
        fade = 1.0 if t < FADE else max(0.0, 1 - (t - FADE) / 18)
        fade *= 0.28 if inside else 1.0   # in game: your own pillar drawn see-through near your camera
        top = 160 * grow
        bottom_cut = 0 if t < FADE else 160 * (1 - fade)      # fades from the bottom up
        Rw = 4.5 * (0.5 + 0.5 * grow) * (0.6 + 0.4 * fade)
        flick = 1 + 0.08 * math.sin(t * 2.3)
        rings = []
        for k in range(12):                       # soft dark halo -> thin black rim -> lilac edge -> white core
            f = 1 - k / 12
            rings.append((Rw * (1.2 + 0.9 * f) * flick, (6, 3, 10, int(40 * fade))))
        rings += [(Rw * 1.12, (0, 0, 0, int(230 * fade))), (Rw * 1.0, (120, 105, 150, int(230 * fade))),
                  (Rw * 0.85, (225, 222, 240, int(250 * fade))), (Rw * 0.5, (255, 255, 255, int(255 * fade)))]
        for (rad, col) in rings:
            b0 = proj(cam, (0, bottom_cut, 0)); b1 = proj(cam, (0, top, 0))
            if not b0 or not b1:
                continue
            w0 = rad * (W / 2) / math.tan(math.radians(35)) / b0[2]
            w1 = rad * (W / 2) / math.tan(math.radians(35)) / b1[2]
            ld.polygon([(b0[0] - w0, b0[1]), (b0[0] + w0, b0[1]), (b1[0] + w1, b1[1]), (b1[0] - w1, b1[1])], fill=col)
        # dark lightning crawling inside / around the column (re-cut every 2 ticks)
        br = random.Random(BOLTS_SEED + t // 2)
        for _ in range(14):
            y = br.uniform(bottom_cut, top * 0.6)
            pts = []
            x = br.uniform(-Rw, Rw)
            for k in range(8):
                p = proj(cam, (x, y + k * 2.2, 0))
                if p:
                    pts.append((p[0], p[1]))
                x += br.uniform(-1.2, 1.2) * Rw * 0.5
            if len(pts) > 2:
                ld.line(pts, fill=(15, 0, 25, int(240 * min(1, fade * 2.5))), width=5)
                ld.line(pts, fill=(220, 200, 255, int(200 * min(1, fade * 2.5))), width=2)
        # black flames at the base
        fb = random.Random(t)
        for _ in range(26):
            a = fb.uniform(0, 2 * math.pi); r = fb.uniform(Rw * 0.8, Rw * 2.6)
            p = proj(cam, (r * math.cos(a), lift * 0.3, r * math.sin(a)))
            q = proj(cam, (r * math.cos(a) * 0.8, lift * 0.3 + fb.uniform(2, 6), r * math.sin(a) * 0.8))
            if p and q:
                w = max(2, 300 / p[2])
                ld.polygon([(p[0] - w, p[1]), (p[0] + w, p[1]), (q[0], q[1])], fill=(8, 4, 12, int(200 * fade * fade)))
        glow = layer.filter(ImageFilter.GaussianBlur(10))
        img = Image.alpha_composite(img.convert('RGBA'), glow)
        img = Image.alpha_composite(img, layer).convert('RGB')
        d = ImageDraw.Draw(img, 'RGBA')
    # charge: dark wisps and ground cracks around the caster
    if t < CHARGE:
        cr = random.Random(t)
        for _ in range(10 + t * 2):
            a = cr.uniform(0, 2 * math.pi); r = cr.uniform(0.5, 1.5 + t * 0.6)
            p = proj(cam, (r * math.cos(a), 0.05, r * math.sin(a))); q = proj(cam, ((r + 1.5) * math.cos(a), 0.05, (r + 1.5) * math.sin(a)))
            if p and q:
                d.line([p[:2], q[:2]], fill=(20, 15, 20, 220), width=2)
        for _ in range(8):
            p = proj(cam, (cr.uniform(-1.2, 1.2), cr.uniform(0, 3), cr.uniform(-1.2, 1.2)))
            if p:
                s = 200 / p[2]
                d.ellipse([p[0] - s, p[1] - s, p[0] + s, p[1] + s], fill=(10, 5, 15, 150))
    # screen shake on eruption
    if ERUPT <= t < ERUPT + 10:
        a = (ERUPT + 10 - t) * 1.6
        img = img.transform(img.size, Image.AFFINE, (1, 0, rnd.uniform(-a, a), 0, 1, rnd.uniform(-a, a)))
    return img


def main(out):
    watch = cam_basis((-30, 14, 34), (0, 12, 0))
    caster = cam_basis((0, 4.0, 4.5), (0, 3.2, -10))
    frames = []
    for t in range(TICKS):
        a = frame(watch, t); b = frame(caster, t, inside=True)
        sheet = Image.new('RGB', (W * 2 + 6, H + 22), (24, 24, 28))
        sheet.paste(a, (0, 22)); sheet.paste(b, (W + 6, 22))
        dd = ImageDraw.Draw(sheet)
        dd.text((6, 5), "watching, 28 blocks away   t=%d" % t, fill=(220, 220, 220))
        dd.text((W + 12, 5), "your own 3rd-person camera", fill=(220, 220, 220))
        frames.append(sheet)
    frames[0].save(out, save_all=True, append_images=frames[1:], duration=50, loop=0)
    for i, t in enumerate((8, 13, 20, 40, 66)):
        frames[t].save(out.replace('.gif', '_t%02d.png' % t))


main(sys.argv[1])
