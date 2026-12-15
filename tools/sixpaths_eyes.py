"""Draws the Six Paths Sage Mode eyes (ninjatools:textures/entity/sixpaths_sage.png): ShinobiCraft's own Toad Sage
eyes, tweaked: the bar pupils turned into crosses (each bar copied, turned upright and laid over itself) and the
orange pigment taken off (Six Paths Sage Mode has none). Same layout as ShinobiCraft's sage textures, for its own eye
model (ModelDojutsu), which NinjaToolsClient draws with it.

Run: python3 -I tools/sixpaths_eyes.py <ShinobiCraft jar>
"""
import os
import sys
import zipfile
from io import BytesIO

from PIL import Image

TOAD = "assets/narutomod/textures/sagetoadhelmet.png"
# The pupils' bars (measured, texture pixels: centres), how far out from the centre the bar reaches (inside the iris
# ring), and how dark a pixel has to be to be part of it.
PUPILS = [(321, 424), (444, 424)]
BAR = 12
DARK = 260


def orange(c):
    r, g, b, a = c
    return a > 0 and r > 90 and r > g * 1.45 and b < 90


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    out = os.path.join(os.path.dirname(here), "res", "assets", "ninjatools", "textures", "entity", "sixpaths_sage.png")
    with zipfile.ZipFile(sys.argv[1]) as jar:
        img = Image.open(BytesIO(jar.read(TOAD))).convert("RGBA")
    px = img.load()
    for y in range(img.height):
        for x in range(img.width):
            if orange(px[x, y]):
                px[x, y] = (0, 0, 0, 0)
    for cx, cy in PUPILS:
        # The bar itself (its dark pixels near the middle, inside the iris ring), turned 90 degrees round the
        # pupil's centre and laid over it: the upright stroke is the same bar.
        bar = {}
        for dy in range(-BAR, BAR + 1):
            for dx in range(-BAR, BAR + 1):
                c = px[cx + dx, cy + dy]
                if c[3] > 0 and sum(c[:3]) < DARK:
                    bar[(dx, dy)] = c
        for (dx, dy), c in bar.items():
            px[cx + dy, cy + dx] = c
    img.save(out, optimize=True)
    preview = Image.new("RGBA", (260, 110), (58, 92, 58, 255))
    preview.alpha_composite(img.crop((256, 370, 516, 480)))
    preview.resize((780, 330), Image.NEAREST).save(os.path.join(here, "ref", "sixpaths_eyes_preview.png"))
    print(out)


if __name__ == "__main__":
    main()
