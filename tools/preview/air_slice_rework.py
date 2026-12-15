"""Celestial Air Slice rework preview (4.284 plan): 8 kunai ring (r 4.5), 9 curved passes kunai->kunai (+3 round the
ring, 135 deg apart), each a quadratic curve through the target's chest (control = 2*C - mid(A,B)), alternating low/high
ends; gold spikes on the target per pass. Then the final strike: you appear in front, dash straight through (blue-white
streak + blue spikes, star on the ground), stand past them back turned; they stagger, then lie face-down (FtgClient LIE).
Normal camera (no cinematic): first person = your eyes at the kunai you land on, third person = vanilla back cam 4.
Run: python3 -I tools/preview/air_slice_rework.py out.png
"""
import math, os, sys
from PIL import Image, ImageDraw, ImageFilter
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.dirname(HERE))
import anims, ftg_cine as fc

R = 4.5
ORDER = [0, 3, 6, 1, 4, 7, 2, 5, 0, 3]   # start on kunai 0, then 9 passes
KUNAI = [(math.cos(math.tau * i / 8) * R, 0.0, math.sin(math.tau * i / 8) * R) for i in range(8)]
C = (0.0, 1.15, 0.0)  # target chest


def ends(n):
    """Pass n (1..9): from kunai ORDER[n-1] to ORDER[n]; odd passes low ends, even high."""
    a, b = KUNAI[ORDER[n - 1]], KUNAI[ORDER[n]]
    h = 0.5 if n % 2 else 2.1
    return (a[0], h, a[2]), (b[0], h, b[2])


def curve(a, b, c=C, n=24, t0=0.08, t1=0.85):
    mid = tuple((a[i] + b[i]) / 2 for i in range(3))
    p = tuple(2 * c[i] - mid[i] for i in range(3))
    out = []
    for k in range(n + 1):
        t = t0 + (t1 - t0) * k / n
        out.append(tuple((1 - t) ** 2 * a[i] + 2 * (1 - t) * t * p[i] + t * t * b[i] for i in range(3)))
    return out


def figure(pose, feet, yaw, lie=False):
    """Model faces +z; turned by yaw (rad, 0 = +z) about its feet."""
    if any(k.startswith("biped") for k in pose):
        pose = fc.as_cp(pose)
    faces = fc.faces_world(pose, (0.0, 0.0, 0.0), lie=lie)
    cy, sy = math.cos(yaw), math.sin(yaw)
    out = []
    for pts, col in faces:
        out.append(([(x * cy + z * sy + feet[0], y + feet[1], -x * sy + z * cy + feet[2]) for x, y, z in pts], col))
    return out


def yaw_to(a, b):
    return math.atan2(b[0] - a[0], b[2] - a[2])


class Cam:
    def __init__(self, pos, look, size, focal):
        self.pos, self.size, self.focal = pos, size, focal
        d = tuple(look[i] - pos[i] for i in range(3))
        l = math.sqrt(sum(c * c for c in d))
        self.fw = tuple(c / l for c in d)
        rt = (self.fw[2], 0.0, -self.fw[0])
        rl = math.sqrt(sum(c * c for c in rt)) or 1.0
        self.rt = tuple(c / rl for c in rt)
        f, r = self.fw, self.rt
        self.up = (r[1] * f[2] - r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1] - r[1] * f[0])

    def p(self, q):
        v = tuple(q[i] - self.pos[i] for i in range(3))
        z = sum(v[i] * self.fw[i] for i in range(3))
        x = sum(v[i] * self.rt[i] for i in range(3))
        y = sum(v[i] * self.up[i] for i in range(3))
        z = max(0.15, z)
        return self.size / 2 - x / z * self.focal, self.size / 2 + y / z * self.focal, z


def base(cam, size):
    img = Image.new("RGBA", (size, size), (120, 150, 200, 255))
    dr = ImageDraw.Draw(img, "RGBA")
    g = [cam.p(q) for q in ((-30, 0, -30), (30, 0, -30), (30, 0, 30), (-30, 0, 30))]
    dr.polygon([(q[0], q[1]) for q in g], fill=(95, 135, 70, 255))
    return img, dr


def seals(dr, cam, lit=None):
    for i, k in enumerate(KUNAI):
        pts = [cam.p((k[0] + math.cos(a) * 0.9, 0.02, k[2] + math.sin(a) * 0.9)) for a in [j * math.tau / 20 for j in range(21)]]
        dr.line([(q[0], q[1]) for q in pts], fill=(255, 220, 90, 255 if i == lit else 150), width=2)
        t, h = cam.p((k[0], 0.0, k[2])), cam.p((k[0], 0.45, k[2]))
        dr.line([(t[0], t[1]), (h[0], h[1])], fill=(40, 40, 40, 255), width=2)


def bodies(dr, cam, faces):
    polys = []
    for pts, col in faces:
        pp = [cam.p(q) for q in pts]
        polys.append((sum(q[2] for q in pp) / len(pp), pp, col))
    polys.sort(key=lambda t: -t[0])
    for _, pp, col in polys:
        dr.polygon([(q[0], q[1]) for q in pp], fill=col + (255,), outline=(20, 20, 20, 255))


def glow(img, draw_fn):
    """Additive-looking light: drawn on its own layer, blurred halo + sharp core."""
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    draw_fn(ImageDraw.Draw(layer, "RGBA"))
    halo = layer.filter(ImageFilter.GaussianBlur(5))
    img.alpha_composite(halo)
    img.alpha_composite(halo)
    img.alpha_composite(layer)


def trail(cam, pts, fade=1.0, blue=False):
    def f(d):
        pp = [cam.p(q) for q in pts]
        n = len(pp)
        for i in range(n - 1):
            t = i / (n - 1)
            w = max(1.0, (0.55 * (0.35 + 0.65 * math.sin(math.pi * t))) / pp[i][2] * cam.focal)
            edge = (120, 190, 255) if blue else (255, 150, 40)
            a = int(255 * fade * (0.4 + 0.6 * t))
            d.line([(pp[i][0], pp[i][1]), (pp[i + 1][0], pp[i + 1][1])], fill=edge + (a,), width=int(w))
            d.line([(pp[i][0], pp[i][1]), (pp[i + 1][0], pp[i + 1][1])], fill=(255, 255, 235, a), width=max(1, int(w * 0.35)))
    return f


def spikes(cam, c, size, blue=False):
    def f(d):
        import random
        rnd = random.Random(3)
        cc = cam.p(c)
        col = (110, 200, 255) if blue else (255, 215, 90)
        for _ in range(10):
            v = [rnd.gauss(0, 1), rnd.gauss(0, 1) * 0.7, rnd.gauss(0, 1)]
            l = math.sqrt(sum(x * x for x in v))
            L = size * (0.5 + rnd.random())
            tip = cam.p(tuple(c[i] + v[i] / l * L for i in range(3)))
            d.line([(cc[0], cc[1]), (tip[0], tip[1])], fill=col + (230,), width=2)
        r = 0.25 * size / cc[2] * cam.focal
        d.ellipse([cc[0] - r, cc[1] - r, cc[0] + r, cc[1] + r], fill=(255, 255, 255, 220))
    return f


def star_ground(cam):
    def f(d):
        idx = [0, 3, 6, 1, 4, 7, 2, 5, 0]
        pts = [cam.p((KUNAI[i][0], 0.03, KUNAI[i][2])) for i in idx]
        d.line([(q[0], q[1]) for q in pts], fill=(255, 225, 110, 200), width=2)
    return f


def overview(size):
    img = Image.new("RGBA", (size, size), (95, 135, 70, 255))
    d = ImageDraw.Draw(img, "RGBA")
    s = size / 12.0
    P = lambda q: (size / 2 + q[0] * s, size / 2 + q[2] * s)
    for i, k in enumerate(KUNAI):
        x, y = P(k)
        d.ellipse([x - 9, y - 9, x + 9, y + 9], outline=(255, 220, 90, 255), width=2)
        d.text((x - 3, y - 6), str(i), fill=(0, 0, 0))

    def f(dd):
        for n in range(1, 10):
            a, b = ends(n)
            pts = [P(q) for q in curve(a, b)]
            dd.line(pts, fill=(255, 170, 50, 230), width=3)
            dd.line(pts, fill=(255, 255, 230, 255), width=1)
    glow(img, f)
    for n in range(1, 10):
        a, b = ends(n)
        q = curve(a, b)[17]
        x, y = P(q)
        d.text((x + 3, y - 4), str(n), fill=(255, 255, 255))
    x, y = P((0, 0, 0))
    d.rectangle([x - 6, y - 4, x + 6, y + 4], fill=(60, 90, 200), outline=(0, 0, 0))
    return img


def pass_scene(n, first_person, size):
    a, b = ends(n)
    you = (KUNAI[ORDER[n]][0], 0.0, KUNAI[ORDER[n]][2])
    tgt = (0.0, 0.0, 0.0)
    yaw = yaw_to(you, tgt)
    look = (tgt[0], 1.3, tgt[2])
    if first_person:
        eye = (you[0], 1.62, you[2])
        cam = Cam(eye, look, size, 260)
    else:
        f = (math.sin(yaw), 0.0, math.cos(yaw))
        eye = (you[0] - f[0] * 4.0, 2.3, you[2] - f[2] * 4.0)
        cam = Cam(eye, look, size, 260)
    img, dr = base(cam, size)
    seals(dr, cam, lit=ORDER[n])
    faces = figure(anims.pose(), tgt, yaw + math.pi)
    ghost = (KUNAI[ORDER[n - 1]][0], 0.0, KUNAI[ORDER[n - 1]][2])
    if not first_person:
        faces += figure(anims.slash_out, you, yaw)
    bodies(dr, cam, faces)
    # The golden afterimage left at A.
    gl = Image.new("RGBA", img.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(gl, "RGBA")
    for pts, _ in figure(anims.slash_out, ghost, yaw_to(ghost, tgt)):
        pp = [cam.p(q) for q in pts]
        gd.polygon([(q[0], q[1]) for q in pp], fill=(255, 210, 80, 90))
    img.alpha_composite(gl)
    for m, fade in ((n - 2, 0.25), (n - 1, 0.55)):
        if m >= 1:
            pa, pb = ends(m)
            glow(img, trail(cam, curve(pa, pb), fade))
    glow(img, trail(cam, curve(a, b)))
    glow(img, spikes(cam, C, 0.9))
    return img


def final_scene(phase, size):
    tgt = (0.0, 0.0, 0.0)
    f = (0.0, 0.0, 1.0)              # dash direction (you came from -z, end at +z)
    you = (0.0, 0.0, 2.6)
    side = (-6.0, 2.4, 1.0)          # a third-person-ish angle from your side, for the sheet only
    cam = Cam(side if phase != "fp" else (you[0], 1.62, you[2] + 0.01), (0.0, 1.0, 1.0), size, 250)
    img, dr = base(cam, size)
    seals(dr, cam)
    if phase == "strike":
        glow(img, star_ground(cam))
        faces = figure(anims.pose(), tgt, 0.0) + figure(anims.land, you, 0.0)
        bodies(dr, cam, faces)
        glow(img, trail(cam, [(0.0, 1.1, -3.0 + 5.8 * k / 20) for k in range(21)], 1.0, blue=True))
        glow(img, spikes(cam, (0.0, 1.15, 0.0), 1.6, blue=True))
    else:
        faces = figure(anims.downed_pose, tgt, 0.0, lie=True) + figure(anims.land_rise, you, 0.0)
        bodies(dr, cam, faces)
    return img


def main():
    out = sys.argv[1]
    W = 380
    tiles = [
        (overview(W), "1. top view: 9 curved passes (kunai 0->3->6->1...)"),
        (pass_scene(4, True, W), "2. pass 4, YOUR first-person view"),
        (pass_scene(4, False, W), "3. pass 4, third person (F5)"),
        (pass_scene(7, False, W), "4. pass 7 (high pass), third person"),
        (final_scene("strike", W), "5. final strike: dash through, blue flash"),
        (final_scene("down", W), "6. ~0.6s later: they drop face-down"),
    ]
    sheet = Image.new("RGB", (W * 3, (W + 20) * 2), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    for i, (img, label) in enumerate(tiles):
        x, y = (i % 3) * W, (i // 3) * (W + 20)
        sheet.paste(img.convert("RGB"), (x, y + 20))
        d.text((x + 4, y + 4), label, fill=(0, 0, 0))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
