#!/usr/bin/env python3
"""Raikage pants texture: ShinobiCraft's Kumogakure pants (kumoarmor.png, 64x64 model units at 8 px) with the torso
("shirt" box, texOffs 16,16, 8x12x4) cleared, and the Raikage belt (Naruto Expansion addon, 1.12: one box 8x6x4 at
texOffs 0,0 on a 30x30 grid, 1024 px) painted on the lower half of that torso. Output at 16 px per unit (1024x1024).
Run: python3 -I tools/raikage_pants.py <out texture> <out icon>"""
import os
import sys
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
S = 16  # output px per model unit
WAIST = 6  # torso rows (of 12) cut away above the pants' waist
kumo = Image.open(os.path.join(HERE, "ref/kumoarmor.png")).convert("RGBA")
out = kumo.resize((64 * S, 64 * S), Image.NEAREST)
belt = Image.open(os.path.join(HERE, "ref/raikage_belt_1024.png")).convert("RGBA")
bs = belt.size[0] / 30.0


def faces(u, v, w, h, d):
    """Box UV faces (name -> x, y, width, height) in units, Minecraft layout."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h)}


shirt = faces(16, 16, 8, 12, 4)
band = faces(0, 0, 8, 6, 4)
clear = Image.new("RGBA", (1, 1), (0, 0, 0, 0))
for name, (x, y, w, h) in shirt.items():
    out.paste(clear.resize((w * S, h * S)), (x * S, y * S))
# The pants still come up to the waist: the lower half of the torso (rows 6-12) keeps the pants' own fabric, under
# the belt; only the top half is cut (else it looks like sagging pants), and the bottom face stays as it was.
for name in ("right", "front", "left", "back"):
    x, y, w, h = shirt[name]
    out.paste(kumo.crop((x * 8, (y + WAIST) * 8, (x + w) * 8, (y + h) * 8)).resize((w * S, (h - WAIST) * S), Image.NEAREST),
              (x * S, (y + WAIST) * S))
# The shirt's zipper ends in the waist rows: paint it over with the fabric around it.
x, y, w, h = shirt["front"]
for py in range((y + WAIST) * S, (y + h) * S):
    row = [out.getpixel((px, py)) for px in range(x * S, (x + w) * S)]
    dark = sorted(row, key=lambda c: sum(c[:3]))[len(row) // 3]
    for px in range(x * S, (x + w) * S):
        if sum(out.getpixel((px, py))[:3]) > sum(dark[:3]) + 90:
            out.putpixel((px, py), dark)
x, y, w, h = shirt["bottom"]
out.paste(kumo.crop((x * 8, y * 8, (x + w) * 8, (y + h) * 8)).resize((w * S, h * S), Image.NEAREST), (x * S, y * S))
for name in ("right", "front", "left", "back"):
    bx, by, bw, bh = band[name]
    src = belt.crop((round(bx * bs), round(by * bs), round((bx + bw) * bs), round((by + bh) * bs)))
    x, y, w, h = shirt[name]
    # The belt box is the torso's lower half (y 6 to 12), so it goes on the lower 6 rows of each side face.
    out.alpha_composite(src.resize((bw * S, bh * S), Image.LANCZOS), (x * S, (y + 6) * S))
out.save(sys.argv[1])

# Icon: the Kumo pants icon (64 px) with its torso cut off above the legs (row 34) and the belt across the waist.
icon = Image.open(os.path.join(HERE, "ref/kumo_pants_item.png")).convert("RGBA")
icon.paste(Image.new("RGBA", (64, 34), (0, 0, 0, 0)), (0, 0))
front = belt.crop((round(4 * bs), round(4 * bs + 1.4 * bs), round(12 * bs), round(4 * bs + 5.2 * bs)))
icon.alpha_composite(front.resize((28, 14), Image.LANCZOS), (18, 24))
icon.save(sys.argv[2])
