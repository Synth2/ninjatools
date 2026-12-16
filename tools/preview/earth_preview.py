"""Five Elements update, Earth Release preview (EarthJutsu / EarthJutsuClient): 4 frames from the caster's F5 camera:
1 Headhunter: the dummy buried to the neck in a dirt mound, stone hands round it, you bursting out beside it,
2 Earth Flow River: the mud river ahead carrying the dummy off,
3 Added Weight Rock: the rock seal stuck, amber rings pressing down, stones circling, dust where they crashed,
4 Mountain Crusher (ult): spikes erupted, cracks, the boulder high above coming down, its shadow.
Colours from SC's own dirt.png and the stone tile of spike_stone.png (read from the SC jar, never copied).
Same numbers as the Java (RIVER_LEN 18, RIVER_HALF 2.6, MC_R 8, MC_BOULDER 5.5).

Run: python3 -I tools/preview/earth_preview.py out.png
"""
import io
import math
import os
import random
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
    DIRT = Image.open(io.BytesIO(z.read("assets/narutomod/textures/dirt.png"))).convert("RGB")
    STONE = Image.open(io.BytesIO(z.read("assets/narutomod/textures/spike_stone.png"))).convert("RGB").crop((96, 96, 128, 128))
DIRT_RGB = DIRT.resize((1, 1), Image.BOX).getpixel((0, 0))
STONE_RGB = STONE.resize((1, 1), Image.BOX).getpixel((0, 0))


def sh(rgb, k):
    return tuple(max(0, min(255, int(c * k))) for c in rgb)


def mound_faces(c, r0, r1, h, n, rgb):
    faces = []
    for i in range(n):
        a0, a1 = 6.2832 * i / n, 6.2832 * (i + 1) / n
        p = [(c[0] + math.cos(a0) * r0, c[1], c[2] + math.sin(a0) * r0), (c[0] + math.cos(a1) * r0, c[1], c[2] + math.sin(a1) * r0),
             (c[0] + math.cos(a1) * r1, c[1] + h, c[2] + math.sin(a1) * r1), (c[0] + math.cos(a0) * r1, c[1] + h, c[2] + math.sin(a0) * r1)]
        faces.append((p, sh(rgb, 0.8 + 0.2 * math.cos(a0))))
    top = [(c[0] + math.cos(6.2832 * i / n) * r1, c[1] + h, c[2] + math.sin(6.2832 * i / n) * r1) for i in range(n)]
    faces.append((top, sh(rgb, 0.9)))
    return faces


def spike_faces(base, w, tip, turn, rgb=STONE_RGB):
    apex = tuple(base[j] + tip[j] for j in range(3))
    pts = [(base[0] + math.cos(turn + k * 1.5708) * w, base[1], base[2] + math.sin(turn + k * 1.5708) * w) for k in range(4)]
    return [([pts[k], pts[(k + 1) % 4], apex], sh(rgb, 0.92 if k % 2 == 0 else 0.7)) for k in range(4)]


def cube_faces(c, h, yaw, rgb=STONE_RGB):
    def rot(p):
        x, y, z = p
        return (c[0] + x * math.cos(yaw) - z * math.sin(yaw), c[1] + y, c[2] + x * math.sin(yaw) + z * math.cos(yaw))
    v = [rot(((-h if i & 1 == 0 else h), (-h if i & 2 == 0 else h), (-h if i & 4 == 0 else h))) for i in range(8)]
    faces = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
    shade = [0.75, 0.75, 0.6, 1.0, 0.85, 0.85]
    return [([v[i] for i in f], sh(rgb, shade[n])) for n, f in enumerate(faces)]


def boulder_faces(c, r, seed):
    rnd = random.Random(seed)
    lat, lon = 7, 12
    bump = {(i, j): 1.0 + 0.16 * (rnd.random() - 0.5) * 2 for i in range(lat + 1) for j in range(lon)}

    def pt(i, j):
        th, ph = math.pi * i / lat, 6.2832 * (j % lon) / lon
        rr = r * (1.0 if i in (0, lat) else bump[(i, j % lon)])
        return (c[0] + math.sin(th) * math.cos(ph) * rr, c[1] + math.cos(th) * rr, c[2] + math.sin(th) * math.sin(ph) * rr)
    faces = []
    for i in range(lat):
        for j in range(lon):
            up = math.cos(math.pi * (i + 0.5) / lat)
            k = min(1.0, 0.62 + 0.3 * (up * 0.5 + 0.5) + 0.06 * math.cos(6.2832 * (j + 0.5) / lon))
            faces.append(([pt(i, j), pt(i, j + 1), pt(i + 1, j + 1), pt(i + 1, j)], sh(STONE_RGB, k)))
    return faces


def blur_disc(img, cam, c, r, rgb, alpha, blur=6):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    yy.disc(layer, cam, c, r, rgb, alpha)
    layer = layer.filter(ImageFilter.GaussianBlur(blur))
    img.paste(layer, (0, 0), layer)


def above_ground(faces):
    out = []
    for pts, rgb in faces:
        c = yy.clip_below(list(pts), lambda p: p[1] - 0.02)
        if len(c) >= 3:
            out.append((c, rgb))
    return out


def headhunter():
    g = (0.0, 0.0, 5.0)
    cam = yy.Cam((5.8, 2.4, 2.8), (0.0, 1.0, g[2] - 0.6), fov=62)
    img = yy.scene_base(cam)
    # buried: only the head and shoulders above the mound
    # standing where they were, the mound up to the neck
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, g, 180))
    faces = mound_faces(g, 1.05, 0.5, 1.4, 14, DIRT_RGB)
    for i in range(4):
        ang = 0.4 + i * 1.5708
        faces += spike_faces((g[0] + math.cos(ang) * 1.1, -0.1, g[2] + math.sin(ang) * 1.1), 0.22, (-math.cos(ang) * 0.6, 1.0, -math.sin(ang) * 0.6), ang)
    yy.draw_faces(img, cam, faces)
    out = (g[0], 0.0, g[2] - 1.5)
    blur_disc(img, cam, (out[0], 0.6, out[2]), 1.4, (150, 125, 100), 120)
    rnd = random.Random(3)
    for i in range(8):
        ang = rnd.random() * 6.28
        d = 0.6 + rnd.random() * 1.0
        yy.draw_faces(img, cam, cube_faces((out[0] + math.cos(ang) * d, 0.4 + rnd.random() * 1.6, out[2] + math.sin(ang) * d), 0.12, ang))
    yy.draw_faces(img, cam, above_ground(yy.body_faces(anims.push_pose, (out[0], -0.3, out[2]), 0)))
    return fp.finish(img, "1  Headhunter: buried to the neck, then you burst out and uppercut")


def river():
    cam = fp.f5_cam(-4.0)
    img = yy.scene_base(cam)
    start, ln, hw = (0.0, 0.0, 1.5), 18.0, 2.6
    faces = []
    for i in range(18):
        for j in range(4):
            a0, a1 = start[2] + ln * i / 18, start[2] + ln * (i + 1) / 18
            x0, x1 = -hw + 2 * hw * j / 4, -hw + 2 * hw * (j + 1) / 4
            k = 0.62 + 0.08 * math.sin(i * 0.9 + j)
            y = 0.15 if 0 < j < 3 else 0.25
            faces.append(([(x0, y, a0), (x1, y, a0), (x1, y, a1), (x0, y, a1)], sh(DIRT_RGB, k * 1.1)))
    yy.draw_faces(img, cam, faces)
    d = ImageDraw.Draw(img, "RGBA")
    for i in range(30):
        z0 = start[2] + (i * 0.61) % 1 * ln
        x = (i * 0.37 % 1 - 0.5) * 2 * hw * 0.8
        pa, pb = cam.p((x, 0.17, z0)), cam.p((x, 0.17, z0 + 1.2))
        d.line([pa[:2], pb[:2]], fill=(70, 50, 35, 150), width=2)
    for i in range(14):
        z0 = start[2] + (i * 0.43) % 1 * ln
        x = (i * 0.71 % 1 - 0.5) * 2 * hw * 0.8
        blur_disc(img, cam, (x, 0.5 + (i % 3) * 0.2, z0), 0.4, (100, 76, 50), 110, 3)
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, (0.6, 0.15, 11.0), 180))
    fp.caster(img, cam, anims.stomp_pose if hasattr(anims, "stomp_pose") else anims.seal_palm_pose)
    return fp.finish(img, "2  Earth Flow River: an 18-block mud river carries them off")


def weight():
    cam = fp.f5_cam(4.0)
    img = yy.scene_base(cam)
    feet = (0.5, 0.0, 6.0)
    blur_disc(img, cam, (feet[0], 0.5, feet[2]), 2.6, (150, 125, 100), 120, 8)
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, feet, 180))
    d = ImageDraw.Draw(img, "RGBA")
    for i, k in enumerate((0.25, 0.6, 0.92)):
        y = 0.05 + 2.4 * (1 - k)
        pts = [cam.p((feet[0] + math.cos(a / 24 * 6.283) * 0.7, y, feet[2] + math.sin(a / 24 * 6.283) * 0.7))[:2] for a in range(25)]
        d.line(pts, fill=(255, 160, 60, int(220 * k)), width=3)
    pts = [cam.p((feet[0] + math.cos(a / 24 * 6.283) * 1.0, 0.05, feet[2] + math.sin(a / 24 * 6.283) * 1.0))[:2] for a in range(25)]
    d.line(pts, fill=(255, 150, 50, 200), width=4)
    for i in range(4):
        ang = 0.5 + i * 1.5708
        yy.draw_faces(img, cam, cube_faces((feet[0] + math.cos(ang) * 0.85, 0.7, feet[2] + math.sin(ang) * 0.85), 0.14, ang * 2))
    fp.caster(img, cam, anims.push_pose)
    return fp.finish(img, "3  Added Weight Rock: 6s of triple gravity, slammed down")


def crusher():
    cam = fp.f5_cam(24.0)
    img = yy.scene_base(cam)
    g = (0.0, 0.0, 16.0)
    d = ImageDraw.Draw(img, "RGBA")
    rnd = random.Random(5)
    for i in range(9):
        ang = i * 0.698 + rnd.random() * 0.4
        prev = cam.p((g[0], 0.06, g[2]))
        for k in range(1, 7):
            r = 9.6 * k / 6
            w = (rnd.random() - 0.5) * 0.5
            p = cam.p((g[0] + math.cos(ang + w) * r, 0.06, g[2] + math.sin(ang + w) * r))
            d.line([prev[:2], p[:2]], fill=(30, 20, 12, 220), width=max(1, int(4 - k * 0.5)))
            prev = p
    blur_disc(img, cam, (g[0], 0.3, g[2]), 5.5 * 1.0, (15, 12, 10), 110, 10)
    faces = spike_faces((g[0], -0.3, g[2]), 1.1, (0, 7.5, 0), 0.3)
    for i in range(16):
        ang = rnd.random() * 0.3 + i * 0.3927
        r = 2.2 + 6 * rnd.random()
        h = 2.5 + 4 * rnd.random()
        faces += spike_faces((g[0] + math.cos(ang) * r, -0.3, g[2] + math.sin(ang) * r), 0.45 + 0.35 * rnd.random(), (math.cos(ang) * h * 0.25, h, math.sin(ang) * h * 0.25), ang)
    yy.draw_faces(img, cam, faces)
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, (g[0] + 1.0, 6.0, g[2] - 1.0), 160))
    yy.draw_faces(img, cam, boulder_faces((g[0], 17.0, g[2]), 5.5, 9))
    fp.caster(img, cam, anims.seal_palm_pose)
    return fp.finish(img, "4  Mountain Crusher (ult): spikes launch them, the boulder falls")


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Pictures/ninjatools-previews/earth_release.png")
    sheet = Image.new("RGB", (W * 2, H * 2))
    for n, fr in enumerate((headhunter(), river(), weight(), crusher())):
        sheet.paste(fr, ((n % 2) * W, (n // 2) * H))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
