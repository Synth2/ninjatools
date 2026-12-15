"""Yin-Yang Release: Erasure preview (YinYangErasure / YinYangClient): 4 frames from a 3/4 third-person camera -
charge (white sphere + light streaks), compressing (grey), fully compressed (black + dark corona), and the target being
erased (pale body clipped top-down by the same wavy cut line as the Cutter, black and white specks above).
Same numbers as the Java: BIG 4, SMALL 0.35, HANDS 2.6, CHARGE 60, COMPRESS 60, WHITEN 12, ERASE 64.

Run: python3 -I tools/preview/yinyang_preview.py out.png
"""
import math
import os
import random
import sys

from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import anims  # noqa: E402
import pose_preview  # noqa: E402

W, H, SS = 640, 420, 2
BIG, SMALL, HANDS, CHARGE, COMPRESS = 4.0, 0.35, 2.6, 60, 60
WHITEN, ERASE = 12, 64


def smooth(k):
    k = max(0.0, min(1.0, k))
    return k * k * (3 - 2 * k)


def radius(age):
    if age < CHARGE:
        k = min(1.0, age / 25.0)
        return BIG * (1 - (1 - k) ** 3)
    return BIG + (SMALL - BIG) * smooth((age - CHARGE) / COMPRESS)


def darkness(age):
    return 0.0 if age < CHARGE else smooth((age - CHARGE) / (COMPRESS * 0.85))


class Cam:
    def __init__(self, eye, target, fov=70):
        self.eye = eye
        f = [target[i] - eye[i] for i in range(3)]
        n = math.sqrt(sum(v * v for v in f))
        self.f = [v / n for v in f]
        r = [self.f[2], 0.0, -self.f[0]]
        rn = math.sqrt(sum(v * v for v in r))
        self.r = [v / rn for v in r]
        self.u = [self.r[1] * self.f[2] - self.r[2] * self.f[1], self.r[2] * self.f[0] - self.r[0] * self.f[2],
                  self.r[0] * self.f[1] - self.r[1] * self.f[0]]
        if self.u[1] < 0:
            self.u = [-v for v in self.u]
            self.r = [-v for v in self.r]
        self.scale = (H * SS / 2) / math.tan(math.radians(fov / 2))

    def p(self, w):
        d = [w[i] - self.eye[i] for i in range(3)]
        z = sum(d[i] * self.f[i] for i in range(3))
        x = sum(d[i] * self.r[i] for i in range(3))
        y = sum(d[i] * self.u[i] for i in range(3))
        z = max(z, 0.05)
        return (W * SS / 2 + x / z * self.scale, H * SS / 2 - y / z * self.scale, z)


def body_faces(pose, feet, yaw_deg):
    """Blocky player faces in world space (blocks), facing yaw."""
    out = []
    ya = math.radians(yaw_deg)
    for pts, col in pose_preview.world(pose):
        wp = []
        for (x, y, z) in pts:
            bx, by, bz = -x / 16.0, (24.0 - y) / 16.0, -z / 16.0
            wx = bx * math.cos(ya) + bz * math.sin(ya)
            wz = -bx * math.sin(ya) + bz * math.cos(ya)
            wp.append((feet[0] + wx, feet[1] + by, feet[2] + wz))
        out.append((wp, col))
    return out


def clip_below(poly, f):
    """Sutherland-Hodgman: keep where f(point) >= 0."""
    out = []
    n = len(poly)
    for i in range(n):
        a, b = poly[i], poly[(i + 1) % n]
        fa, fb = f(a), f(b)
        if fa >= 0:
            out.append(a)
        if (fa >= 0) != (fb >= 0):
            t = fa / (fa - fb)
            out.append(tuple(a[k] + (b[k] - a[k]) * t for k in range(3)))
    return out


def scene_base(cam):
    img = Image.new("RGB", (W * SS, H * SS))
    d = ImageDraw.Draw(img)
    hy = cam.p((cam.eye[0] + cam.f[0] * 1000, 0, cam.eye[2] + cam.f[2] * 1000))[1]
    for y in range(H * SS):
        if y < hy:
            k = y / max(1, hy)
            d.line([(0, y), (W * SS, y)], fill=(int(120 + 60 * k), int(170 + 40 * k), int(235 + 10 * k)))
        else:
            k = (y - hy) / max(1, H * SS - hy)
            d.line([(0, y), (W * SS, y)], fill=(int(95 - 30 * k), int(150 - 40 * k), int(70 - 25 * k)))
    return img


def draw_faces(img, cam, faces, tint=None):
    d = ImageDraw.Draw(img)
    proj = []
    for pts, col in faces:
        if len(pts) < 3:
            continue
        pp = [cam.p(p) for p in pts]
        depth = sum(p[2] for p in pp) / len(pp)
        if tint is not None:
            col = tuple(int(c + (255 - c) * tint) for c in col)
        proj.append((depth, [(p[0], p[1]) for p in pp], col))
    for _, poly, col in sorted(proj, key=lambda t: -t[0]):
        d.polygon(poly, fill=col, outline=tuple(int(c * 0.7) for c in col))


def disc(img, cam, c, r, rgb, alpha=255):
    px, py, z = cam.p(c)
    pr = r / z * cam.scale
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).ellipse([px - pr, py - pr, px + pr, py + pr], fill=rgb + (alpha,))
    img.paste(layer, (0, 0), layer)
    return px, py, pr


def glow(img, cam, c, r, k, rgb=(255, 255, 255)):
    px, py, z = cam.p(c)
    pr = r / z * cam.scale
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).ellipse([px - pr * 1.6, py - pr * 1.6, px + pr * 1.6, py + pr * 1.6], fill=rgb + (int(200 * k),))
    layer = layer.filter(ImageFilter.GaussianBlur(pr * 0.5))
    img.paste(layer, (0, 0), layer)


def corona(img, cam, c, r, k, outer):
    px, py, z = cam.p(c)
    pr = r / z * cam.scale
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).ellipse([px - pr * outer, py - pr * outer, px + pr * outer, py + pr * outer], fill=(0, 0, 0, int(190 * k)))
    layer = layer.filter(ImageFilter.GaussianBlur(pr * 0.35))
    img.paste(layer, (0, 0), layer)


def rotate_axis(v, axis, ang):
    c, s = math.cos(ang), math.sin(ang)
    dot = sum(v[i] * axis[i] for i in range(3))
    cr = (axis[1] * v[2] - axis[2] * v[1], axis[2] * v[0] - axis[0] * v[2], axis[0] * v[1] - axis[1] * v[0])
    return tuple(v[i] * c + cr[i] * s + axis[i] * dot * (1 - c) for i in range(3))


def streaks(img, cam, c, r, now, strength):
    d = ImageDraw.Draw(img, "RGBA")
    rr = random.Random(91)
    for i in range(32):
        g = (rr.gauss(0, 1), rr.gauss(0, 1) * 0.6 + 0.25, rr.gauss(0, 1))
        n = math.sqrt(sum(v * v for v in g))
        dr = tuple(v / n for v in g)
        ax = (dr[1] * 0 - dr[2] * 1, dr[2] * 0 - dr[0] * 0, dr[0] * 1 - dr[1] * 0)
        an = math.sqrt(sum(v * v for v in ax)) or 1
        ax = tuple(v / an for v in ax)
        far = r + 5 + rr.random() * 8
        bend = (1 if rr.random() < 0.5 else -1) * (0.6 + rr.random() * 0.6)
        period = 14 + rr.random() * 10
        p = (now / period + rr.random()) % 1.0
        head = r + (far - r) * (1 - p)
        tail = min(far, head + 2.5 + 3 * (1 - p))
        prev = None
        for s in range(7):
            dd = head + (tail - head) * s / 6
            q = rotate_axis(dr, ax, bend * (dd - r) / far)
            w = (c[0] + q[0] * dd, c[1] + q[1] * dd, c[2] + q[2] * dd)
            pw = cam.p(w)
            if prev is not None:
                width = max(1, int(0.04 * 2 / pw[2] * cam.scale))
                d.line([prev[:2], pw[:2]], fill=(255, 255, 255, int(230 * strength * (1 - s / 7))), width=width)
            prev = pw


def jagged(a, b, rnd, lines, branch):
    d = [b[i] - a[i] for i in range(3)]
    ln = math.sqrt(sum(v * v for v in d))
    prev = a
    n = 7
    for s in range(1, n + 1):
        p = [a[i] + d[i] * s / n for i in range(3)]
        if s < n:
            p = [p[i] + rnd.gauss(0, 1) * ln * 0.09 for i in range(3)]
        lines.append((prev, p))
        if branch and 2 <= s <= 4 and rnd.random() < 0.35:
            g = [d[i] / ln + rnd.gauss(0, 0.8) for i in range(3)]
            gn = math.sqrt(sum(v * v for v in g))
            jagged(p, [p[i] + g[i] / gn * ln * 0.35 for i in range(3)], rnd, lines, False)
        prev = p


def unit(rnd):
    g = [rnd.gauss(0, 1) for _ in range(3)]
    n = math.sqrt(sum(v * v for v in g))
    return [v / n for v in g]


def lightning(img, cam, c, r, k, frame, held=True):
    rnd = random.Random(7919 + frame)
    lines = []
    reach = max(0.9, r * 2.2)
    for i in range(3 + round(9 * k)):
        dr = unit(rnd)
        ln = reach * ((1.1 + rnd.random() * 0.6) if rnd.random() < 0.2 else (0.35 + rnd.random() * 0.5)) * (0.6 + 0.4 * k)
        jagged([c[j] + dr[j] * r * 0.98 for j in range(3)], [c[j] + dr[j] * (r + ln) for j in range(3)], rnd, lines, ln > reach)
    for i in range(2 + round(3 * k)):
        a = unit(rnd)
        b = [a[j] + rnd.gauss(0, 0.7) for j in range(3)]
        bn = math.sqrt(sum(v * v for v in b))
        b = [v / bn for v in b]
        mid = [a[j] + b[j] for j in range(3)]
        mn = math.sqrt(sum(v * v for v in mid))
        mid = [c[j] + mid[j] / mn * r * 1.35 for j in range(3)]
        jagged([c[j] + a[j] * r for j in range(3)], mid, rnd, lines, False)
        jagged(mid, [c[j] + b[j] * r for j in range(3)], rnd, lines, False)
    if held:
        ang = rnd.random() * 6.283
        out = 2 + rnd.random() * 2
        to = [c[0] + math.cos(ang) * out, c[1] - (HANDS + r + 0.5), c[2] + math.sin(ang) * out]
        jagged([c[0], c[1] - r, c[2]], to, rnd, lines, True)
    d = ImageDraw.Draw(img, "RGBA")
    for wdt, col in ((0.035, (5, 0, 8, 242)), (0.009, (255, 255, 255, 242))):
        for a, b in lines:
            pa, pb = cam.p(a), cam.p(b)
            w = max(1, int(wdt * 2 / ((pa[2] + pb[2]) / 2) * cam.scale))
            d.line([pa[:2], pb[:2]], fill=col, width=w)


def caster_frame(age, label):
    feet = (0.0, 0.0, 0.0)
    cam = Cam((7.0, 2.2, 12.0), (0.0, 4.2, 0.0), fov=75) if age < 110 else Cam((3.2, 2.0, 4.6), (0.0, 2.2, 0.0), fov=70)
    img = scene_base(cam)
    pose = anims.ball_overhead_pose
    r = radius(age)
    dark = darkness(age)
    c = (0.0, HANDS + r * 0.95, 0.0)
    if age < CHARGE + 20:
        k = 1.0 if age < CHARGE else max(0.0, 1 - (age - CHARGE) / 20)
        streaks(img, cam, c, r, age, k)
    draw_faces(img, cam, body_faces(pose, feet, 30))
    if dark > 0.01:
        corona(img, cam, c, r, dark, 1.45)
    v = int(255 * (1 - dark))
    if dark < 0.95:
        glow(img, cam, c, r, 1 - dark)
    disc(img, cam, c, r, (v, v, v))
    if dark > 0.45:
        lightning(img, cam, c, r, (dark - 0.45) / 0.55, age // 2)
    return finish(img, label)


def erase_frame(age, label):
    feet = (0.0, 0.0, 0.0)
    cam = Cam((2.6, 1.6, 3.6), (0.0, 1.0, 0.0), fov=70)
    img = scene_base(cam)
    top = 1.8 + 0.3
    k = (age - WHITEN) / (ERASE - WHITEN - 4.0)
    cut = (top + 0.15) * (1 - k) - 0.15

    def f(p):
        x, y, z = p
        wave = 0.06 * math.sin(x * 11 + z * 7) + 0.04 * math.sin(x * 5 - z * 13)
        return cut + wave - y

    faces = []
    edges = []
    for pts, col in body_faces(anims.pose(), feet, 150):
        cl = clip_below(pts, f)
        if len(cl) >= 3:
            faces.append((cl, col))
        for i in range(len(cl)):
            if abs(f(cl[i])) < 1e-6:
                edges.append(cl[i])
    draw_faces(img, cam, faces, tint=0.75)
    # Specks: peeled off at the cut over the last ~40 ticks, drifting up.
    d = ImageDraw.Draw(img, "RGBA")
    rnd = random.Random(5)
    for i in range(500):
        t = rnd.random() * 45
        born_cut = (top + 0.15) * (1 - (age - t - WHITEN) / (ERASE - WHITEN - 4.0)) - 0.15
        if born_cut > top or age - t < WHITEN:
            continue
        ph = rnd.random() * 6.283
        x0 = (rnd.random() - 0.5) * 0.6
        z0 = (rnd.random() - 0.5) * 0.4
        vx, vz = rnd.gauss(0, 0.012), rnd.gauss(0, 0.012)
        vy = 0.025 + rnd.random() * 0.035
        sw = 0.12 * math.sin(t * 0.18 + ph)
        w = (x0 + vx * t + sw * math.cos(ph), born_cut + vy * t + 0.0005 * t * t, z0 + vz * t + sw * math.sin(ph))
        life = 30 + rnd.random() * 25
        if t > life:
            continue
        kk = t / life
        size = (0.012 + rnd.random() * 0.025) * (1 - 0.6 * kk)
        a = 1.0 if kk < 0.6 else (1 - kk) / 0.4
        px, py, z = cam.p(w)
        ps = size / z * cam.scale
        col = (245, 245, 245) if rnd.random() < 0.5 else (8, 8, 8)
        d.rectangle([px - ps, py - ps, px + ps, py + ps], fill=col + (int(255 * a),))
    return finish(img, label)


def finish(img, label):
    img = img.resize((W, H), Image.LANCZOS)
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, W, 26], fill=(0, 0, 0))
    d.text((8, 7), label, fill=(255, 255, 255))
    return img


def main():
    out = sys.argv[1]
    frames = [caster_frame(45, "1. CHARGE (t=45): white sphere, 8 blocks wide, light streaks pulling in"),
              caster_frame(92, "2. COMPRESSING (t=92): shrinking, going grey"),
              caster_frame(119, "3. FULLY COMPRESSED (t=119, closer): black ball, black+white lightning, fork to the ground"),
              erase_frame(40, "4. ERASED (hit + 40t): pale body eaten top-down, black+white specks rising")]
    sheet = Image.new("RGB", (W * 2 + 6, H * 2 + 6), (20, 20, 20))
    for i, fr in enumerate(frames):
        sheet.paste(fr, ((i % 2) * (W + 6), (i // 2) * (H + 6)))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
