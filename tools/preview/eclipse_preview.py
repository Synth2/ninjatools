"""Yin-Yang Release: Eclipse preview (YinYangEclipse / YinYangEclipseClient): 4 frames from the caster's F5 camera
(behind and above the head, looking toward the target point, tilted up to the sky):
1 rise (t16): a white and a black sun arc up out of the raised hands,
2 orbit (t56): sky dimming, the suns circling tight with white/black trails over the target,
3 eclipse (t108): dark sky, black disc + white rim + corona streamers, black lightning, light drained up from the ground,
4 impact (t127): the pillar (white glow, black core) on the ground, shockwave rings, specks.
Same numbers as the Java: RISE 24, MERGE 96, FALL 120, IMPACT 124, HIGH 18, ORBIT 7, HIT_R 10.

Run: python3 -I tools/preview/eclipse_preview.py out.png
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
import yinyang_preview as yy  # noqa: E402

W, H, SS = yy.W, yy.H, yy.SS
RISE, MERGE, FALL, IMPACT = 24, 96, 120, 124
HIGH, ORBIT, HIT_R = 18.0, 7.0, 10.0
CASTER = (0.0, 0.0, 0.0)
GROUND = (0.0, 0.0, 15.0)   # the target point, 15 blocks ahead (+z)
TOP = (GROUND[0], GROUND[1] + HIGH, GROUND[2])


def ease(k):
    k = max(0.0, min(1.0, k))
    return k * k * (3 - 2 * k)


def ease_out(k):
    k = max(0.0, min(1.0, k))
    return 1 - (1 - k) ** 3


def darkness(a):
    if a < RISE:
        return 0.0
    if a < MERGE:
        return 0.68 * ease((a - RISE) / (MERGE - RISE))
    if a < IMPACT:
        return 0.68
    return 0.68 * (1 - ease((a - IMPACT) / 34))


def start_angle():
    return math.atan2(GROUND[2] - CASTER[2], GROUND[0] - CASTER[0]) + math.pi / 2


def sun(a, i):
    a0 = start_angle() + i * math.pi
    if a < RISE:
        k = ease(a / RISE)
        hands = (CASTER[0] + math.cos(a0) * 0.5, CASTER[1] + 2.6, CASTER[2] + math.sin(a0) * 0.5)
        end = (TOP[0] + math.cos(a0) * ORBIT, TOP[1], TOP[2] + math.sin(a0) * ORBIT)
        ctrl = tuple((hands[j] + end[j]) / 2 + (8 if j == 1 else 0) for j in range(3))
        p1 = tuple(hands[j] + (ctrl[j] - hands[j]) * k for j in range(3))
        p2 = tuple(ctrl[j] + (end[j] - ctrl[j]) * k for j in range(3))
        return tuple(p1[j] + (p2[j] - p1[j]) * k for j in range(3))
    t = min(a, MERGE) - RISE
    span = MERGE - RISE
    ang = a0 + 0.06 * t + 0.0022 * t * t
    r = ORBIT * (1 - ease(t / span))
    bob = 0.6 * math.sin(t * 0.21 + i * math.pi) * (1 - t / span)
    return (TOP[0] + math.cos(ang) * r, TOP[1] + bob, TOP[2] + math.sin(ang) * r)


def sun_radius(a):
    if a < RISE:
        return 0.3 + 1.9 * ease_out(a / RISE)
    return 2.2 + 0.6 * ease((a - RISE) / (MERGE - RISE))


def eclipse_radius(a):
    r = 2.8 + 1.4 * ease_out((a - MERGE) / 8)
    if a > FALL - 8:
        r *= 1 - 0.25 * ease((a - (FALL - 8)) / 8)
    if a > FALL:
        r *= 1 - ease((a - FALL) / (IMPACT - FALL + 2))
    return r


def pillar_width(a):
    if a < IMPACT:
        return 2.4
    t = a - IMPACT
    if t < 4:
        return 2.4 + 1.8 * ease_out(t / 4)
    return 4.2 * (1 - ease((t - 4) / 26))


def f5_cam(pitch_up):
    """F5: 4 blocks behind the head along the look, the look tilted up by pitch_up degrees."""
    eye = (CASTER[0], CASTER[1] + 1.62, CASTER[2])
    p = math.radians(pitch_up)
    look = (0.0, math.sin(p), math.cos(p))
    cam_pos = tuple(eye[j] - look[j] * 4.0 for j in range(3))
    target = tuple(eye[j] + look[j] * 10 for j in range(3))
    return yy.Cam(cam_pos, target, fov=70)


def darken(img, k):
    if k <= 0:
        return
    layer = Image.new("RGBA", img.size, (3, 3, 9, int(255 * k)))
    img.paste(layer, (0, 0), layer)


def line(img, cam, a, b, width, rgba):
    pa, pb = cam.p(a), cam.p(b)
    if pa[2] <= 0.06 or pb[2] <= 0.06:
        return
    w = max(1, int(width * 2 / ((pa[2] + pb[2]) / 2) * cam.scale))
    ImageDraw.Draw(img, "RGBA").line([pa[:2], pb[:2]], fill=rgba, width=w)


def trail(img, cam, a, i):
    col = (255, 255, 255) if i == 0 else (5, 5, 12)
    prev = None
    n = 16
    for j in range(n + 1):
        at = a - j * 0.9
        if at < 0:
            break
        p = sun(at, i)
        if prev is not None:
            k = 1 - j / n
            line(img, cam, prev, p, sun_radius(a) * 0.55 * k, col + (int(190 * k),))
        prev = p


def drain(img, cam, a):
    rr = random.Random(173)
    for i in range(26):
        ang = rr.random() * math.pi * 2
        far = 9 + rr.random() * 5
        period = 16 + rr.random() * 10
        p = ((a + rr.random() * period) / period) % 1.0
        prev = None
        for seg in range(6):
            q = min(1.0, p + seg * 0.05)
            r = far * (1 - q * q)
            y = q * HIGH
            tw = ang + q * 1.2
            at = (GROUND[0] + math.cos(tw) * r, GROUND[1] + y, GROUND[2] + math.sin(tw) * r)
            if prev is not None:
                line(img, cam, prev, at, 0.05, (255, 255, 255, int(215 * (1 - seg / 6))))
            prev = at


def black_lightning(img, cam, c, r, a, k, big):
    rnd = random.Random(7919 * 3 + int(a / 2) * 31 + (5 if big else 0))
    lines = []
    reach = r * (1.9 if big else 1.2)
    for _ in range(10 if big else 2 + round(5 * k)):
        d = yy.unit(rnd)
        ln = reach * (0.4 + rnd.random() * 0.8) * k
        yy.jagged([c[j] + d[j] * r * 1.02 for j in range(3)], [c[j] + d[j] * (r + ln) for j in range(3)], rnd, lines, ln > reach * 0.8)
    w = 0.09 if big else 0.05
    for wdt, col in ((w, (5, 0, 8, 242)), (w * 0.28, (255, 255, 255, 242))):
        for p, q in lines:
            line(img, cam, p, q, wdt, col)


def corona(img, cam, c, r, a):
    px, py, z = cam.p(c)
    pr = r / z * cam.scale
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.ellipse([px - pr * 2.4, py - pr * 2.4, px + pr * 2.4, py + pr * 2.4], fill=(235, 238, 255, 90))
    d.ellipse([px - pr * 1.5, py - pr * 1.5, px + pr * 1.5, py + pr * 1.5], fill=(255, 255, 255, 200))
    layer = layer.filter(ImageFilter.GaussianBlur(pr * 0.25))
    img.paste(layer, (0, 0), layer)
    rnd = random.Random(31 + int(a / 2))
    dd = ImageDraw.Draw(img, "RGBA")
    for i in range(28):
        ang = (i + rnd.random() * 0.6) / 28 * 6.2832
        ln = 0.5 + rnd.random() * (2.2 if rnd.random() < 0.2 else 1.0)
        x0, y0 = px + math.cos(ang) * pr * 1.04, py + math.sin(ang) * pr * 1.04
        x1, y1 = px + math.cos(ang) * pr * (1.04 + ln), py + math.sin(ang) * pr * (1.04 + ln)
        dd.line([(x0, y0), (x1, y1)], fill=(255, 255, 255, 140), width=max(1, int(0.09 * 2 / z * cam.scale)))


def ring(img, cam, c, r_in, r_out, rgba):
    """A flat ring on the ground (polygon strip)."""
    d = ImageDraw.Draw(img, "RGBA")
    n = 64
    for i in range(n):
        a0, a1 = i / n * 6.2832, (i + 1) / n * 6.2832
        pts = [(c[0] + math.cos(a0) * r_in, c[1], c[2] + math.sin(a0) * r_in), (c[0] + math.cos(a0) * r_out, c[1], c[2] + math.sin(a0) * r_out),
               (c[0] + math.cos(a1) * r_out, c[1], c[2] + math.sin(a1) * r_out), (c[0] + math.cos(a1) * r_in, c[1], c[2] + math.sin(a1) * r_in)]
        pp = [cam.p(p) for p in pts]
        if min(p[2] for p in pp) > 0.1:
            d.polygon([p[:2] for p in pp], fill=rgba)


def dummy(img, cam, feet, tint=None):
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose if hasattr(anims, "gut_punched_pose") else anims.ball_overhead_pose, feet, 180),
                  tint)


def frame(a, label):
    pitch = {16: 22, 56: 30, 108: 30, 127: 14}[int(a)]
    cam = f5_cam(pitch)
    img = yy.scene_base(cam)
    if a < IMPACT + 1:
        dummy(img, cam, GROUND)
    darken(img, darkness(a))
    if a < MERGE:
        for i in (1, 0):
            trail(img, cam, a, i)
        r = sun_radius(a)
        w, b = sun(a, 0), sun(a, 1)
        for c, white in sorted(((w, True), (b, False)), key=lambda t: -cam.p(t[0])[2]):
            if white:
                yy.glow(img, cam, c, r, 1.0)
                yy.disc(img, cam, c, r, (255, 255, 255))
            else:
                yy.corona(img, cam, c, r, 0.7, 1.5)
                yy.disc(img, cam, c, r, (4, 4, 7))
                if a > RISE:
                    black_lightning(img, cam, c, r, a, 0.4 + 0.6 * (a - RISE) / (MERGE - RISE), False)
    elif a < IMPACT:
        drain(img, cam, a)
        r = eclipse_radius(a)
        corona(img, cam, TOP, r, a)
        yy.disc(img, cam, TOP, r * 1.07, (255, 255, 255))
        yy.disc(img, cam, TOP, r, (0, 0, 0))
        black_lightning(img, cam, TOP, r, a, 1.0, True)
    if a >= IMPACT:
        t = a - IMPACT
        for i, span in ((0, 14.0), (1, 22.0)):
            k = t / span
            if k < 1:
                rr = HIT_R * 1.8 * ease_out(k)
                ring(img, cam, (GROUND[0], 0.05, GROUND[2]), rr * 0.86, rr, (255, 255, 255, int(240 * (1 - k))))
                ring(img, cam, (GROUND[0], 0.05, GROUND[2]), rr * 0.8, rr * 0.86, (0, 0, 0, int(230 * (1 - k))))
        pw = pillar_width(a)
        top = (TOP[0], TOP[1] + 6, TOP[2])
        bot = (GROUND[0], GROUND[1], GROUND[2])
        layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
        pa, pb = cam.p(top), cam.p(bot)
        ImageDraw.Draw(layer).line([pa[:2], pb[:2]], fill=(235, 238, 255, 150), width=int(pw * 3.8 / pb[2] * cam.scale))
        layer = layer.filter(ImageFilter.GaussianBlur(pw / pb[2] * cam.scale * 0.5))
        img.paste(layer, (0, 0), layer)
        line(img, cam, top, bot, pw * 0.5, (255, 255, 255, 255))
        line(img, cam, top, bot, pw * 0.16, (0, 0, 0, 255))
        rnd = random.Random(5)
        dd = ImageDraw.Draw(img, "RGBA")
        for i in range(160):
            ang = rnd.random() * 6.283
            d = math.sqrt(rnd.random()) * HIT_R
            p = cam.p((GROUND[0] + math.cos(ang) * d, 0.3 + rnd.random() * 2.5, GROUND[2] + math.sin(ang) * d))
            s = max(2, int(0.06 / p[2] * cam.scale))
            col = (255, 255, 255, 230) if i % 2 else (0, 0, 0, 230)
            dd.rectangle([p[0] - s, p[1] - s, p[0] + s, p[1] + s], fill=col)
        flash = max(0.0, 0.5 * (1 - t / 9))
        if flash:
            layer = Image.new("RGBA", img.size, (255, 255, 255, int(255 * flash)))
            img.paste(layer, (0, 0), layer)
    pose = anims.ball_overhead_pose if a < FALL else anims.ball_overhead_pose
    yy.draw_faces(img, cam, yy.body_faces(pose, CASTER, 180))
    img = img.resize((W, H), Image.LANCZOS)
    ImageDraw.Draw(img).text((10, 8), label, fill=(255, 255, 255))
    return img


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Pictures/ninjatools-previews/yinyang_eclipse.png")
    frames = [(16, "1  rise (0.8s): two suns leave the raised hands"), (56, "2  orbit (2.8s): sky dims, they circle tighter, pull in"),
              (108, "3  eclipse (5.4s): black disc, white corona, black lightning"), (127, "4  impact (6.3s): pillar + shockwave")]
    sheet = Image.new("RGB", (W * 2, H * 2))
    for n, (a, label) in enumerate(frames):
        sheet.paste(frame(float(a), label), ((n % 2) * W, (n // 2) * H))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
