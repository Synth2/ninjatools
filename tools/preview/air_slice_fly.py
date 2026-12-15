"""Celestial Air Slice "fly-through" preview (proposal after 4.284.0 looked like the old teleport version): every pass you
WARP to a kunai (Flying Thunder God) and then FLY along a curve through the target in 3 ticks, overshooting ~6 blocks past
them; trail stretches behind you. Varied angles: flat, dives from above, rising. Then the final strike (appear in front,
dash through in 2 ticks, back turned), stagger, they drop face-down.
Animated gif at real speed (2 frames per game tick, 25 ms): panel 1 your third-person cam (behind your look), panel 2
your first-person eyes, panel 3 a fixed side view of the whole thing.
Run: python3 -I tools/preview/air_slice_fly.py out.gif
"""
import math, os, sys
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.dirname(HERE))
import anims, air_slice_rework as ar

KUNAI = ar.KUNAI
C = (0.0, 1.15, 0.0)
FPT = 2           # frames per tick
FLY = 3           # ticks per pass
OVERSHOOT = 6.0
# (start kunai, start height above it, end height, sideways bend in degrees)
PASSES = [(0, 1.0, 1.2, 20), (3, 4.5, 0.4, -25), (6, 0.4, 3.8, 25), (1, 1.2, 1.0, -20), (4, 5.5, 0.3, 30),
          (7, 1.0, 1.4, -25), (2, 0.5, 4.2, 20), (5, 4.8, 0.4, -30), (0, 1.1, 1.1, 25)]
TRAIL_LIFE = 6


def path(n):
    k, h0, h1, bend = PASSES[n]
    a = (KUNAI[k][0], h0, KUNAI[k][2])
    d = (C[0] - a[0], 0.0, C[2] - a[2])
    l = math.hypot(d[0], d[2])
    d = (d[0] / l, 0.0, d[2] / l)
    r = math.radians(bend)
    e = (d[0] * math.cos(r) - d[2] * math.sin(r), 0.0, d[0] * math.sin(r) + d[2] * math.cos(r))
    b = (C[0] + e[0] * OVERSHOOT, h1, C[2] + e[2] * OVERSHOOT)
    # quadratic through C at t = 0.5
    p = tuple(2 * C[i] - (a[i] + b[i]) / 2 for i in range(3))
    return a, p, b


def at(n, t):
    a, p, b = path(n)
    return tuple((1 - t) ** 2 * a[i] + 2 * (1 - t) * t * p[i] + t * t * b[i] for i in range(3))


def tangent(n, t):
    q0, q1 = at(n, max(0, t - 0.02)), at(n, min(1, t + 0.02))
    return tuple(q1[i] - q0[i] for i in range(3))


STRIKE_FROM = (0.0, 1.15, -2.5)
STRIKE_TO = (0.0, 1.15, 2.6)


def timeline():
    """Per tick (float): what's happening. Passes 0..26, pause 27..30, appear 31, dash 31..33, stagger 33..45, down 45.."""
    return 27 + 4 + 2 + 12 + 14


def state(tick):
    s = {"trails": [], "hits": [], "you": None, "look": None, "pose": anims.slash_mid, "down": False, "blue": None,
         "star": False, "ghosts": []}
    for n in range(9):
        t0 = n * FLY
        if tick >= t0:
            u = min(1.0, (tick - t0) / FLY)
            age = tick - t0
            if age <= FLY + TRAIL_LIFE:
                fade = 1.0 if age <= FLY else max(0.0, 1 - (age - FLY) / TRAIL_LIFE)
                s["trails"].append((n, u, fade))
            if FLY * 0.5 <= age <= FLY * 0.5 + 2.5:
                s["hits"].append(1 - (age - FLY * 0.5) / 2.5)
            if age < FLY or (n == 8 and tick < 31):
                uu = min(1.0, u)
                s["you"] = at(n, uu)
                tg = tangent(n, min(uu, 0.98))
                s["look"] = tg
                if age < 0.6:
                    s["ghosts"].append(at(n - 1, 1.0) if n > 0 else None)
    if 31 <= tick < 33:
        u = (tick - 31) / 2
        s["you"] = tuple(STRIKE_FROM[i] + (STRIKE_TO[i] - STRIKE_FROM[i]) * u for i in range(3))
        s["look"] = (0, 0, 1)
        s["blue"] = (u, 1.0)
        s["trails"] = [x for x in s["trails"]]
    if tick >= 33:
        s["you"] = STRIKE_TO
        s["look"] = (0, 0, 1)
        s["pose"] = anims.land if tick < 40 else anims.land_rise
        s["blue"] = (1.0, max(0.0, 1 - (tick - 33) / 14))
        s["star"] = tick < 60
        if tick < 35.5:
            s["hits"].append(1 - (tick - 33) / 2.5)
    if 28 <= tick < 31:
        s["you"] = None  # flickering to the strike spot
    s["down"] = tick >= 45
    return s


def cams(s, size):
    you = s["you"] or STRIKE_TO
    lk = s["look"] or (0, 0, 1)
    l = math.sqrt(sum(c * c for c in lk)) or 1
    f = tuple(c / l for c in lk)
    fh = math.hypot(f[0], f[2]) or 1
    flat = (f[0] / fh, 0, f[2] / fh)
    # Third person: 4 behind along the look, eye height.
    eye = (you[0], you[1] + 0.5, you[2])
    tp = ar.Cam((eye[0] - f[0] * 4.0, max(0.3, eye[1] - f[1] * 4.0 + 0.3), eye[2] - f[2] * 4.0), eye, size, 240)
    fp = ar.Cam(eye, (eye[0] + f[0], eye[1] + f[1], eye[2] + f[2]), size, 240)
    side = ar.Cam((-7.0, 3.2, -4.5), (0.0, 1.6, 0.0), size, 230)
    return tp, fp, side


def draw(cam, s, size, show_you=True):
    img, dr = ar.base(cam, size)
    ar.seals(dr, cam)
    if s["star"]:
        ar.glow(img, ar.star_ground(cam))
    faces = []
    if s["down"]:
        faces += ar.figure(anims.downed_pose, (0, 0, 0), math.pi, lie=True)
    else:
        faces += ar.figure(anims.pose(), (0, 0, 0), math.pi)
    if show_you and s["you"]:
        lk = s["look"]
        yaw = math.atan2(lk[0], lk[2])
        feet = (s["you"][0], s["you"][1] - 1.0, s["you"][2])
        faces += ar.figure(s["pose"], feet, yaw)
    # Drop faces behind the camera (first person flying through).
    faces = [(pts, col) for pts, col in faces if all(
        sum((q[i] - cam.pos[i]) * cam.fw[i] for i in range(3)) > 0.3 for q in pts)]
    ar.bodies(dr, cam, faces)
    for n, u, fade in s["trails"]:
        if u <= 0.02:
            continue
        pts = [at(n, u * k / 16) for k in range(17)]
        pts = [q for q in pts if sum((q[i] - cam.pos[i]) * cam.fw[i] for i in range(3)) > 0.4]
        if len(pts) >= 2:
            ar.glow(img, ar.trail(cam, pts, fade))
    if s["blue"]:
        u, fade = s["blue"]
        pts = [tuple(STRIKE_FROM[i] + (STRIKE_TO[i] - STRIKE_FROM[i]) * u * k / 12 for i in range(3)) for k in range(13)]
        pts = [q for q in pts if sum((q[i] - cam.pos[i]) * cam.fw[i] for i in range(3)) > 0.4]
        if len(pts) >= 2:
            ar.glow(img, ar.trail(cam, pts, fade, blue=True))
    for h in s["hits"]:
        if h > 0 and sum((C[i] - cam.pos[i]) * cam.fw[i] for i in range(3)) > 0.5:
            ar.glow(img, ar.spikes(cam, C, 0.9 * (0.6 + 0.4 * h), blue=s["blue"] is not None))
    return img


def main():
    out = sys.argv[1]
    W = 340
    frames = []
    total = timeline()
    for fi in range(total * FPT):
        tick = fi / FPT
        s = state(tick)
        tp, fp, side = cams(s, W)
        sheet = Image.new("RGB", (W * 3, W + 20), (255, 255, 255))
        d = ImageDraw.Draw(sheet)
        for i, (cam, lab, you) in enumerate(((tp, "your third person (F5)", True), (fp, "your first person", False),
                                              (side, "fixed side view", True))):
            sheet.paste(draw(cam, s, W, you).convert("RGB"), (i * W, 20))
            d.text((i * W + 4, 4), lab, fill=(0, 0, 0))
        phase = "pass %d" % (min(8, int(tick // FLY)) + 1) if tick < 27 else ("final strike" if tick < 45 else "knockdown")
        d.text((W * 3 - 160, 4), "tick %4.1f  %s" % (tick, phase), fill=(150, 0, 0))
        frames.append(sheet.convert("P", palette=Image.ADAPTIVE, colors=128))
    durations = [25] * len(frames)
    durations[-1] = 1200
    frames[0].save(out, save_all=True, append_images=frames[1:], duration=durations, loop=0)
    # Contact strip for me to check: every 3rd tick.
    strip = Image.new("RGB", (W * 3, (W + 20) * 4), (255, 255, 255))
    for j, tick in enumerate((3.5, 5.0, 13.0, 34.0)):
        s = state(tick)
        tp, fp, side = cams(s, W)
        for i, (cam, you) in enumerate(((tp, True), (fp, False), (side, True))):
            strip.paste(draw(cam, s, W, you).convert("RGB"), (i * W, j * (W + 20) + 20))
        ImageDraw.Draw(strip).text((4, j * (W + 20) + 4), "tick %.1f" % tick, fill=(0, 0, 0))
    strip.save(out.replace(".gif", "_check.png"))
    print(out, len(frames), "frames")


if __name__ == "__main__":
    main()
