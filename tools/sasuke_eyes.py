"""Draws Sasuke's eyes for Ninjatools' Sasuke's Rinnegan item: right eye Eternal Mangekyo, left eye his six-tomoe
Rinnegan.

ShinobiCraft's Eternal Mangekyo helmet texture is copied; inside the character's left eye (the right one in the
texture: the outline of the same eye in ShinobiCraft's Rinnegan helmet is kept) the pattern is sampled from the
user's reference, tools/ref/sasuke_rinnegan_ref.png. A strand of hair and a shine cross the reference's upper right;
the pattern there is taken from 120 degrees round instead (it repeats every 120 degrees). The item icon (128x128) is
the Eternal Mangekyo icon and the sampled Rinnegan side by side.

Run: python3 -I tools/sasuke_eyes.py <ShinobiCraft jar>
"""
import math
import os
import sys
import zipfile
from io import BytesIO

from PIL import Image

EMS = "assets/narutomod/textures/mangekyosharinganhelmet_eternal.png"
RINNEGAN = "assets/narutomod/textures/rinneganhelmet.png"
EMS_ICON = "assets/narutomod/textures/item/mangekyosharingan_eterna.png"
HERE = os.path.dirname(os.path.abspath(__file__))
REF = Image.open(os.path.join(HERE, "ref", "sasuke_rinnegan_ref.png")).convert("RGB")
REF_PUPIL = (984.0, 618.0)
# The reference's lavender, for what isn't eye (skin, eyelid) at its edges.
LAVENDER = (198, 183, 206)
# Beyond this (reference pixels) dark means eyelid, not tomoe.
REF_PATTERN = 270.0
# Hair and shine: this angle range (degrees, y down) beyond REF_HAIR_FROM from the pupil.
HAIR = (-72.0, 2.0)
REF_HAIR_FROM = 150.0
# The character's left eye in the helmet textures (measured): bounds and pupil.
LEFT_EYE = (920, 136, 1006, 202)
PUPIL = (960.2, 169.4)
# Reference pixels per texture pixel.
EYE_SCALE = 10.5
ICON_SCALE = 8.7
SAMPLES = 6


def ref_colour(dx, dy):
    """The reference's colour at this offset (reference pixels) from its pupil, cleaned up."""
    r = math.hypot(dx, dy)
    a = math.degrees(math.atan2(dy, dx))
    if r > REF_HAIR_FROM and HAIR[0] <= a <= HAIR[1]:
        t = math.radians(120.0)
        dx, dy = dx * math.cos(t) - dy * math.sin(t), dx * math.sin(t) + dy * math.cos(t)
    x = int(REF_PUPIL[0] + dx)
    y = int(REF_PUPIL[1] + dy)
    if not (0 <= x < REF.width and 0 <= y < REF.height):
        return LAVENDER
    c = REF.getpixel((x, y))
    skin = c[0] > 200 and c[0] > c[2] + 12
    if skin or (r > REF_PATTERN and sum(c) < 300):
        return LAVENDER
    return c


def sample(ox, oy, scale):
    """Average reference colour over one texture pixel at this offset (texture pixels) from the pupil."""
    acc = [0, 0, 0]
    for sy in range(SAMPLES):
        for sx in range(SAMPLES):
            c = ref_colour((ox + (sx + 0.5) / SAMPLES) * scale, (oy + (sy + 0.5) / SAMPLES) * scale)
            for i in range(3):
                acc[i] += c[i]
    n = SAMPLES * SAMPLES
    return tuple(v // n for v in acc)


def main():
    out = os.path.join(os.path.dirname(HERE), "res", "assets", "ninjatools", "textures")
    os.makedirs(os.path.join(out, "item"), exist_ok=True)
    with zipfile.ZipFile(sys.argv[1]) as jar:
        ems = Image.open(BytesIO(jar.read(EMS))).convert("RGBA")
        rinnegan = Image.open(BytesIO(jar.read(RINNEGAN))).convert("RGBA")
        ems_icon = Image.open(BytesIO(jar.read(EMS_ICON))).convert("RGBA")
    helmet = ems.copy()
    helmet.paste((0, 0, 0, 0), LEFT_EYE)
    px = helmet.load()
    shape = rinnegan.load()
    for y in range(LEFT_EYE[1], LEFT_EYE[3]):
        for x in range(LEFT_EYE[0], LEFT_EYE[2]):
            c = shape[x, y]
            if c[3] == 0:
                continue
            ox = x - PUPIL[0]
            oy = y - PUPIL[1]
            # Keep ShinobiCraft's black eye outline (its pupil and ripples are redrawn).
            if (c[0] * 3 + c[1] * 6 + c[2]) / 10 < 60 and math.hypot(ox, oy) > 10:
                px[x, y] = c
            else:
                px[x, y] = sample(ox, oy, EYE_SCALE) + (c[3],)
    helmet.save(os.path.join(out, "sasuke_rinnegan_helmet.png"))
    # Icon: the sampled Rinnegan as a round 64x64 eye with a dark rim, next to the Eternal Mangekyo.
    eye = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    ep = eye.load()
    for y in range(64):
        for x in range(64):
            d = math.hypot(x + 0.5 - 32, y + 0.5 - 32)
            if d <= 30.0:
                ep[x, y] = sample(x - 32, y - 32, ICON_SCALE) + (255,)
            elif d <= 32.0:
                ep[x, y] = (25, 18, 30, 255)
    icon = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
    icon.paste(ems_icon, (0, 32))
    icon.paste(eye, (64, 32))
    icon.save(os.path.join(out, "item", "sasuke_rinnegan.png"))
    print(out)


if __name__ == "__main__":
    main()
