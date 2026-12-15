"""Neck grab barrage storyboard (new Grab alternative, not built yet): left hand on their throat, right fist hammering
their gut at high speed, last punch sends them flying (no pursuit). Third-person camera behind you + one side view.

Run: python3 -I tools/preview/neck_grab_preview.py out.png
"""
import math
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import anims  # noqa: E402
import yinyang_preview as yy  # noqa: E402

GAP = 0.9  # blocks between your feet and theirs while held
R_ARM = slice(12, 18)  # the right arm's faces in pose_preview.world order

# You: the real poses from tools/anims.py (Leaf Iron Grip).
choke = anims.grip_cock
jab_low = anims.grip_jab_low
jab_mid = anims.grip_jab_mid
finish = anims.grip_finish_pose

# Them: held up by the throat, both hands clawing at your arm, doubled over the gut, legs buckling.
held = anims.pose(body=(-8, 0, 0), right=(-115, -20, 0), left=(-115, 20, 0), right_leg=(-12, 0, 3), left_leg=(10, 0, -3))
hit = anims.pose(body=(18, 0, 0), body_pos=(0, -0.5, 0), right=(-95, -25, 0), left=(-95, 25, 0),
                 right_leg=(-22, 0, 4), left_leg=(20, 0, -3))
flying = anims.pose(body=(-35, 0, 0), body_pos=(0, 0, 1.5), right=(40, 0, 50), left=(40, 0, -50),
                    right_leg=(-40, 0, 8), left_leg=(-25, 0, -8))

BACK_CAM = ((1.4, 2.2, -2.9), (0.0, 1.3, 1.6))
SIDE_CAM = ((3.4, 1.7, 0.3), (0.0, 1.15, 0.45))


def tint(faces, k, rgb=(255, 255, 255)):
    return [(p, tuple(int(c * (1 - k) + t * k) for c, t in zip(col, rgb))) for p, col in faces]


def spark(img, cam, at, r, n=10, col=(255, 240, 200)):
    d = ImageDraw.Draw(img, "RGBA")
    px, py, z = cam.p(at)
    rr = r / z * cam.scale
    for i in range(n):
        a = i * 2 * math.pi / n + 0.3
        d.line([(px + math.cos(a) * rr * 0.35, py + math.sin(a) * rr * 0.35), (px + math.cos(a) * rr, py + math.sin(a) * rr)],
               fill=col + (230,), width=max(2, int(rr * 0.08)))


def gut_point(feet, lift=0.0):
    return (feet[0], feet[1] + 0.95 + lift, feet[2] - 0.15)


def frame(cam_pose, you, them, them_feet, label, afterimages=(), sparks=(), them_yaw=180, ring=None):
    cam = yy.Cam(cam_pose[0], cam_pose[1], fov=70)
    img = yy.scene_base(cam)
    faces = yy.body_faces(you, (0.0, 0.0, 0.0), 0) + tint(yy.body_faces(them, them_feet, them_yaw), 0.55, (120, 60, 150))
    for k, ghost in enumerate(afterimages):
        faces += tint(yy.body_faces(ghost, (0.0, 0.0, 0.0), 0)[R_ARM], 0.45 + 0.15 * k)
    yy.draw_faces(img, cam, faces)
    for at, r in sparks:
        spark(img, cam, at, r)
    if ring:
        at, r = ring
        d = ImageDraw.Draw(img, "RGBA")
        px, py, z = cam.p(at)
        rr = r / z * cam.scale
        d.ellipse([px - rr, py - rr * 0.6, px + rr, py + rr * 0.6], outline=(255, 255, 255, 200), width=3)
    # yy.body_faces puts the model's left on world -x (mirrored): flip so your left arm shows on your left.
    img = img.transpose(Image.FLIP_LEFT_RIGHT)
    return yy.finish(img, label)


def main():
    held_feet = (0.0, 0.06, GAP)  # lifted a little off the ground by the throat
    gut = gut_point(held_feet)
    frames = [
        frame(BACK_CAM, choke, held, held_feet, "1. Grab key: your LEFT hand on their throat (them = purple)"),
        frame(BACK_CAM, jab_low, hit, held_feet, "2. Straight piston punches into the stomach (pale = fist pulled back)",
              afterimages=(choke,), sparks=((gut, 0.35),)),
        frame(SIDE_CAM, jab_low, hit, held_feet, "3. Right side: arm level, fist pulls back (pale) and drives straight in",
              afterimages=(choke,), sparks=((gut, 0.3),)),
        frame(BACK_CAM, finish, flying, (0.0, 1.6, GAP + 3.2),
              "4. Last punch: you let go, they fly far away. No pursuit after it",
              ring=((0.0, 1.0, GAP + 0.3), 0.6)),
    ]
    W, H = yy.W, yy.H
    sheet = Image.new("RGB", (W * 2 + 6, H * 2 + 6), (20, 20, 20))
    for i, fr in enumerate(frames):
        sheet.paste(fr, ((i % 2) * (W + 6), (i // 2) * (H + 6)))
    sheet.save(sys.argv[1])
    print(sys.argv[1])


if __name__ == "__main__":
    main()
