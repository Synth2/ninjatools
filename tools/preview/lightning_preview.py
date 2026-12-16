"""Five Elements update, Lightning Release preview (LightningJutsu / LightningJutsuClient): 3 frames from the caster's F5
camera (over the shoulder) + a close look at the bind:
1 Chidori Senbon: eight lightning needles fanned out toward the dummy,
2 Chidori Sharp Spear: the jagged blade from the hand through the dummy (13 blocks),
3 Four Pillar Bind: four stone pillars (the stone tile of SC's spike_stone.png) round the dummy, lightning arcing between them and onto it,
4 the same bind, closer.
Same numbers as the Java (NEEDLES 8, SPEAR_REACH 13, PILLAR_R 2.2, PILLAR_H 3.4).

Run: python3 -I tools/preview/lightning_preview.py out.png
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

W, H, SS = yy.W, yy.H, yy.SS
with zipfile.ZipFile(fp.SC_JAR) as z:
    ROCK = Image.open(io.BytesIO(z.read("assets/narutomod/textures/spike_stone.png"))).convert("RGBA")
ROCK_RGB = tuple(int(c) for c in ROCK.crop((96, 96, 128, 128)).convert("RGB").resize((1, 1), Image.BOX).getpixel((0, 0)))
DUMMY = (0.0, 0.0, 10.0)


def jagged(a, b, rnd, out, branch=False):
    d = [b[i] - a[i] for i in range(3)]
    ln = math.sqrt(sum(v * v for v in d))
    prev = a
    for s in range(1, 8):
        p = [a[i] + d[i] * s / 7 for i in range(3)]
        if s < 7:
            p = [p[i] + rnd.gauss(0, 1) * ln * 0.09 for i in range(3)]
        out.append((prev, p))
        if branch and 2 <= s <= 4 and rnd.random() < 0.35:
            bd = [d[i] / ln + rnd.gauss(0, 0.8) for i in range(3)]
            n = math.sqrt(sum(v * v for v in bd))
            jagged(p, [p[i] + bd[i] / n * ln * 0.35 for i in range(3)], rnd, out)
        prev = p


def bolts(img, cam, lines, w, alpha=1.0):
    glow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    for a, b in lines:
        pa, pb = cam.p(a), cam.p(b)
        if pa[2] > 0.1 and pb[2] > 0.1:
            gd.line([pa[:2], pb[:2]], fill=(90, 150, 255, int(200 * alpha)), width=max(2, int(w * 2 / pa[2] * cam.scale)))
    glow = glow.filter(ImageFilter.GaussianBlur(4))
    img.paste(glow, (0, 0), glow)
    d = ImageDraw.Draw(img, "RGBA")
    for a, b in lines:
        pa, pb = cam.p(a), cam.p(b)
        if pa[2] > 0.1 and pb[2] > 0.1:
            d.line([pa[:2], pb[:2]], fill=(235, 245, 255, int(255 * alpha)), width=max(1, int(w * 0.6 / pa[2] * cam.scale)))


def dummy(img, cam, feet=DUMMY):
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, feet, 180))


def senbon():
    cam = fp.f5_cam(4.0)
    img = yy.scene_base(cam)
    dummy(img, cam)
    hand = (0.35, 1.17, 0.6)
    rnd = random.Random(3)
    lines = []
    for i in range(8):
        k = (i - 3.5) / 3.5
        dist = 5.5 + (i % 3) * 0.6
        dx, dz = k * 0.22, 1.0
        n = math.sqrt(dx * dx + dz * dz)
        tip = (hand[0] + dx / n * dist, hand[1] + (0.15 if i % 2 == 0 else -0.15), hand[2] + dz / n * dist)
        tail = (tip[0] - dx / n * 1.4, tip[1], tip[2] - dz / n * 1.4)
        lines.append((tail, tip))
        jagged(tail, (tail[0] - dx / n * 0.9 + rnd.gauss(0, 0.2), tail[1] + rnd.gauss(0, 0.2), tail[2] - dz / n * 0.9), rnd, lines)
    bolts(img, cam, lines, 0.06)
    fp.caster(img, cam, anims.push_pose)
    return fp.finish(img, "1  Chidori Senbon: eight lightning needles fanned out, numbing")


def spear():
    cam = fp.f5_cam(4.0)
    img = yy.scene_base(cam)
    dummy(img, cam)
    hand = (0.35, 1.17, 0.6)
    tip = (hand[0] - 0.4, hand[1] - 0.2, hand[2] + 13)
    rnd = random.Random(7)
    lines = []
    for strand in range(2):
        prev = hand
        segs = 19
        for k in range(1, segs + 1):
            p = [hand[i] + (tip[i] - hand[i]) * k / segs for i in range(3)]
            if k < segs:
                p = [p[i] + rnd.gauss(0, 0.12) for i in range(3)]
            lines.append((prev, p))
            if rnd.random() < 0.12:
                dd = [rnd.gauss(0, 1) for _ in range(3)]
                n = math.sqrt(sum(v * v for v in dd))
                jagged(p, [p[i] + dd[i] / n * 0.9 for i in range(3)], rnd, lines)
            prev = p
    bolts(img, cam, lines, 0.16)
    yy.glow(img, cam, tip, 0.9, 0.7, (130, 170, 255))
    fp.caster(img, cam, anims.impale_pose)
    return fp.finish(img, "2  Chidori Sharp Spear: a 13-block lightning blade, pierces all in line")


def pillar(img, cam, base, h):
    faces = []
    for k in range(4):
        a0, a1 = k * 1.5708, (k + 1) * 1.5708
        p = [(base[0] + math.cos(a0) * 0.5, base[1], base[2] + math.sin(a0) * 0.5), (base[0] + math.cos(a1) * 0.5, base[1], base[2] + math.sin(a1) * 0.5),
             (base[0] + math.cos(a1) * 0.5, base[1] + h, base[2] + math.sin(a1) * 0.5), (base[0] + math.cos(a0) * 0.5, base[1] + h, base[2] + math.sin(a0) * 0.5)]
        shade = 0.7 + 0.3 * math.cos(a0 + 0.785)
        faces.append((p, tuple(int(c * shade) for c in ROCK_RGB)))
    top = [(base[0] + math.cos(k * 1.5708) * 0.5, base[1] + h, base[2] + math.sin(k * 1.5708) * 0.5) for k in range(4)]
    faces.append((top, tuple(min(255, int(c * 1.1)) for c in ROCK_RGB)))
    yy.draw_faces(img, cam, faces)


def bind(close):
    cam = fp.f5_cam(8.0) if not close else yy.Cam((4.5, 3.2, DUMMY[2] - 5.0), (DUMMY[0], 1.4, DUMMY[2]), fov=70)
    img = yy.scene_base(cam)
    g = DUMMY
    bases = [(g[0] + math.cos(0.785 + i * 1.5708) * 2.2, -0.4, g[2] + math.sin(0.785 + i * 1.5708) * 2.2) for i in range(4)]
    order = sorted(range(4), key=lambda i: -cam.p(bases[i])[2])
    target = (g[0], 1.0, g[2])
    for i in order[:2]:
        pillar(img, cam, bases[i], 3.8)
    dummy(img, cam)
    for i in order[2:]:
        pillar(img, cam, bases[i], 3.8)
    rnd = random.Random(11)
    lines = []
    tops = [(b[0], b[1] + 3.6, b[2]) for b in bases]
    for i in range(4):
        jagged(tops[i], tops[(i + 1) % 4], rnd, lines)
        jagged(tops[i], target, rnd, lines, True)
        lo = (bases[i][0], bases[i][1] + 1.7, bases[i][2])
        lo2 = (bases[(i + 1) % 4][0], bases[(i + 1) % 4][1] + 1.7, bases[(i + 1) % 4][2])
        jagged(lo, lo2, rnd, lines)
    bolts(img, cam, lines, 0.11)
    yy.glow(img, cam, target, 1.8, 0.45, (110, 160, 255))
    if not close:
        fp.caster(img, cam, anims.seal_palm_pose)
    return fp.finish(img, "4  Four Pillar Bind, closer" if close else "3  Four Pillar Bind: pillars + a lightning cage, held 3s")


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Pictures/ninjatools-previews/lightning_release.png")
    sheet = Image.new("RGB", (W * 2, H * 2))
    for n, fr in enumerate((senbon(), spear(), bind(False), bind(True))):
        sheet.paste(fr, ((n % 2) * W, (n // 2) * H))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
