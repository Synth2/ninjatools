"""Clans tab mockup after the Clans update (4.308.0, NinjaToolsClient.ClansScreen): same layout numbers: sidebar 88,
cards 330 wide in two columns (gap 8) from y 56, row height = the taller card, Join/Leave 56x16 top-right.
GUI 960x540 (1920x1080 at GUI scale 2, the user's setting), drawn at 2x.
Run: python3 -I tools/preview/clans_update_preview.py out.png [clan id that is yours]"""
import sys

from PIL import Image, ImageDraw, ImageFont

W, H, S = 960, 540, 2
TABS = ["Moves", "Taijutsu", "Ultimates", "Modes", "Clans", "Eyes", "Teams", "Travel", "Cheats", "What's New"]
NAMES = ["No clan", "Senju", "Uchiha", "Hyuga", "Uzumaki", "Nara", "Akimichi"]
COL = [0xAAAAAA, 0x5FD35F, 0xD9453A, 0xC2B3F0, 0xF07A3A, 0x7FA35A, 0xF0A83A]
PASSIVES = [[], ["Vitality: +20% max health, regeneration", "Born with Wood Release (no Zetsu flesh)",
                 "Wood Release costs 25% less chakra"],
            ["Born with the Sharingan", "Fire Release costs 25% less chakra", "Sharingan on: +10% damage"],
            ["Born with the Byakugan", "Gentle Fist: bare hands drain 4% chakra", "  (half of it comes to you)",
             "Bare-handed hits +10% damage"],
            ["Life force: +25% max health", "Chakra recovers in battle (1.5% / 2s)", "Born with the Sealing Chains scroll",
             "Sealing Chains cost 50% less chakra"],
            ["Born with the Shadow Imitation scroll", "Shadow Imitation costs 50% less chakra", "Standing still: +1% chakra a second"],
            ["Born with the Multi-Size scroll", "Multi-Size costs 50% less chakra", "+20% max health, hard to knock back",
             "Eating restores 10% chakra"]]
LOCKS = [[], ["Wood Sage Mode: Wood Pillar, Root Bind, Wood Dragon"], [], [], [], [], []]
CARD_W, GAP, LINE, TOP = 330, 8, 11, 56


def rgb(c):
    return (c >> 16 & 255, c >> 8 & 255, c & 255)


def card_h(i):
    locks = len(LOCKS[i])
    return 22 + (len(PASSIVES[i]) + 1 + (locks + 1 if locks else 0)) * LINE + 6


def main():
    out = sys.argv[1]
    own = int(sys.argv[2]) if len(sys.argv) > 2 else 2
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
    cols = 2
    left = cx - (cols * CARD_W + GAP) / 2
    y = TOP
    for row in range(3):
        ids = [1 + row * 2, 2 + row * 2]
        h = max(card_h(i) for i in ids)
        for col, i in enumerate(ids):
            x = left + col * (CARD_W + GAP)
            mine = own == i
            rect(x, y, x + CARD_W, y + h, 0x142414 if mine else 0x1A1A22)
            rect(x, y, x + 3, y + h, COL[i])
            text(NAMES[i] + ("  (your clan)" if mine else ""), x + 10, y + 10, COL[i])
            bx, by = x + CARD_W - 64, y + 6
            rect(bx, by, bx + 56, by + 16, 0x26262E)
            rect(bx, by + 15, bx + 56, by + 16, 0x40404C)
            text("Leave" if mine else "Join", bx + 28, by + 4, 0xFFFFFF, True)
            ly = y + 28
            text("Passives", x + 10, ly, 0xFFAA00)
            ly += LINE
            for s in PASSIVES[i]:
                text(("  " if s.startswith(" ") else "+ ") + s.strip(), x + 14, ly, 0xCCEECC)
                ly += LINE
            if LOCKS[i]:
                text("Only for this clan", x + 10, ly, 0xFFAA00)
                ly += LINE
                for s in LOCKS[i]:
                    text("- " + s, x + 14, ly, 0xEECCAA)
                    ly += LINE
        y += h + GAP
    img.save(out)
    print(out)


if __name__ == "__main__":
    main()
