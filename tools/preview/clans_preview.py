"""Clans tab mockup (NinjaToolsClient.ClansScreen), same layout numbers: sidebar 88 wide, tabs 20 high from y 30, card
300 wide at y 58, Join/Leave button 56x16 top-right of the card. GUI size 480x270 (a 1920x1080 window at GUI scale 4),
drawn at 3x. Run: python3 -I tools/preview/clans_preview.py out.png [senju]"""
import sys

from PIL import Image, ImageDraw, ImageFont

W, H, S = 480, 270, 3
TABS = ["Moves", "Ultimates", "Modes", "Clans", "Eyes", "Teams", "Travel", "Cheats", "What's New"]
NAMES = ["No clan", "Senju"]
COL = [0xAAAAAA, 0x5FD35F]
PASSIVES = ["Vitality: +20% max health, regeneration", "Born with Wood Release (no Zetsu flesh)",
            "Wood Release costs 25% less chakra"]
LOCKS = ["Wood Sage Mode: Wood Pillar, Root Bind, Wood Dragon"]


def rgb(c):
    return (c >> 16 & 255, c >> 8 & 255, c & 255)


def main():
    out = sys.argv[1]
    own = 1 if len(sys.argv) > 2 and sys.argv[2] == "senju" else 0
    img = Image.new("RGB", (W * S, H * S))
    d = ImageDraw.Draw(img)
    try:
        font = ImageFont.truetype("DejaVuSans.ttf", 7 * S)
    except OSError:
        font = ImageFont.load_default()

    def rect(x0, y0, x1, y1, c):
        d.rectangle([x0 * S, y0 * S, x1 * S - 1, y1 * S - 1], fill=rgb(c))

    def text(t, x, y, c, centre=False):
        w = d.textlength(t, font=font) if centre else 0
        d.text((x * S - w / 2, y * S), t, fill=rgb(c), font=font)

    for y in range(H):
        k = y / H
        rect(0, y, W, y + 1, (int(0x12 + (0x24 - 0x12) * k) << 16) | (int(0x12 + (0x0C - 0x12) * k) << 8) | int(0x1A + (0x10 - 0x1A) * k))
    side = 88
    rect(0, 0, side - 1, H, 0x0A0A10)
    rect(side - 1, 0, side, H, 0xB02020)
    text("NINJA TOOLS", side / 2, 11, 0xFF5533, True)
    for i, t in enumerate(TABS):
        y = 30 + i * 20
        if t == "Clans":
            rect(0, y, side - 1, y + 20, 0x2E1216)
            rect(0, y, 3, y + 20, 0xFF5533)
        text(t, 10, y + 6, 0xFFFFFF if t == "Clans" else 0x9A9AA6)
    cx = side + (W - side) / 2
    text("Clans", cx, 12, 0xFFFFFF, True)
    text("Pick a clan: its passives, plus clan-only things. Switch any time.", cx, 26, 0xAAAAAA, True)
    text("Your clan: " + NAMES[own], cx, 40, COL[own], True)
    x, y = cx - 170, 58
    h = 22 + (len(PASSIVES) + len(LOCKS) + 2) * 11 + 6
    rect(x, y, x + 340, y + h, 0x142414 if own == 1 else 0x1A1A22)
    rect(x, y, x + 3, y + h, COL[1])
    text("Senju" + ("  (your clan)" if own == 1 else ""), x + 10, y + 10, COL[1])
    bx, by = x + 340 - 64, y + 6
    rect(bx, by, bx + 56, by + 16, 0x26262E)
    rect(bx, by + 15, bx + 56, by + 16, 0x40404C)
    text("Leave" if own == 1 else "Join", bx + 28, by + 4, 0xFFFFFF, True)
    ly = y + 28
    text("Passives", x + 10, ly, 0xFFAA00)
    ly += 11
    for s in PASSIVES:
        text("+ " + s, x + 14, ly, 0xCCEECC)
        ly += 11
    text("Only for this clan", x + 10, ly, 0xFFAA00)
    ly += 11
    for s in LOCKS:
        text("- " + s, x + 14, ly, 0xEECCAA)
        ly += 11
    img.save(out)
    print(out)


if __name__ == "__main__":
    main()
