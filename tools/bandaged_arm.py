"""The Hashirama Cells arm (LostArm bandaged): res/assets/ninjatools/textures/entity/bandaged_arm.png, drawn by
NinjaToolsClient.bandageLook on the main arm's sleeve. After the user's reference (Neji's wrapped arm, 2026-11-12):
wide off-white strips wound round the arm at a slant, each strip's lower edge in shadow, a loose end at the wrist.
Pixel art at the skin's own 64x64, both sleeves (right 40,32 / left 48,48).

Also draws tools/preview/output/bandaged_arm.png on the user's skin.
Run: python3 -I tools/bandaged_arm.py
"""
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, HERE)
import karma_marks as km  # noqa: E402  (the preview renderer)

OUT = os.path.join(ROOT, "res/assets/ninjatools/textures/entity/bandaged_arm.png")
PREVIEW = os.path.join(HERE, "preview/output/bandaged_arm.png")

CLOTH = [(238, 234, 222), (230, 225, 211)]   # strips alternate a little
SHADE = (200, 193, 176)
EDGE = (158, 150, 134)
STRIP = 3          # px per strip
SLANT = 4          # one px of rise every SLANT px round the arm


def strip_at(u, v):
    """Which strip and where in it (0 = top) a pixel of the side strip is: u round the arm 0-15, v down 0-11."""
    t = v + u // SLANT
    return t // STRIP, t % STRIP


def sleeve(im, origin):
    ox, oy = origin
    # Sides: 16 x 12 below the 4 px of top/bottom faces.
    for u in range(16):
        for v in range(12):
            k, pos = strip_at(u, v)
            col = CLOTH[k % 2]
            if pos == STRIP - 1:
                col = EDGE if u % SLANT == SLANT - 1 else SHADE
            im.putpixel((ox + u, oy + 4 + v), col + (255,))
    # Top (shoulder end) and bottom (hand end).
    for u in range(4):
        for v in range(4):
            im.putpixel((ox + 4 + u, oy + v), CLOTH[0] + (255,))
            im.putpixel((ox + 8 + u, oy + v), (CLOTH[1] if (u + v) % 3 else SHADE) + (255,))
    # The loose end hanging at the wrist, on the back face.
    for v, u in ((10, 13), (11, 13), (11, 14)):
        im.putpixel((ox + u, oy + 4 + v), SHADE + (255,))


def main():
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    sleeve(im, (40, 32))
    sleeve(im, (48, 48))
    im.save(OUT)
    skin = Image.open(os.path.join(HERE, "ref/user_skin.png")).convert("RGBA")
    # The bandage replaces the main arm's sleeve: put it on the skin's outer layer for the preview.
    dressed = skin.copy()
    dressed.paste(Image.new("RGBA", (16, 16), (0, 0, 0, 0)), (40, 32))
    dressed.alpha_composite(im.crop((40, 32, 56, 48)), (40, 32))
    blank = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    cell = (320, 480)
    sheet = Image.new("RGB", (cell[0] * 4, cell[1]), (30, 31, 36))
    d = ImageDraw.Draw(sheet)
    for i, (yaw, robe, cap) in enumerate(((35, False, "front-right"), (-150, False, "back"), (90, False, "side"),
                                          (35, True, "with your robe"))):
        sheet.paste(km.render(dressed, blank, None, None, yaw, -6, 12, cell, robe, dy=-1.0), (i * cell[0], 0))
        d.text((i * cell[0] + 8, 8), "Hashirama arm - " + cap, fill=(255, 255, 255))
    sheet.save(PREVIEW)
    print(PREVIEW)


if __name__ == "__main__":
    main()
