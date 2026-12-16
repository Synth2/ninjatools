"""Five Elements update, Water Release preview (WaterJutsu / WaterJutsuClient): 4 frames from the caster's F5 camera
(over the shoulder), a training dummy 12 blocks ahead. Water uses ShinobiCraft's own water1.png (read from the SC jar):
1 Water Wall: two spinning walls of water round you, foam on top,
2 Great Waterfall: the torrent pouring onto the dummy from 16 up, spray at the bottom,
3 Great Waterfall: the ring wave racing out,
4 Water Fang Bullet: four twisting drills curving out of the ground into the dummy.
Same numbers as the Java (WALL_R 2.6, WALL_H 4.5, FALL_R 4, FALL_HIGH 16, WAVE_R 9, FANG_R 3).

Run: python3 -I tools/preview/water_preview.py out.png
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

W, H, SS = yy.W, yy.H, yy.SS
with zipfile.ZipFile(fp.SC_JAR) as z:
    WATER = Image.open(io.BytesIO(z.read("assets/narutomod/textures/water1.png"))).convert("RGB")
# The texture's average colour, lightened like the 0.85/0.95/1.0 tint in game.
_avg = WATER.resize((1, 1), Image.BOX).getpixel((0, 0))
WATER_RGB = tuple(min(255, int(c * t)) for c, t in zip(_avg, (0.85, 0.95, 1.0)))
CASTER = (0.0, 0.0, 0.0)
DUMMY = (0.0, 0.0, 12.0)


def quad(layer, cam, pts, rgba):
    pp = [cam.p(p) for p in pts]
    if min(p[2] for p in pp) <= 0.1:
        return
    ImageDraw.Draw(layer).polygon([p[:2] for p in pp], fill=rgba)


def cylinder(img, cam, c, r, y0, y1, n, alpha, stripes=True, alpha_top=None):
    """Water wall: translucent quads, far side first, light streaks running along it."""
    alpha_top = alpha if alpha_top is None else alpha_top
    faces = []
    for i in range(n):
        a0, a1 = i / n * 6.283, (i + 1) / n * 6.283
        p = [(c[0] + math.cos(a0) * r, c[1] + y0, c[2] + math.sin(a0) * r), (c[0] + math.cos(a1) * r, c[1] + y0, c[2] + math.sin(a1) * r),
             (c[0] + math.cos(a1) * r, c[1] + y1, c[2] + math.sin(a1) * r), (c[0] + math.cos(a0) * r, c[1] + y1, c[2] + math.sin(a0) * r)]
        depth = sum(cam.p(q)[2] for q in p) / 4
        faces.append((depth, p, i))
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for _, p, i in sorted(faces, key=lambda f: -f[0]):
        quad(layer, cam, p, WATER_RGB + (int(255 * (alpha + alpha_top) / 2),))
        if stripes and i % 2 == 0:
            a = p[0]
            b = (p[3][0], p[3][1], p[3][2])
            pa, pb = cam.p(a), cam.p(b)
            if pa[2] > 0.1 and pb[2] > 0.1:
                d.line([pa[:2], pb[:2]], fill=(235, 245, 255, 110), width=max(1, int(0.08 / pa[2] * cam.scale)))
    img.paste(layer, (0, 0), layer)


def foam(img, cam, c, r_in, r_out, y, rgba=(255, 255, 255, 170)):
    pts_o = [cam.p((c[0] + math.cos(a / 32 * 6.283) * r_out, c[1] + y, c[2] + math.sin(a / 32 * 6.283) * r_out))[:2] for a in range(32)]
    pts_i = [cam.p((c[0] + math.cos(a / 32 * 6.283) * r_in, c[1] + y, c[2] + math.sin(a / 32 * 6.283) * r_in))[:2] for a in range(32)]
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).polygon(pts_o, fill=rgba)
    ImageDraw.Draw(layer).polygon(pts_i, fill=(0, 0, 0, 0))
    layer = layer.filter(ImageFilter.GaussianBlur(3))
    img.paste(layer, (0, 0), layer)


def spray(img, cam, c, r, n, h, size):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for i in range(n):
        a = i * 2.399
        k = (i * 0.37) % 1
        p = cam.p((c[0] + math.cos(a) * r * (1 + 0.5 * k), c[1] + 0.4 + h * k * (1 - k) * 2, c[2] + math.sin(a) * r * (1 + 0.5 * k)))
        if p[2] < 0.1:
            continue
        pr = size * (0.8 + 0.6 * k) / p[2] * cam.scale
        d.ellipse([p[0] - pr, p[1] - pr, p[0] + pr, p[1] + pr], fill=(255, 255, 255, int(150 * (1 - k))))
    layer = layer.filter(ImageFilter.GaussianBlur(4))
    img.paste(layer, (0, 0), layer)


def wall():
    cam = fp.f5_cam(14.0)
    img = yy.scene_base(cam)
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, (1.5, 0.0, 6.0), 180))
    c = CASTER
    # far halves first, caster, near halves
    cylinder(img, cam, c, 2.6, -0.1, 4.5, 24, 0.55, alpha_top=0.25)
    cylinder(img, cam, c, 2.24, -0.1, 3.96, 20, 0.35, alpha_top=0.15)
    fp.caster(img, cam, anims.water_raise_pose)
    foam(img, cam, c, 2.1, 2.9, 4.5)
    foam(img, cam, c, 2.4, 4.2, 0.05, (230, 240, 255, 120))
    spray(img, cam, (c[0], c[1] + 4.0, c[2]), 2.8, 10, 1.0, 0.45)
    return fp.finish(img, "1  Water Wall: spinning water round you, pushes out, stops shots")


def waterfall(wave):
    cam = fp.f5_cam(16.0)
    img = yy.scene_base(cam)
    g = DUMMY
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, g, 180))
    if not wave:
        cylinder(img, cam, g, 4.0, 0.0, 16.0, 24, 0.7, alpha_top=0.5)
        cylinder(img, cam, g, 2.8, 0.0, 16.0, 18, 0.45, alpha_top=0.3)
        foam(img, cam, g, 0.0, 6.8, 0.06, (240, 248, 255, 150))
        spray(img, cam, g, 4.0, 16, 2.2, 0.9)
        label = "2  Great Waterfall: a torrent pours down onto them"
    else:
        cylinder(img, cam, g, 6.5, -0.1, 1.2, 32, 0.8, alpha_top=0.2)
        foam(img, cam, g, 6.0, 6.9, 1.2, (255, 255, 255, 190))
        label = "3  Great Waterfall: then a ring wave throws everyone back"
    fp.caster(img, cam, anims.water_raise_pose)
    return fp.finish(img, label)


def fangs():
    cam = fp.f5_cam(10.0)
    img = yy.scene_base(cam)
    g = DUMMY
    aim = (g[0], 1.0, g[2])
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, g, 180))
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for i in range(4):
        ang = i * 1.5708 + 0.4
        root = (g[0] + math.cos(ang) * 3, -0.3, g[2] + math.sin(ang) * 3)
        sw = ang + 0.8
        up = (g[0] + math.cos(sw) * 2.7, 3.2, g[2] + math.sin(sw) * 2.7)
        tip = tuple(up[j] + (aim[j] - up[j]) * 0.85 for j in range(3))
        ctrl = tuple(root[j] + (up[j] - root[j]) * 0.4 + (1.8 if j == 1 else 0) for j in range(3))
        pts = []
        for k in range(10):
            t = k / 9
            p1 = tuple(root[j] + (ctrl[j] - root[j]) * t for j in range(3))
            p2 = tuple(ctrl[j] + (tip[j] - ctrl[j]) * t for j in range(3))
            pts.append(tuple(p1[j] + (p2[j] - p1[j]) * t for j in range(3)))
        for k in range(9):
            a, b = cam.p(pts[k]), cam.p(pts[k + 1])
            r = 0.55 * (1 - k / 9) + 0.04
            w = max(2, int(r * 2 / a[2] * cam.scale))
            d.line([a[:2], b[:2]], fill=WATER_RGB + (225,), width=w)
            tw = k * 1.3
            fa = cam.p((pts[k][0] + math.cos(tw) * r, pts[k][1], pts[k][2] + math.sin(tw) * r))
            fb = cam.p((pts[k + 1][0] + math.cos(tw + 1.3) * r * 0.9, pts[k + 1][1], pts[k + 1][2] + math.sin(tw + 1.3) * r * 0.9))
            d.line([fa[:2], fb[:2]], fill=(255, 255, 255, 220), width=max(1, int(0.1 / fa[2] * cam.scale)))
    img.paste(layer, (0, 0), layer)
    fp.caster(img, cam, anims.seal_palm_pose)
    return fp.finish(img, "4  Water Fang Bullet: four water drills burst up and stab in")


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Pictures/ninjatools-previews/water_release.png")
    sheet = Image.new("RGB", (W * 2, H * 2))
    for n, fr in enumerate((wall(), waterfall(False), waterfall(True), fangs())):
        sheet.paste(fr, ((n % 2) * W, (n // 2) * H))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
