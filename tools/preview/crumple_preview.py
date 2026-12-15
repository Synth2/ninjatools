"""Crumple Blow (4.306.0) storyboard from the real poses in tools/anims.py: third-person camera behind you + a side view.

Run: python3 -I tools/preview/crumple_preview.py out.png
"""
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import anims  # noqa: E402
import neck_grab_preview as ng  # noqa: E402

GAP = 1.1
stand = anims.pose(right=(-55, -10, 10), left=(-55, 10, -10))
# Minecraft F5: 4 blocks behind, above your head, looking down a little at them.
F5 = ((0.0, 3.1, -3.4), (0.0, 0.7, 1.9))
SIDE = ((3.6, 1.4, 1.1), (0.0, 0.7, 1.1))
OVER = ((2.6, 2.2, -1.0), (0.0, 0.7, 1.3))  # F5 lines your head up with the target: 3/4 shoulder view for the hits
SLID = 2.0  # the hit slides them back to about 2 blocks before they drop


def main():
    feet = (0.0, 0.0, GAP)
    gut = ng.gut_point(feet)
    slid = (0.0, 0.0, SLID)
    low = (0.0, 0.62, SLID - 0.15)
    frames = [
        ng.frame(F5, anims.crumple_cock, stand, feet,
                 "1. Charged punch on the ground (Crumple Blow on in the tree)"),
        ng.frame(OVER, anims.crumple_hit, anims.crumple_fold, feet,
                 "2. Low hook to the stomach: they fold over (no launch)", sparks=((gut, 0.25),)),
        ng.frame(SIDE, anims.crumple_recover, anims.crumple_down, slid,
                 "3. Slid back ~2 blocks, they sink to one knee: stunned 1-1.8 s (side)"),
        ng.frame(OVER, anims.crumple_hit, anims.crumple_down, slid,
                 "4. Your next hit on them: CRUMPLE HIT! +25%, then they're free", sparks=((low, 0.3),)),
    ]
    W, H = ng.yy.W, ng.yy.H
    sheet = Image.new("RGB", (W * 2 + 6, H * 2 + 6), (20, 20, 20))
    for i, fr in enumerate(frames):
        sheet.paste(fr, ((i % 2) * (W + 6), (i // 2) * (H + 6)))
    sheet.save(sys.argv[1])
    print(sys.argv[1])


if __name__ == "__main__":
    main()
