"""Draws Madara's Eternal Mangekyo Sharingan for Ninjatools' Madara EMS item, the same way as tools/itachi_eyes.py:
ShinobiCraft's Eternal Mangekyo helmet texture with its two eye circles redrawn from tools/ref/madara_ems_ref.png
(the user's reference, a circle filling a white square), plus the 64x64 item icon.

Run: python3 -I tools/madara_eyes.py <ShinobiCraft jar>
"""
import os
import sys
import zipfile
from io import BytesIO

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import itachi_eyes as eyes  # noqa: E402

eyes.REF = Image.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "ref", "madara_ems_ref.png")).convert("RGB")
eyes.REF_SCALE = 0.975
eyes.HELMET = "assets/narutomod/textures/mangekyosharinganhelmet_eternal.png"


def main():
    here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(here, "res", "assets", "ninjatools", "textures")
    with zipfile.ZipFile(sys.argv[1]) as jar:
        helmet = Image.open(BytesIO(jar.read(eyes.HELMET))).convert("RGBA")
    for cx, cy in eyes.EYES:
        helmet = eyes.disk(helmet.size, cx, cy, eyes.EYE_RADIUS, helmet)
    helmet.save(os.path.join(out, "madara_ems_helmet.png"))
    eyes.disk((64, 64), 32.0, 32.0, 31.5).save(os.path.join(out, "item", "madara_ems.png"))
    print(out)


if __name__ == "__main__":
    main()
