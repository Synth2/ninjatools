"""Five Elements update, Wind Release preview (WindJutsu / WindJutsuClient): 4 frames from the caster's F5 camera (over
the shoulder), a training dummy ahead:
1 Cutting Whirlwind: the 2nd blade mid-sweep (bright leading edge), the 1st fading,
2 Gale Palm: the air cannon flying at the dummy, rings rippling along it,
3 Pressure Damage (ult): the ball of crushed air over the hands, air spiralling in,
4 Pressure Damage: the vortex on the dummy (three spinning walls, dust at the foot).
Same numbers as the Java (WHIRL_REACH 11, WHIRL_HALF 55 deg, PD_R 10, PD_BALL 2.2).

Run: python3 -I tools/preview/wind_preview.py out.png
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import anims  # noqa: E402
import yinyang_preview as yy  # noqa: E402
import fire_preview as fp  # noqa: E402
import water_preview as wp  # noqa: E402

W, H, SS = yy.W, yy.H, yy.SS
DUMMY = (0.0, 0.0, 9.0)


def poly(img, cam, pts, rgba, blur=0):
    pp = [cam.p(p) for p in pts]
    if min(p[2] for p in pp) <= 0.1:
        return
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).polygon([p[:2] for p in pp], fill=rgba)
    if blur:
        layer = layer.filter(ImageFilter.GaussianBlur(blur))
    img.paste(layer, (0, 0), layer)


def arc_point(o, ang, r, y):
    # facing +z; positive angle toward -x
    return (o[0] - math.sin(ang) * r, o[1] + y, o[2] + math.cos(ang) * r)


def blade(img, cam, o, lead, start, tilt, fade):
    n = 14
    for k in range(n):
        f0, f1 = k / n, (k + 1) / n
        a0, a1 = start + (lead - start) * f0, start + (lead - start) * f1
        y0, y1 = tilt * (a0 - start) * 4, tilt * (a1 - start) * 4
        al = int(255 * 0.7 * f1 * f1 * fade)
        poly(img, cam, [arc_point(o, a0, 1.2, y0), arc_point(o, a1, 1.2, y1), arc_point(o, a1, 11, y1), arc_point(o, a0, 11, y0)],
             (240, 245, 255, al), 2)
    d = ImageDraw.Draw(img, "RGBA")
    for j in range(3):
        rr = 1.2 + 9.8 * (0.35 + j * 0.3)
        pa = cam.p(arc_point(o, lead - 0.07, rr, tilt * (lead - start) * 4))
        pb = cam.p(arc_point(o, lead, rr, tilt * (lead - start) * 4))
        d.line([pa[:2], pb[:2]], fill=(235, 245, 255, int(220 * fade)), width=3)


def whirl():
    cam = fp.f5_cam(-6.0)
    img = yy.scene_base(cam)
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, (2.0, 0.0, 7.0), 180))
    o = (0.0, 1.1, 0.0)
    half = math.radians(55)
    blade(img, cam, o, -half, half, 0.12, 0.45)
    blade(img, cam, o, half - 2 * half * 0.55, -half, -0.12, 1.0)
    fp.caster(img, cam, anims.push_pose)
    return fp.finish(img, "1  Cutting Whirlwind: three wind blades sweep across, cutting")


def gale():
    cam = fp.f5_cam(2.0)
    img = yy.scene_base(cam)
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, DUMMY, 180))
    front = (0.0, 1.3, 6.0)
    for k in range(7, -1, -1):
        c = (front[0], front[1], front[2] - k * 0.9)
        r = 1.3 * (1 - k / 8) + 0.15
        pts = [(c[0] + math.cos(a / 16 * 6.283) * r, c[1] + math.sin(a / 16 * 6.283) * r, c[2]) for a in range(16)]
        poly(img, cam, pts, (245, 248, 255, 60), 3)
    d = ImageDraw.Draw(img, "RGBA")
    for k in range(5):
        back = k * 1.4
        r = 1.4 - back * 0.15
        c = (front[0], front[1], front[2] - back)
        pts = [cam.p((c[0] + math.cos(a / 24 * 6.283) * r, c[1] + math.sin(a / 24 * 6.283) * r, c[2]))[:2] for a in range(25)]
        d.line(pts, fill=(255, 255, 255, int(200 * (1 - back / 7))), width=3)
    fp.caster(img, cam, anims.push_pose)
    return fp.finish(img, "2  Gale Palm: a palm fires an air cannon, blows them far back")


def ball():
    cam = fp.f5_cam(18.0)
    img = yy.scene_base(cam)
    c = (0.0, 1.62 + 1.6 + 2.2, 0.6)
    for i in range(14):
        k = (i * 0.37) % 1
        ang = i * 2.399 + k * 3
        dd = 2.2 + 6 * (1 - k)
        p0 = (c[0] + math.cos(ang) * dd, c[1] + math.sin(i * 1.7) * dd * 0.4, c[2] + math.sin(ang) * dd)
        p1 = (c[0] + math.cos(ang + 0.4) * (dd - 1), c[1] + math.sin(i * 1.7) * (dd - 1) * 0.4, c[2] + math.sin(ang + 0.4) * (dd - 1))
        pa, pb = cam.p(p0), cam.p(p1)
        ImageDraw.Draw(img, "RGBA").line([pa[:2], pb[:2]], fill=(235, 245, 255, int(220 * k)), width=3)
    yy.glow(img, cam, c, 2.6, 0.6, (225, 235, 255))
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    yy.disc(layer, cam, c, 2.2, (235, 240, 250), 200)
    img.paste(layer, (0, 0), layer)
    d = ImageDraw.Draw(img, "RGBA")
    px, py, z = cam.p(c)
    pr = 2.2 / z * cam.scale
    for j in range(7):
        r = pr * (0.3 + j * 0.1)
        d.arc([px - r, py - r * 0.7, px + r, py + r * 0.7], start=j * 50, end=j * 50 + 220, fill=(255, 255, 255, 230), width=3)
    fp.caster(img, cam, anims.ball_overhead_pose)
    return fp.finish(img, "3  Pressure Damage (ult): a ball of crushed air over your hands")


def vortex():
    cam = fp.f5_cam(14.0)
    img = yy.scene_base(cam)
    c = (0.0, 0.0, 16.0)
    for i in range(18):
        ang = i * 0.349
        rr = 10 * (0.4 + 0.6 * ((i * 0.61) % 1))
        k = (i * 0.37) % 1
        layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
        yy.disc(layer, cam, (c[0] + math.cos(ang) * rr, -0.5 + k * 4, c[2] + math.sin(ang) * rr), 1.2 + k, (180, 168, 150), int(90 * (1 - k)))
        layer = layer.filter(ImageFilter.GaussianBlur(6))
        img.paste(layer, (0, 0), layer)
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, (c[0] + 2, 5.0, c[2] - 1), 120))
    for w in range(3):
        rr = 10 * (0.35 + 0.3 * w)
        wp.cylinder(img, cam, (c[0], -1.0, c[2]), rr, 0.0, 14.0 - 3 * w, 28, 0.32, True, 0.05)
    fp.caster(img, cam, anims.seal_palm_pose)
    return fp.finish(img, "4  Pressure Damage: a shredding vortex spins them round and up")


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Pictures/ninjatools-previews/wind_release.png")
    old = wp.WATER_RGB
    wp.WATER_RGB = (238, 242, 250)
    sheet = Image.new("RGB", (W * 2, H * 2))
    for n, fr in enumerate((whirl(), gale(), ball(), vortex())):
        sheet.paste(fr, ((n % 2) * W, (n // 2) * H))
    wp.WATER_RGB = old
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
