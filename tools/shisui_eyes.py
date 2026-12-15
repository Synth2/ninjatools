"""Draws Shisui's Mangekyo Sharingan for Ninjatools' Shisui Mangekyo item, the same way as tools/itachi_eyes.py:
ShinobiCraft's Mangekyo helmet texture with its two eye circles redrawn from tools/ref/shisui_mangekyo_ref.png (the
user's reference, cropped to the circle), plus the 64x64 item icon.

Run: python3 -I tools/shisui_eyes.py <ShinobiCraft jar>
"""
import os
import sys
import zipfile
from io import BytesIO

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import itachi_eyes as eyes  # noqa: E402

eyes.REF = Image.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "ref", "shisui_mangekyo_ref.png")).convert("RGB")
eyes.REF_SCALE = 0.99


def main():
    here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(here, "res", "assets", "ninjatools", "textures")
    with zipfile.ZipFile(sys.argv[1]) as jar:
        helmet = Image.open(BytesIO(jar.read(eyes.HELMET))).convert("RGBA")
    for cx, cy in eyes.EYES:
        helmet = eyes.disk(helmet.size, cx, cy, eyes.EYE_RADIUS, helmet)
    helmet.save(os.path.join(out, "shisui_mangekyo_helmet.png"))
    eyes.disk((64, 64), 32.0, 32.0, 31.5).save(os.path.join(out, "item", "shisui_mangekyo.png"))
    print(out)


if __name__ == "__main__":
    main()
