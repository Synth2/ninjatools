"""Unmaking preview (Unmaking.java): from the player's third-person camera (behind the caster, ~4 blocks, eye height).
1. the palm strike lands (palm_strike_right's palm_out pose), the target's sword starts to crumble;
2. ~10 ticks later: the sword is gone, black and white specks rising off the empty hand (YinYangClient.erase(-1) puff:
   40 specks, spread 0.6, burst 0.03, size 0.012-0.037, life 30-55, drifting up);
3. 10 s later: the puff again as the sword reforms in their hand.

Run: python3 -I tools/preview/unmaking_preview.py out.png
"""
import math
import os
import random
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import anims  # noqa: E402
import yinyang_preview as yy  # noqa: E402

TARGET = (0.0, 0.0, 2.6)
HOLD = anims.pose(right=(-35, 0, 0))


def hand_world(pose, feet, yaw_deg):
    """The right hand (bottom of the right arm) in world space, same mapping as yy.body_faces."""
    rot, pos = pose["bipedRightArm"]
    r = anims.rot(rot, (-1.0, 10.0, 0.0))
    x, y, z = r[0] - 5.0 + pos[0], r[1] + 2.0 - pos[1], r[2] + pos[2]
    bx, by, bz = -x / 16.0, (24.0 - y) / 16.0, -z / 16.0
    ya = math.radians(yaw_deg)
    return (feet[0] + bx * math.cos(ya) + bz * math.sin(ya), feet[1] + by, feet[2] - bx * math.sin(ya) + bz * math.cos(ya))


def sword(img, cam, hand, yaw_deg):
    """A plain blade held out and up from the hand toward the caster."""
    ya = math.radians(yaw_deg)
    fwd = (math.sin(ya), 0.0, math.cos(ya))
    tip = (hand[0] + fwd[0] * 0.7, hand[1] + 0.9, hand[2] + fwd[2] * 0.7)
    hilt = (hand[0] - fwd[0] * 0.12, hand[1] - 0.15, hand[2] - fwd[2] * 0.12)
    d = ImageDraw.Draw(img)
    for a, b, col, w in ((hilt, hand, (90, 60, 30), 0.06), (hand, tip, (200, 205, 215), 0.05)):
        pa, pb = cam.p(a), cam.p(b)
        d.line([pa[:2], pb[:2]], fill=col, width=max(2, int(w * 2 / pa[2] * cam.scale)))


def puff(img, cam, at, age, seed):
    d = ImageDraw.Draw(img, "RGBA")
    rnd = random.Random(seed)
    for i in range(110):
        ox, oy, oz = (rnd.random() - 0.5) * 0.5, (rnd.random() - 0.5) * 0.2, (rnd.random() - 0.5) * 0.5
        vx, vz = rnd.gauss(0, 0.032), rnd.gauss(0, 0.032)
        vy = 0.025 + rnd.random() * 0.035 + 0.01
        life = 30 + rnd.random() * 25
        size = (0.012 + rnd.random() * 0.025) * 1.8
        ph = rnd.random() * 6.283
        if age > life:
            continue
        k = age / life
        sw = 0.12 * math.sin(age * 0.18 + ph)
        w = (at[0] + ox + vx * age + sw * math.cos(ph), at[1] + oy + vy * age + 0.0005 * age * age, at[2] + oz + vz * age + sw * math.sin(ph))
        px, py, z = cam.p(w)
        ps = max(1.0, size * (1 - 0.6 * k) / z * cam.scale)
        a = 1.0 if k < 0.6 else (1 - k) / 0.4
        col = (245, 245, 245) if i % 2 == 0 else (8, 8, 8)
        d.rectangle([px - ps, py - ps, px + ps, py + ps], fill=col + (int(255 * a),))


def frame(caster_pose, target_has_sword, puff_age, label):
    cam = yy.Cam((1.5, 2.3, -3.2), (0.0, 1.4, 2.2), fov=70)
    img = yy.scene_base(cam)
    faces = yy.body_faces(caster_pose, (0.0, 0.0, 0.0), 0) + yy.body_faces(HOLD, TARGET, 180)
    yy.draw_faces(img, cam, faces)
    hand = hand_world(HOLD, TARGET, 180)
    if target_has_sword:
        sword(img, cam, hand, 180)
    if puff_age is not None:
        puff(img, cam, (hand[0], hand[1] + 0.3, hand[2]), puff_age, 3)
    return yy.finish(img, label)


def main():
    palm = anims.palm_strike_right[1][1]
    stand = anims.pose()
    frames = [frame(palm, True, 1, "1. Palm strike lands: their sword starts to crumble"),
              frame(stand, False, 12, "2. +12 ticks: sword gone, black+white specks rising off the empty hand"),
              frame(stand, False, None, "3. Disarmed for 10s (\"Your Iron Sword was unmade...\")"),
              frame(stand, True, 4, "4. After 10s: it reforms in their hand (same puff)")]
    W, H = yy.W, yy.H
    sheet = Image.new("RGB", (W * 2 + 6, H * 2 + 6), (20, 20, 20))
    for i, fr in enumerate(frames):
        sheet.paste(fr, ((i % 2) * (W + 6), (i // 2) * (H + 6)))
    sheet.save(sys.argv[1])
    print(sys.argv[1])


if __name__ == "__main__":
    main()
