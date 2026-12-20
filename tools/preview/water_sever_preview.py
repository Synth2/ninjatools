"""Water Severing Wave (Suidanha) preview (WaterJutsu / WaterJutsuClient): 2 frames from the caster's F5 camera
(over the shoulder), a training dummy 10 blocks ahead:
1 Initial pressurized water jet firing straight from mouth height (14-block reach, razor core + water1.png tube).
2 Mid-sweep cut slicing across the dummy with thin mist wake, spray burst at tip, and upward combo pop.

Run: python3 -I tools/preview/water_sever_preview.py out.png
"""
import io
import math
import os
import sys
import zipfile

from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import anims  # noqa: E402
import yinyang_preview as yy  # noqa: E402
import fire_preview as fp  # noqa: E402

W, H = yy.W, yy.H
with zipfile.ZipFile(fp.SC_JAR) as z:
    WATER = Image.open(io.BytesIO(z.read("assets/narutomod/textures/water1.png"))).convert("RGB")
_avg = WATER.resize((1, 1), Image.BOX).getpixel((0, 0))
WATER_RGB = tuple(min(255, int(c * t)) for c, t in zip(_avg, (0.82, 0.95, 1.0)))
MOUTH = (0.0, 1.44, 0.55)
DUMMY = (0.0, 0.0, 10.0)


def lerp3(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def draw_jet(img, cam, start, tip, wake_tips):
    # Thin translucent mist wake behind the sweeping jet.
    if wake_tips:
        wake = Image.new("RGBA", img.size, (0, 0, 0, 0))
        dw = ImageDraw.Draw(wake)
        n = len(wake_tips)
        for i in range(n):
            p0 = wake_tips[i]
            p1 = wake_tips[i + 1] if i + 1 < n else tip
            k = (i + 1) / (n + 1)
            a0, a1 = cam.p(p0), cam.p(p1)
            if a0[2] > 0.1 and a1[2] > 0.1:
                dw.line([a0[:2], a1[:2]], fill=(215, 245, 255, int(140 * k)), width=max(2, int(0.11 * k / a1[2] * cam.scale)))
            m0 = lerp3(start, p0, 0.65)
            m1 = lerp3(start, p1, 0.65)
            b0, b1 = cam.p(m0), cam.p(m1)
            if b0[2] > 0.1 and b1[2] > 0.1:
                dw.line([b0[:2], b1[:2]], fill=(230, 248, 255, int(90 * k)), width=max(1, int(0.07 * k / b1[2] * cam.scale)))
        wake = wake.filter(ImageFilter.GaussianBlur(2))
        img.paste(wake, (0, 0), wake)

    # Outer cyan glow ribbon (subtle, no screen flash).
    glow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    dg = ImageDraw.Draw(glow)
    pts = [lerp3(start, tip, k / 7.0) for k in range(8)]
    for k in range(7):
        pa, pb = cam.p(pts[k]), cam.p(pts[k + 1])
        if pa[2] <= 0.1 or pb[2] <= 0.1:
            continue
        r = 0.085 * (1.0 - 0.35 * (k / 7.0))
        w = max(2, int(r * 2.6 / pa[2] * cam.scale))
        dg.line([pa[:2], pb[:2]], fill=(140, 230, 255, 72), width=w)
    glow = glow.filter(ImageFilter.GaussianBlur(3))
    img.paste(glow, (0, 0), glow)

    # Pressurized water tube + crisp white core line.
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for k in range(7):
        pa, pb = cam.p(pts[k]), cam.p(pts[k + 1])
        if pa[2] <= 0.1 or pb[2] <= 0.1:
            continue
        t = k / 7.0
        r = 0.045 if k == 0 else (0.022 if k == 6 else 0.085 * (1.0 - 0.35 * t))
        w_wat = max(2, int(r * 2.0 / pa[2] * cam.scale))
        w_core = max(1, int(0.064 / pa[2] * cam.scale))
        d.line([pa[:2], pb[:2]], fill=WATER_RGB + (230,), width=w_wat)
        d.line([pa[:2], pb[:2]], fill=(245, 252, 255, 235), width=w_core)

    # Small crisp spray discs at mouth and cutting tip.
    pm = cam.p(start)
    if pm[2] > 0.1:
        pr = max(2, int(0.22 / pm[2] * cam.scale))
        d.ellipse([pm[0] - pr, pm[1] - pr, pm[0] + pr, pm[1] + pr], fill=(235, 250, 255, 140))
    for i in range(4):
        ang = i * 1.5708 + 0.5
        k = (0.25 + 0.2 * i) % 1.0
        sp = (tip[0] + math.cos(ang) * 0.35 * k, tip[1] + (0.15 + 0.25 * math.sin(ang * 2)) * k, tip[2] + math.sin(ang) * 0.35 * k)
        ps = cam.p(sp)
        if ps[2] > 0.1:
            pr = max(2, int((0.2 + 0.18 * k) / ps[2] * cam.scale))
            d.ellipse([ps[0] - pr, ps[1] - pr, ps[0] + pr, ps[1] + pr], fill=(255, 255, 255, int(155 * (1 - k))))
    img.paste(layer, (0, 0), layer)


def frame_straight():
    cam = fp.f5_cam(10.0)
    img = yy.scene_base(cam)
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, DUMMY, 180))
    tip = (0.0, 1.25, 14.0)
    draw_jet(img, cam, MOUTH, tip, [])
    fp.caster(img, cam, anims.seal_palm_pose)
    return fp.finish(img, "1  Water Severing Wave: razor-thin pressurized jet (14-block reach)")


def frame_sweep():
    cam = fp.f5_cam(12.0)
    img = yy.scene_base(cam)
    # Dummy popped slightly up & sideways after being cut.
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, (0.3, 0.65, 10.0), 180))
    wake = [
        (-0.8, 1.32, 13.9),
        (0.8, 1.35, 13.9),
        (2.4, 1.38, 13.7),
        (3.8, 1.40, 13.4),
    ]
    tip = (5.0, 1.42, 12.9)
    draw_jet(img, cam, MOUTH, tip, wake)
    fp.caster(img, cam, anims.seal_palm_pose)
    return fp.finish(img, "2  Mid-sweep: follows your aim, breaks guards, pops target for follow-up")


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Pictures/ninjatools-previews/water_severing_wave.png")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    sheet = Image.new("RGB", (W * 2, H))
    sheet.paste(frame_straight(), (0, 0))
    sheet.paste(frame_sweep(), (W, 0))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
