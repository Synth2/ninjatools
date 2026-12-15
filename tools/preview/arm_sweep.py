"""4.303 Chakra Arm Sweep preview (KuramaSweep; user's Storm 4 clip 0:31-0:34): complete Kurama mode, sneak + M1 at
someone within 6. t2 the gold arm swings up through them (orange swoosh) and launches them (vy 1.3); t11 and t19 the
arm stretches out at them in the air and punches (small bumps keep them up); then the pursuit window.
Rows = ticks, columns = your third person / your first person. Target height simulated with vanilla gravity.
Run: python3 -I tools/preview/arm_sweep.py out.png
"""
import math, os, sys
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.dirname(HERE))
import anims, air_slice_rework as ar

TARGET = (0.0, 0.0, 4.0)


def target_y(tick):
    """Feet height: launched at t2 (frozen 2t, then vy 1.3), bumped 0.35 at t11, 0.45 at t19 (slow falling down)."""
    y, vy = 0.0, 0.0
    for t in range(1, int(tick) + 1):
        if t == 4:
            vy = 1.3
        if t == 13:
            vy = 0.35
        if t == 21:
            vy = 0.45
        y += vy
        vy = (vy - 0.08) * 0.98 if vy > 0 else max(-0.2, (vy - 0.01) * 0.98)
        y = max(0.0, y)
    return y


def chest(tick):
    return (TARGET[0], target_y(tick) + 1.1, TARGET[2])


def arm_pts(to, reach=1.0):
    shoulder = (-0.45, 1.45, 0.0)
    hand = tuple(shoulder[i] + (to[i] - shoulder[i]) * reach for i in range(3))
    L = math.dist(shoulder, hand)
    elbow = (shoulder[0] + (hand[0] - shoulder[0]) * 0.45 - 0.25 * L * 0.45, shoulder[1] + (hand[1] - shoulder[1]) * 0.45 + L * 0.18,
             shoulder[2] + (hand[2] - shoulder[2]) * 0.45)
    pts = []
    for i in range(17):
        k = i / 16
        pts.append(tuple(shoulder[j] * (1 - k) ** 2 + elbow[j] * 2 * (1 - k) * k + hand[j] * k * k for j in range(3)))
    return pts


def fist(cam, c, size):
    def f(d):
        p = cam.p(c)
        r = size / p[2] * cam.focal
        d.ellipse([p[0] - r, p[1] - r, p[0] + r, p[1] + r], fill=(255, 200, 70, 200))
        d.ellipse([p[0] - r * 0.5, p[1] - r * 0.5, p[0] + r * 0.5, p[1] + r * 0.5], fill=(255, 250, 220, 230))
    return f


SCENES = [  # tick, label, your pose, arm reach, swoosh, hit
    (1.0, "t1 arm reaching (sneak + M1)", anims.crouch, 0.6, False, False),
    (2.0, "t2 SWEEP: arm swings up through them, launch", anims.apex, 1.0, True, True),
    (8.0, "t8 they fly up, arm following", anims.settle, 1.0, False, False),
    (11.0, "t11 arm stretches out: PUNCH 1", anims.slash_mid, 1.0, False, True),
    (19.0, "t19 PUNCH 2, pursuit window opens", anims.slash_mid, 1.0, False, True),
]


def base(cam, size):
    """Sky, then the ground as 1-block cells (only cells fully in front of the camera: no flipped ground looking up)."""
    img = Image.new("RGBA", (size, size), (92, 131, 68, 255))
    dr = ImageDraw.Draw(img, "RGBA")
    fl = math.hypot(cam.fw[0], cam.fw[2]) or 1.0
    hz = cam.p((cam.pos[0] + cam.fw[0] / fl * 1000, cam.pos[1], cam.pos[2] + cam.fw[2] / fl * 1000))[1]
    dr.rectangle([0, 0, size, hz], fill=(120, 150, 200, 255))
    for x in range(-30, 30):
        for z in range(-30, 30):
            q = [(x, 0, z), (x + 1, 0, z), (x + 1, 0, z + 1), (x, 0, z + 1)]
            if all(sum((c[i] - cam.pos[i]) * cam.fw[i] for i in range(3)) > 0.2 for c in q):
                pp = [cam.p(c) for c in q]
                dr.polygon([(c[0], c[1]) for c in pp], fill=(95, 135, 70, 255) if (x + z) % 2 else (90, 128, 66, 255))
    return img, dr


def draw(cam, tick, me, reach, swoosh, hit, size, show_me):
    img, dr = base(cam, size)
    c = chest(tick)
    faces = ar.figure(anims.pose(), (TARGET[0], target_y(tick), TARGET[2]), math.pi)
    if show_me:
        faces += ar.figure(me, (0.0, 0.0, 0.0), 0.0)
    faces = [(pts, col) for pts, col in faces if all(sum((q[i] - cam.pos[i]) * cam.fw[i] for i in range(3)) > 0.3 for q in pts)]
    ar.bodies(dr, cam, faces)
    pts = [q for q in arm_pts(c, reach) if sum((q[i] - cam.pos[i]) * cam.fw[i] for i in range(3)) > 0.4]
    if len(pts) >= 2:
        ar.glow(img, ar.trail(cam, pts, 0.9))
        ar.glow(img, fist(cam, pts[-1], 0.32))
    if swoosh:
        a = (1.2, 0.2, TARGET[2] - 1.4)
        b = (-0.8, c[1] + 3.2, TARGET[2] + 0.6)
        p = tuple(2 * c[i] - (a[i] + b[i]) / 2 for i in range(3))
        sw = [tuple(a[j] * (1 - k) ** 2 + p[j] * 2 * (1 - k) * k + b[j] * k * k for j in range(3)) for k in [i / 20 for i in range(2, 18)]]
        ar.glow(img, ar.trail(cam, sw, 1.0))
    if hit:
        ar.glow(img, ar.spikes(cam, c, 0.9))
    return img


def main():
    out = sys.argv[1]
    W = 380
    sheet = Image.new("RGB", (W * 2, (W + 22) * len(SCENES) + 22), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    d.text((6, 5), "your third person (F5)", fill=(0, 0, 0))
    d.text((W + 6, 5), "your first person", fill=(0, 0, 0))
    for j, (tick, lab, me, reach, swoosh, hit) in enumerate(SCENES):
        y = 22 + j * (W + 22)
        c = chest(tick)
        look = (0.0, min(4.5, (1.6 + c[1]) / 2 + 0.5), TARGET[2] * 0.7)
        tp = ar.Cam((0.8, 2.6, -5.5), look, W, 230)
        fp = ar.Cam((0.0, 1.62, 0.0), (c[0], max(1.62, c[1] - 0.6), c[2]), W, 260)
        sheet.paste(draw(tp, tick, me, reach, swoosh, hit, W, True).convert("RGB"), (0, y + 18))
        sheet.paste(draw(fp, tick, me, reach, swoosh, hit, W, False).convert("RGB"), (W, y + 18))
        d.text((6, y + 3), lab + "   (they are %.1f up)" % target_y(tick), fill=(150, 0, 0))
    sheet.save(out)
    print(out, [round(target_y(t), 1) for t in (4, 8, 11, 13, 19, 22, 30)])


if __name__ == "__main__":
    main()
