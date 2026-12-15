"""Draws Itachi's Mangekyo Sharingan for Ninjatools' Itachi Mangekyo item.

ShinobiCraft's Mangekyo helmet texture (Sasuke's pattern) is copied and only its two eye circles are redrawn with
Itachi's pattern, sampled from tools/ref/itachi_mangekyo_ref.png (the user's reference: a circle filling a white
square). The item icon is the same pattern at 64x64.

Run: python3 -I tools/itachi_eyes.py <ShinobiCraft jar>
"""
import math
import os
import sys
import zipfile
from io import BytesIO

from PIL import Image

HELMET = "assets/narutomod/textures/mangekyosharinganhelmet_sasuke.png"
# The eye circles in that texture (measured): centers and radius in pixels.
EYES = [(832.0, 169.0), (958.5, 169.0)]
EYE_RADIUS = 18.7
SAMPLES = 4
REF = Image.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "ref", "itachi_mangekyo_ref.png")).convert("RGB")
# Sample a little inside the reference's own edge, so its white background never bleeds in.
REF_SCALE = 0.975


def pattern(u, v):
    """Colour at (u, v) in the unit disk (from the reference picture), or None outside it."""
    if math.hypot(u, v) > 1.0:
        return None
    w, h = REF.size
    x = min(w - 1, max(0, int((w / 2.0) + u * (w / 2.0) * REF_SCALE)))
    y = min(h - 1, max(0, int((h / 2.0) + v * (h / 2.0) * REF_SCALE)))
    return REF.getpixel((x, y))


def disk(size, cx, cy, radius, under=None):
    """Draws the pattern into an RGBA image (supersampled); outside the disk keeps `under`'s pixels."""
    img = under.copy() if under else Image.new("RGBA", size, (0, 0, 0, 0))
    px = img.load()
    for y in range(int(cy - radius) - 1, int(cy + radius) + 2):
        for x in range(int(cx - radius) - 1, int(cx + radius) + 2):
            acc = [0, 0, 0]
            inside = 0
            for sy in range(SAMPLES):
                for sx in range(SAMPLES):
                    u = (x + (sx + 0.5) / SAMPLES - cx) / radius
                    v = (y + (sy + 0.5) / SAMPLES - cy) / radius
                    c = pattern(u, v)
                    if c:
                        inside += 1
                        for i in range(3):
                            acc[i] += c[i]
            if inside == 0:
                continue
            n = SAMPLES * SAMPLES
            colour = tuple(acc[i] // inside for i in range(3))
            old = px[x, y]
            a = inside / n
            # Blend the edge with what was there.
            px[x, y] = tuple(int(colour[i] * a + old[i] * (1 - a)) for i in range(3)) + (max(old[3], int(255 * a)),)
    return img


def main():
    here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(here, "res", "assets", "ninjatools", "textures")
    os.makedirs(os.path.join(out, "item"), exist_ok=True)
    with zipfile.ZipFile(sys.argv[1]) as jar:
        helmet = Image.open(BytesIO(jar.read(HELMET))).convert("RGBA")
    for cx, cy in EYES:
        helmet = disk(helmet.size, cx, cy, EYE_RADIUS, helmet)
    helmet.save(os.path.join(out, "itachi_mangekyo_helmet.png"))
    icon = disk((64, 64), 32.0, 32.0, 31.5)
    icon.save(os.path.join(out, "item", "itachi_mangekyo.png"))
    print(out)


if __name__ == "__main__":
    main()
