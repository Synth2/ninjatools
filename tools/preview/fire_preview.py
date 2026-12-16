"""Five Elements update, Fire Release preview (FireJutsu / FireJutsuClient): 4 frames from the caster's F5 camera, a
training dummy 14 blocks ahead. Flames use ShinobiCraft's own fireball.png (read from the SC jar, never copied):
1 Phoenix Flower: six fireballs fanned out, curving in on the dummy,
2 Running Fire: the burning line on the ground and the pillar erupting under the dummy,
3 Fire Dragon Flame Bullet: the weaving dragon (flame body, horns, eyes) closing in,
4 Searing Migraine (ultimate): the firestorm on the dummy (dome, two rings of tall flames, glowing ground).
Same numbers as the Java (STORM_R 9, MIGRAINE_STORM 64, PILLAR_TICKS 22, TRAIL_BURN 70).

Run: python3 -I tools/preview/fire_preview.py out.png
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

W, H, SS = yy.W, yy.H, yy.SS
SC_JAR = os.path.expanduser("~/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/instances/e1/minecraft/mods-backup/"
                            "AHZNB_shinobicraft-1.20.1-0.3.2-wip261021.jar.orig")
with zipfile.ZipFile(SC_JAR) as z:
    FIREBALL = Image.open(io.BytesIO(z.read("assets/narutomod/textures/fireball.png"))).convert("RGBA")

CASTER = (0.0, 0.0, 0.0)
DUMMY = (0.0, 0.0, 14.0)


def f5_cam(pitch_up=8.0):
    eye = (CASTER[0], CASTER[1] + 1.62, CASTER[2])
    p = math.radians(pitch_up)
    look = (0.0, math.sin(p), math.cos(p))
    # F5, a little over the shoulder so the caster doesn't hide the target.
    cam_pos = tuple(eye[j] - look[j] * 4.0 + (1.6 if j == 0 else 0.6 if j == 1 else 0.0) for j in range(3))
    target = tuple(eye[j] + look[j] * 10 + (0.4 if j == 0 else 0.0) for j in range(3))
    return yy.Cam(cam_pos, target, fov=70)


def sprite(img, cam, c, size, alpha=1.0, rot=0.0, stretch=1.0):
    px, py, z = cam.p(c)
    if z <= 0.1:
        return
    pr = size / z * cam.scale
    w, h = max(2, int(pr * 2)), max(2, int(pr * 2 * stretch))
    s = FIREBALL.resize((w, h), Image.BILINEAR).rotate(math.degrees(rot), expand=False)
    if alpha < 1.0:
        a = s.split()[3].point(lambda v: int(v * alpha))
        s.putalpha(a)
    img.paste(s, (int(px - w / 2), int(py - h + pr) if stretch > 1 else int(py - h / 2)), s)


def tongue(img, cam, base, h, w, alpha=1.0):
    """Upright flame: the fireball stretched tall, its bottom at base."""
    px, py, z = cam.p(base)
    if z <= 0.1:
        return
    pw = max(2, int(w * 2 / z * cam.scale))
    ph = max(2, int(h / z * cam.scale))
    s = FIREBALL.resize((pw, ph), Image.BILINEAR)
    # taper: fade the top corners
    mask = Image.new("L", (pw, ph), 0)
    ImageDraw.Draw(mask).polygon([(0, ph), (pw, ph), (pw * 0.62, 0), (pw * 0.38, 0)], fill=int(255 * alpha))
    a = Image.composite(s.split()[3], Image.new("L", (pw, ph), 0), mask)
    s.putalpha(a)
    img.paste(s, (int(px - pw / 2), int(py - ph)), s)


def glow(img, cam, c, r, k, rgb=(255, 130, 30)):
    yy.glow(img, cam, c, r, k, rgb)


def ground_glow(img, cam, c, r, rgba):
    pts = [cam.p((c[0] + math.cos(a / 24 * 6.283) * r, c[1] + 0.05, c[2] + math.sin(a / 24 * 6.283) * r))[:2] for a in range(24)]
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).polygon(pts, fill=rgba)
    layer = layer.filter(ImageFilter.GaussianBlur(6))
    img.paste(layer, (0, 0), layer)


def dummy(img, cam, tint=None):
    yy.draw_faces(img, cam, yy.body_faces(anims.gut_punched_pose, DUMMY, 180), tint)


def caster(img, cam, pose):
    yy.draw_faces(img, cam, yy.body_faces(pose, CASTER, 180))


def finish(img, label):
    img = img.resize((W, H), Image.LANCZOS)
    ImageDraw.Draw(img).text((10, 8), label, fill=(255, 255, 255))
    return img


def phoenix():
    cam = f5_cam()
    img = yy.scene_base(cam)
    dummy(img, cam)
    mouth = (0.0, 1.42, 0.7)
    tgt = (DUMMY[0], 1.0, DUMMY[2])
    for i in range(6):
        spread = (i - 2.5) / 2.5
        k = 0.35 + 0.08 * (5 - i)       # earlier ones further along
        side = spread * 4.5 * math.sin(k * math.pi)
        p = (mouth[0] + (tgt[0] - mouth[0]) * k + side, mouth[1] + (tgt[1] - mouth[1]) * k + 1.4 * math.sin(k * math.pi),
             mouth[2] + (tgt[2] - mouth[2]) * k)
        prev = p
        for j in range(5, 0, -1):
            kk = max(0.0, k - j * 0.025)
            q = (mouth[0] + (tgt[0] - mouth[0]) * kk + spread * 4.5 * math.sin(kk * math.pi),
                 mouth[1] + (tgt[1] - mouth[1]) * kk + 1.4 * math.sin(kk * math.pi), mouth[2] + (tgt[2] - mouth[2]) * kk)
            sprite(img, cam, q, 0.42 * (1 - j / 6 * 0.75), 0.7 * (1 - j / 6))
        glow(img, cam, prev, 0.7, 0.6)
        sprite(img, cam, prev, 0.45, 1.0, i)
    caster(img, cam, anims.ball_overhead_pose if False else anims.sand_reach_pose)
    return finish(img, "1  Phoenix Flower: six fireballs fan out and curve onto them")


def running():
    cam = f5_cam(4.0)
    img = yy.scene_base(cam)
    pts = [(math.sin(i * 0.25) * 0.3, 0.0, 1.2 + i * 1.15) for i in range(11)]
    for i, p in enumerate(pts):
        life = 0.4 + 0.6 * i / len(pts)
        ground_glow(img, cam, p, 0.6, (255, 110, 20, int(120 * life)))
    for i, p in reversed(list(enumerate(pts))):
        life = 0.4 + 0.6 * i / len(pts)
        tongue(img, cam, p, 1.5 * life * (0.8 + 0.2 * math.sin(i * 1.7)), 0.45)
        tongue(img, cam, (p[0] + 0.35, 0, p[2] + 0.2), 1.0 * life, 0.32)
    dummy(img, cam)
    ground_glow(img, cam, DUMMY, 3.5, (255, 120, 20, 150))
    for i in range(12):
        a = i / 12 * 6.283
        tongue(img, cam, (DUMMY[0] + math.cos(a) * 1.1, 0, DUMMY[2] + math.sin(a) * 1.1), 7.0 * (0.8 + 0.2 * math.sin(i * 2.3)), 0.7)
    tongue(img, cam, DUMMY, 8.0, 1.2)
    glow(img, cam, (DUMMY[0], 3.0, DUMMY[2]), 3.0, 0.5)
    caster(img, cam, anims.ball_overhead_pose if False else anims.water_raise_pose)
    return finish(img, "2  Running Fire: a burning line runs to them, a pillar erupts")


def dragon():
    cam = f5_cam(6.0)
    img = yy.scene_base(cam)
    dummy(img, cam)
    head = (0.6, 1.6, 9.5)
    body = []
    for i in range(15):
        z = head[2] - i * 0.95
        if z < 0.8:
            break
        w = math.sin(i * 0.7) * 0.7 * min(1, i / 3)
        body.append((head[0] + w, head[1] + math.cos(i * 0.5) * 0.35 * min(1, i / 3) - i * 0.02, z))
    for i in range(len(body) - 1, 0, -1):
        k = i / len(body)
        glow(img, cam, body[i], 1.3 * (1 - k * 0.7), 0.25 * (1 - k))
        sprite(img, cam, body[i], 1.05 * (1 - k * 0.75), 0.95, i * 0.8)
    glow(img, cam, head, 2.6, 0.55)
    sprite(img, cam, head, 1.35, 1.0)
    sprite(img, cam, (head[0], head[1] + 0.35, head[2] + 1.1), 0.7, 0.95, 1)
    sprite(img, cam, (head[0], head[1] - 0.35, head[2] + 1.0), 0.6, 0.9, 2)
    d = ImageDraw.Draw(img, "RGBA")
    for lr in (-1, 1):
        root = cam.p((head[0] + 0.5 * lr, head[1] + 0.7, head[2]))
        tip = cam.p((head[0] + 1.1 * lr, head[1] + 1.6, head[2] - 1.8))
        d.line([root[:2], tip[:2]], fill=(255, 220, 90, 240), width=max(2, int(0.24 / root[2] * cam.scale)))
        e = cam.p((head[0] + 0.45 * lr, head[1] + 0.35, head[2] + 0.7))
        r = 0.2 / e[2] * cam.scale
        d.ellipse([e[0] - r, e[1] - r, e[0] + r, e[1] + r], fill=(255, 255, 200, 255))
    caster(img, cam, anims.seal_palm_pose)
    return finish(img, "3  Fire Dragon Flame Bullet: weaves in, bends toward them, explodes")


def migraine():
    cam = f5_cam(10.0)
    img = yy.scene_base(cam)
    R, t = 9.0, 20.0
    c = DUMMY
    ground_glow(img, cam, c, R * 1.1, (255, 110, 20, 150))
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    yy.disc(layer, cam, (c[0], c[1] - R * 0.25, c[2]), R, (255, 110, 20), 45)
    img.paste(layer, (0, 0), layer)
    flames = []
    for ring, n, rr, h, w in ((0, 18, R * 0.92, 7.0, 1.4), (1, 10, R * 0.5, 9.0, 1.1)):
        spin = (0.05 if ring == 0 else -0.08) * t
        for i in range(n):
            a = i / n * 6.283 + spin
            p = (c[0] + math.cos(a) * rr, 0.0, c[2] + math.sin(a) * rr)
            flames.append((cam.p(p)[2], p, h * (0.8 + 0.2 * math.sin(i * 2.1)), w))
    dummy(img, cam)
    for _, p, h, w in sorted(flames, key=lambda f: -f[0]):
        tongue(img, cam, p, h, w)
    for i in range(10):
        a = i * 2.399
        d = R * math.sqrt((i * 0.37) % 1) * 0.85
        sprite(img, cam, (c[0] + math.cos(a) * d, 0.6 + (i % 3), c[2] + math.sin(a) * d), 1.2, 0.8, a)
    glow(img, cam, (c[0], R * 0.4, c[2]), R * 1.2, 0.45)
    caster(img, cam, anims.seal_palm_pose)
    return finish(img, "4  Searing Migraine (ult): a firestorm dome, rings of flame turning")


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Pictures/ninjatools-previews/fire_release.png")
    sheet = Image.new("RGB", (W * 2, H * 2))
    for n, fr in enumerate((phoenix(), running(), dragon(), migraine())):
        sheet.paste(fr, ((n % 2) * W, (n // 2) * H))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
