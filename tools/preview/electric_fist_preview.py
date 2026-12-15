"""Offline VFX concept; existing uppercut poses, approximate effects, not game footage.
Run: python3 tools/preview/electric_fist_preview.py
"""
import math
import os
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]
import anims
import pose_preview as pp

W, H = 560, 380
FONT = ImageFont.truetype('/usr/share/fonts/TTF/DejaVuSans.ttf', 16) if os.path.exists('/usr/share/fonts/TTF/DejaVuSans.ttf') else ImageFont.load_default()


def norm(v):
    v = np.array(v, float)
    return v / max(np.linalg.norm(v), 1e-8)


def world(p, feet):
    return np.array([-p[0] / 16, (24 - p[1]) / 16, -p[2] / 16]) + feet


def hand(pose):
    pivot, mn, size, _ = pp.PARTS['bipedRightArm']
    rotation, offset = pose['bipedRightArm']
    tip = (mn[0] + size[0] / 2, mn[1] + size[1] - 1, mn[2] + size[2] / 2)
    point = np.array(anims.rot(rotation, tip)) + pivot + np.array([offset[0], -offset[1], offset[2]])
    return world(point, np.zeros(3))


def panel(stage, side=False):
    cam = np.array([4.6, 2.6, -2.8] if side else [0, 2.2, -4.0])
    look = np.array([0, 1.6, 1.2])
    forward = norm(look - cam)
    right = norm(np.cross(forward, [0, 1, 0]))
    up = np.cross(right, forward)

    def project(p):
        v = np.array(p) - cam
        z = v @ forward
        if z < .15:
            return None
        return (W / 2 + (v @ right) * 390 / z, H * .52 - (v @ up) * 390 / z)

    img = Image.new('RGB', (W, H), (32, 43, 59))
    draw = ImageDraw.Draw(img)
    for k in range(-8, 16):
        for a, b in [((k, 0, -1), (k, 0, 22)), ((-12, 0, k), (12, 0, k))]:
            pa, pb = project(a), project(b)
            if pa and pb:
                draw.line([pa, pb], fill=(47, 63, 72))
    pose = [anims.crouch, anims.rising, anims.apex][stage]
    lift = [0, .18, 2.1][stage]
    target_feet = np.array([0, lift, 1.15])
    faces = []
    for idx, (p, feet) in enumerate([(pose, np.zeros(3)), (anims.pose(), target_feet)]):
        for points, color in pp.world(p):
            points = [world(x, feet) for x in points]
            projected = [project(x) for x in points]
            if all(x is not None for x in projected):
                col = color if idx == 0 else (165, 136, 110)
                faces.append((sum((x - cam) @ forward for x in points), projected, col))
    for _, points, color in sorted(faces, key=lambda x: -x[0]):
        draw.polygon(points, fill=color, outline=(18, 24, 31))
    glow = Image.new('RGB', (W, H))
    core = Image.new('RGB', (W, H))
    gd, cd = ImageDraw.Draw(glow), ImageDraw.Draw(core)
    rng = random.Random(73 + stage)

    def stroke(points, strength=1, width=2):
        screen = [project(x) for x in points]
        if any(x is None for x in screen):
            return
        gd.line(screen, fill=(int(45 * strength), int(125 * strength), int(255 * strength)), width=width + 5)
        cd.line(screen, fill=(int(205 * strength), int(235 * strength), int(255 * strength)), width=width)

    def bolt(a, b, strength=1, width=2):
        a, b = np.array(a), np.array(b)
        points = [a]
        for k in range(1, 7):
            t = k / 7
            points.append(a * (1-t) + b*t + np.array([rng.uniform(-.12, .12) for _ in range(3)]))
        points.append(b)
        stroke(points, strength, width)

    fist = hand(pose)
    if stage < 2:
        for i in range(5):
            offset = np.array([rng.uniform(-.35, .35) for _ in range(3)])
            bolt(fist + offset, fist - offset, .85, 1)
    if stage == 1:
        hit = np.array([0, 1.3, .9])
        # A rising curve describes the punch rather than a vertical ground column.
        for j in range(3):
            path = []
            for k in range(13):
                t = k / 12
                path.append([.35 + j*.065, .6 + 1.85*t, -.2 + .9*math.sin(math.pi*t*.8)])
            stroke(path, 1-j*.22, 2 if j == 0 else 1)
        bolt(fist, hit)
        for i in range(8):
            theta = i * math.tau/8
            end = hit + np.array([math.cos(theta)*(.6+rng.random()*.4), .4+rng.random()*.9, math.sin(theta)*.55])
            bolt(hit, end, .9, 1)
    if stage == 2:
        body = target_feet + [0, .9, 0]
        for i in range(4):
            a = body + [rng.uniform(-.35,.35), rng.uniform(-.6,.6), rng.uniform(-.3,.3)]
            bolt(a, a + [rng.uniform(-.4,.4), -.5, rng.uniform(-.3,.3)], .7, 1)
        for i in range(3):
            a = body + [(i-1)*.28, -.3, 0]
            bolt(a, a + [0, -.9, -.15], .45, 1)
    img = ImageChops.add(img, glow.filter(ImageFilter.GaussianBlur(4)))
    img = ImageChops.add(img, core)
    d = ImageDraw.Draw(img)
    d.rectangle((0, 0, W, 31), fill=(17, 23, 32))
    label = ['01  Fist crackle', '02  Upward sweep + contact burst', '03  Brief airborne crackle'][stage]
    d.text((12, 7), label, font=FONT, fill=(224, 235, 247))
    d.text((12, H-24), 'Side view' if side else 'Behind player / camera approximation', font=FONT, fill=(181, 196, 209))
    return img


if __name__ == '__main__':
    sheet = Image.new('RGB', (W*3, H*2+56), (17, 23, 32))
    d = ImageDraw.Draw(sheet)
    d.text((16, 10), 'ELECTRIC RISING FIST — VFX concept / existing poses / not in-game footage', font=FONT, fill=(225, 239, 255))
    for row in range(2):
        for stage in range(3):
            sheet.paste(panel(stage, bool(row)), (W*stage, 48+H*row))
    out = HERE / 'output' / 'electric_fist_concept.png'
    out.parent.mkdir(exist_ok=True)
    sheet.save(out)
    print(out)
