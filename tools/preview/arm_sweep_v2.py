"""Chakra TAIL sweep (v2) preview, matched beat by beat to the user's Storm 4 clip (tools/ref/storm4_armsweep_1..7.png,
Replay_2026-11-20_07-10-26.mp4 31.7-33.4 s). Left = Storm 4, right = planned Minecraft look, your third-person camera.
Beats: windup (chakra flares off your back) -> one huge flaming arm swings from behind you, over, and down through them
(clawed hand, wide band) -> they pop up ~3-4 blocks and float -> straight long arm punch (fist), Kurama-spotted burst on
contact, arm snaps back as flame streaks -> second punch -> they hang there (pursuit).
Run: python3 -I tools/preview/arm_sweep_v2.py out.png
"""
import math, os, sys, random
from PIL import Image, ImageDraw, ImageFilter
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.dirname(HERE))
import anims, air_slice_rework as ar
import arm_sweep as v1

REF = os.path.join(os.path.dirname(HERE), "ref")
T0 = (0.0, 0.0, 3.2)
SWEEP_FROM, SWEEP_TO, CONTACT = 5, 10, 9
PUNCHES = (22, 31)   # arm out over 2 ticks, contact +2


def ty(t):
    y, vy = 0.0, 0.0
    for k in range(1, int(t) + 1):
        if k == CONTACT + 1:
            vy = 0.78
        if k in (PUNCHES[0] + 3, PUNCHES[1] + 3):
            vy = 0.22
        y += vy
        vy = (vy - 0.08) * 0.98 if vy > 0 else max(-0.06, vy - 0.01)
        y = max(0.0, y)
    return y + (t - int(t)) * 0.0


def chest(t):
    return (T0[0], ty(t) + 1.1, T0[2])


def bez(pts, k):
    while len(pts) > 1:
        pts = [tuple(a[i] * (1 - k) + b[i] * k for i in range(3)) for a, b in zip(pts, pts[1:])]
    return pts[0]


def flame_band(cam, path, width, alpha=1.0, spots=False):
    """A wide flaming chakra limb along path: orange outer flame, yellow body, white core, licks on the edge."""
    def f(d):
        pp = [cam.p(q) for q in path]
        n = len(pp)
        for i in range(n - 1):
            t = i / (n - 1)
            w = width[i] if isinstance(width, list) else width
            px = max(2.0, w / pp[i][2] * cam.focal)
            lick = 1.0 + 0.25 * math.sin(i * 1.7)
            seg = [(pp[i][0], pp[i][1]), (pp[i + 1][0], pp[i + 1][1])]
            d.line(seg, fill=(255, 120, 20, int(170 * alpha)), width=int(px * 1.25 * lick))
            d.line(seg, fill=(255, 200, 50, int(230 * alpha)), width=int(px * 0.8))
            d.line(seg, fill=(255, 250, 220, int(240 * alpha)), width=max(1, int(px * 0.3)))
        if spots:
            rnd = random.Random(5)
            for i in range(2, n - 1, 3):
                r = max(1.5, (width[i] if isinstance(width, list) else width) * 0.18 / pp[i][2] * cam.focal)
                ox, oy = rnd.uniform(-r, r), rnd.uniform(-r, r)
                d.ellipse([pp[i][0] + ox - r, pp[i][1] + oy - r, pp[i][0] + ox + r, pp[i][1] + oy + r], fill=(60, 20, 0, int(200 * alpha)))
    return f


def claw(cam, at, along, size):
    def f(d):
        c = cam.p(at)
        r = size / c[2] * cam.focal
        d.ellipse([c[0] - r, c[1] - r, c[0] + r, c[1] + r], fill=(255, 210, 70, 235))
        d.ellipse([c[0] - r * 0.5, c[1] - r * 0.5, c[0] + r * 0.5, c[1] + r * 0.5], fill=(255, 255, 230, 245))
        tip = cam.p(tuple(at[i] + along[i] * size * 2.2 for i in range(3)))
        dx, dy = tip[0] - c[0], tip[1] - c[1]
        for s in (-0.5, 0.0, 0.5):
            ca, sa = math.cos(s), math.sin(s)
            ex, ey = c[0] + dx * ca - dy * sa, c[1] + dx * sa + dy * ca
            d.line([(c[0], c[1]), (ex, ey)], fill=(255, 230, 120, 240), width=max(2, int(r * 0.45)))
    return f


def spotted_burst(cam, at, size):
    def f(d):
        c = cam.p(at)
        r = size / c[2] * cam.focal
        rnd = random.Random(9)
        pts = []
        for k in range(14):
            a = k / 14 * math.tau
            rr = r * rnd.uniform(0.75, 1.25)
            pts.append((c[0] + math.cos(a) * rr * 1.4, c[1] + math.sin(a) * rr * 0.8))
        d.polygon(pts, fill=(255, 205, 40, 235))
        d.ellipse([c[0] - r * 0.5, c[1] - r * 0.35, c[0] + r * 0.5, c[1] + r * 0.35], fill=(255, 250, 200, 240))
        for _ in range(7):
            sx, sy, sr = c[0] + rnd.uniform(-r, r) * 1.2, c[1] + rnd.uniform(-r, r) * 0.6, r * rnd.uniform(0.12, 0.25)
            d.ellipse([sx - sr, sy - sr, sx + sr, sy + sr], fill=(70, 25, 0, 220))
    return f


def streaks(cam, a, b, k):
    """The arm snapping back: flame streaks flying from the target back toward you (k 0..1), dark tips."""
    def f(d):
        rnd = random.Random(4)
        for _ in range(5):
            off = (rnd.uniform(-0.6, 0.6), rnd.uniform(-0.5, 0.5), rnd.uniform(-0.3, 0.3))
            s = 0.2 + 0.6 * k
            p0 = tuple(b[i] + (a[i] - b[i]) * s + off[i] for i in range(3))
            p1 = tuple(b[i] + (a[i] - b[i]) * (s + 0.25) + off[i] for i in range(3))
            q0, q1 = cam.p(p0), cam.p(p1)
            w = max(2, int(0.25 / q0[2] * cam.focal))
            d.line([(q0[0], q0[1]), (q1[0], q1[1])], fill=(255, 140, 30, int(230 * (1 - k * 0.6))), width=w)
            d.line([(q1[0] * 0.8 + q0[0] * 0.2, q1[1] * 0.8 + q0[1] * 0.2), (q1[0], q1[1])], fill=(50, 15, 0, 220), width=w)
    return f


def open_claw(cam, at, along, size):
    """Kurama's open hand at the end of the arm: palm + 4 spread fingers + thumb, claws out."""
    def f(d):
        c = cam.p(at)
        r = size / c[2] * cam.focal
        d.ellipse([c[0] - r * 0.8, c[1] - r * 0.8, c[0] + r * 0.8, c[1] + r * 0.8], fill=(255, 225, 120, 240))
        tip = cam.p(tuple(at[i] + along[i] * size * 2.4 for i in range(3)))
        dx, dy = tip[0] - c[0], tip[1] - c[1]
        for s in (-0.9, -0.35, 0.0, 0.35, 1.5):
            ca, sa = math.cos(s), math.sin(s)
            ex, ey = c[0] + dx * ca - dy * sa, c[1] + dx * sa + dy * ca
            d.line([(c[0], c[1]), (ex, ey)], fill=(255, 240, 190, 245), width=max(2, int(r * 0.42)))
            d.ellipse([ex - r * 0.18, ey - r * 0.18, ex + r * 0.18, ey + r * 0.18], fill=(255, 250, 230, 250))
    return f


def claw_marks(cam, c, k, flip):
    """The rake: 4 parallel gashes across them (orange, dark core, tapered ends), fading as k goes 0 -> 1."""
    def f(d):
        a = (-1.3, -0.9, 0.3) if not flip else (1.3, -0.9, 0.3)
        b = tuple(-x for x in a)
        perp = (0.0, 0.32, 0.0) if True else None
        for j in range(4):
            o = (j - 1.5) * 0.36
            p0 = tuple(c[i] + a[i] + (o if i == 1 else 0) for i in range(3))
            p1 = tuple(c[i] + b[i] + (o if i == 1 else 0) for i in range(3))
            pts = [cam.p(tuple(p0[i] + (p1[i] - p0[i]) * u / 10 for i in range(3))) for u in range(11)]
            for u in range(10):
                taper = math.sin(math.pi * (u + 0.5) / 10)
                w = max(1.0, 0.32 * taper / pts[u][2] * cam.focal)
                al = int(240 * (1 - k))
                seg = [(pts[u][0], pts[u][1]), (pts[u + 1][0], pts[u + 1][1])]
                d.line(seg, fill=(255, 150, 30, al), width=int(w * 1.6))
                d.line(seg, fill=(255, 215, 60, al), width=int(w))
                d.line(seg, fill=(45, 12, 0, al), width=max(1, int(w * 0.45)))
    return f


SHOULDER = (0.35, 1.45, 0.0)
TAIL_ROOT = (0.0, 0.85, -0.25)


def scene(t, size):
    c = chest(t)
    eye = (0.0, 1.62, 0.0)
    look = (T0[0] - eye[0], 1.1 - eye[1] + 0.6, T0[2] - eye[2])  # you keep looking where you aimed; we never move your camera
    l = math.sqrt(sum(x * x for x in look))
    look = tuple(x / l for x in look)
    tp = ar.Cam(tuple(eye[i] - look[i] * 4.0 for i in range(3)), tuple(eye[i] + look[i] for i in range(3)), size, 230)
    img, dr = v1.base(tp, size)
    me = anims.crouch if t < SWEEP_FROM else anims.apex if t < 16 else anims.slash_mid if t >= PUNCHES[0] else anims.settle
    faces = ar.figure(anims.pose(), (T0[0], ty(t), T0[2]), math.pi) + ar.figure(me, (0.0, 0.0, 0.0), 0.0)
    ar.bodies(dr, tp, faces)
    if t < SWEEP_FROM:   # windup: chakra flaring off the back
        for k in range(9):
            a = -1.2 + k * 0.3
            g = 0.6 + 0.4 * t / SWEEP_FROM
            path = [TAIL_ROOT, (math.sin(a) * 1.0 * g, 1.2 + 0.4 * g, -0.9 * g), (math.sin(a) * 2.0 * g, 1.6 + 1.6 * g * math.cos(a), -1.6 * g)]
            ar.glow(img, flame_band(tp, [bez(path, i / 12) for i in range(13)], [0.32 * (1 - i / 13) + 0.05 for i in range(13)], 0.85))
    if SWEEP_FROM <= t <= SWEEP_TO + 2:   # the sweep: from behind you, over, down through them and up
        ctrl = [(3.4, 0.5, -0.8), (5.2, 0.4, 2.8), (1.0, 0.8, T0[2]), (-1.8, 2.8, T0[2] + 0.4), (-2.0, 4.6, T0[2])]
        head = min(1.0, (t - SWEEP_FROM) / (SWEEP_TO - SWEEP_FROM)) ** 1.6  # slow start, whips at the end
        tail = max(0.0, head - 0.55) if t <= SWEEP_TO else min(1.0, 0.45 + (t - SWEEP_TO) * 0.25)
        n = 26
        # Each tail stays rooted at your lower back; its TIP rides the sweep arc, the body curving behind the motion.
        for ghost in (0.18, 0.09, 0.0):
            hk = max(0.0, head - ghost)
            for j, off in enumerate((-0.5, -0.17, 0.17, 0.5)):
                cj = [(q[0], q[1] + off * (1.0 + q[1] * 0.3), q[2] + off * 0.6) for q in ctrl]
                tip = bez(cj, hk)
                back = bez(cj, max(0.0, hk - 0.25))
                mid = tuple(TAIL_ROOT[i] * 0.35 + tip[i] * 0.35 + back[i] * 0.3 for i in range(3))
                mid = (mid[0], mid[1] + 0.6, mid[2] - 0.4)
                path = [bez([TAIL_ROOT, mid, tip], i / n) for i in range(n + 1)]
                width = [0.6 * (1 - i / (n + 1)) ** 0.7 + 0.05 for i in range(n + 1)]
                fade = (1.0 if t <= SWEEP_TO else 0.6) * (1.0 - ghost * 3.5) * (0.8 + 0.2 * (j % 2))
                ar.glow(img, flame_band(tp, path, width, fade))
    if CONTACT <= t <= CONTACT + 2:
        ar.glow(img, ar.spikes(tp, c, 1.1))
    for p0 in PUNCHES:
        if p0 <= t <= p0 + 2:   # straight arm stretching out
            k = (t - p0) / 2
            hand = tuple(SHOULDER[i] + (c[i] - SHOULDER[i]) * k for i in range(3))
            path = [tuple(SHOULDER[i] + (hand[i] - SHOULDER[i]) * j / 12 for i in range(3)) for j in range(13)]
            ar.glow(img, flame_band(tp, path, 0.55))
            ar.glow(img, open_claw(tp, hand, tuple((c[i] - SHOULDER[i]) / max(0.1, math.dist(c, SHOULDER)) for i in range(3)), 0.5))
        if p0 + 2 <= t <= p0 + 3:   # the rake itself: the spotted chakra hand smearing across them
            ar.glow(img, spotted_burst(tp, c, 1.1))
        if p0 + 3 <= t <= p0 + 7:   # what it leaves: claw marks across them, fading
            ar.glow(img, claw_marks(tp, c, (t - p0 - 3) / 4.5, p0 == PUNCHES[1]))
    return img


BEATS = [(1, 3, "windup: chakra tails fan out from your lower back"), (2, 8, "a bundle of chakra tails sweeps low round in front of you"),
         (3, 9, "the tails whip up through them and lift them"), (4, 16, "they pop up ~3.5 blocks and float, on screen"),
         (5, 23, "arm shoots out, open clawed hand"), (6, 24, "the claw rakes across them (spotted chakra smear)"),
         (7, 35, "4 claw marks left across them; 2nd claw done, they hang (pursuit)")]


def main():
    out = sys.argv[1]
    W = 380
    H = int(W * 620 / 1110)
    sheet = Image.new("RGB", (W * 2 + 10, (W + 24) * len(BEATS) + 24), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    d.text((6, 6), "STORM 4 (your clip)", fill=(0, 0, 0))
    d.text((W + 16, 6), "PLANNED (your third-person camera)", fill=(0, 0, 0))
    for j, (ri, t, lab) in enumerate(BEATS):
        y = 24 + j * (W + 24)
        ref = Image.open(os.path.join(REF, "storm4_armsweep_%d.png" % ri)).convert("RGB")
        sheet.paste(ref, (0, y + 18 + (W - ref.height) // 2))
        sheet.paste(scene(t, W).convert("RGB"), (W + 10, y + 18))
        d.text((6, y + 3), "tick %d: %s   (they are %.1f up)" % (t, lab, ty(t)), fill=(150, 0, 0))
    sheet.save(out)
    print(out, [round(ty(k), 1) for k in (12, 16, 20, 24, 30, 36, 45)])


if __name__ == "__main__":
    main()
