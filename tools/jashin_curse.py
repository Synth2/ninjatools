"""Draws Hidan's Jashin curse form for players (ninjatools:textures/entity/jashin_curse.png): ShinobiCraft's own, from
its Hidan texture (the black skin with the white skeleton and skull face its boss turns into during the ritual: the
model's jashinHead, jashinBody and jashinRightArm/LeftArm parts), moved onto a player skin's layout at the same 4x
(256x256). Legs are left out (Hidan keeps his trousers), and so are his own grey hair and purple waistband (the
player keeps theirs). NinjaToolsClient draws it over a player in the ritual.

Run: python3 -I tools/jashin_curse.py <ShinobiCraft jar>
"""
import os
import sys
import zipfile
from io import BytesIO

from PIL import Image

HIDAN = "assets/narutomod/textures/hidan.png"
S = 4
# (source box in ShinobiCraft's Hidan model, where it goes on a player skin), in 64x64 units.
PARTS = [
    ((0, 48, 32, 64), (0, 0)),      # jashinHead -> head
    ((32, 48, 56, 64), (16, 16)),   # jashinBody -> body
    ((40, 32, 56, 48), (40, 16)),   # jashinRightArm -> right arm
    ((40, 32, 56, 48), (32, 48)),   # jashinLeftArm (same texture) -> left arm
]


def hair_or_cloth(c):
    """Hidan's own grey hair and purple waistband: not the curse (the player keeps their own)."""
    r, g, b, a = c
    if a == 0:
        return False
    avg = (r + g + b) / 3
    grey_hair = 100 < avg < 225 and b >= r - 5 and max(r, g, b) - min(r, g, b) < 70
    purple = b > r + 8 and b > g + 8 and avg < 150
    return grey_hair or purple


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    out = os.path.join(os.path.dirname(here), "res", "assets", "ninjatools", "textures", "entity", "jashin_curse.png")
    with zipfile.ZipFile(sys.argv[1]) as jar:
        hidan = Image.open(BytesIO(jar.read(HIDAN))).convert("RGBA")
    sheet = Image.new("RGBA", (64 * S, 64 * S), (0, 0, 0, 0))
    for (x0, y0, x1, y1), (dx, dy) in PARTS:
        part = hidan.crop((x0 * S, y0 * S, x1 * S, y1 * S))
        px = part.load()
        for y in range(part.height):
            for x in range(part.width):
                if hair_or_cloth(px[x, y]):
                    px[x, y] = (0, 0, 0, 0)
        sheet.paste(part, (dx * S, dy * S))
    sheet.save(out, optimize=True)
    preview = Image.new("RGBA", sheet.size, (90, 90, 90, 255))
    preview.alpha_composite(sheet)
    preview.resize((512, 512), Image.NEAREST).save(os.path.join(here, "ref", "jashin_curse_preview.png"))
    print(out)


if __name__ == "__main__":
    main()
