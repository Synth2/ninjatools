"""Taijutsu tab mockup (NinjaToolsClient.TaijutsuScreen), same layout numbers: sidebar 88, TOP 44, HEAD 13, box 14 high,
step 19, row gap 8, column width min(118, (W - 88 - 16) / 4). GUI 480 wide (1920x1080 at GUI scale 4), drawn 3x, full
tree height shown (in game the window scrolls if shorter). A few moves shown OFF, plus one hover tooltip.
Run: python3 -I tools/preview/taijutsu_tab_preview.py out.png"""
import sys

from PIL import Image, ImageDraw, ImageFont

S = 3
SIDE, TOP, HEAD, BOX_H, STEP, ROW_GAP = 88, 44, 13, 14, 19, 8
TABS = ["Moves", "Taijutsu", "Ultimates", "Modes", "Clans", "Eyes", "Teams", "Travel", "Cheats", "What's New"]
NAMES = ["Uppercut", "Slam", "Counter hit", "Punish", "Heavy punch", "Sky Launcher", "Leaf Rising Wind", "Earth-Splitting",
         "Pursuit", "Lion Combo", "Wall bounce", "Ground bounce", "Leaf Hurricane", "Wall kick", "Chakra dash", "Ninja step",
         "Air jump", "Dynamic Entry", "Leaf Gale", "Leaf Tornado", "Barrage", "Rising Rush", "Blitz", "Grab & throw",
         "Air Throw", "Air Chase", "Front Lotus", "Hidden Lotus", "Throw tech", "Perfect guard", "Parry", "Substitution",
         "Clash", "Tech recovery", "Combo breaker", "Rising Thunder Fist", "Dragon Rise", "Clone assist", "Leaf Iron Grip"]
BRANCH_NAMES = ["Punches", "Heavy", "Follow-ups", "Movement", "Barrage", "Grabs", "Specials"]
BRANCHES = [[0, 1], [4, 5, 6, 7], [8, 9, 12, 13], [14, 15, 16, 17, 18, 19], [20, 21, 22],
            [23, 38, 24, 25, 26, 27], [35, 36, 37]]
ACCENT = [0xFF8844, 0xFF5555, 0xFFCC44, 0x55CCFF, 0xFF77CC, 0xAA88FF, 0xFFFF77]
OFF = {38}
HOVER = 38


def rgb(c):
    return (c >> 16 & 255, c >> 8 & 255, c & 255)


def main():
    W = 480
    colw = min(118, (W - SIDE - 16) // 4)
    rowh = HEAD + 6 * STEP
    H = TOP + 2 * rowh + ROW_GAP + 6
    img = Image.new("RGB", (W * S, H * S))
    d = ImageDraw.Draw(img)
    try:
        font = ImageFont.truetype("DejaVuSans.ttf", 7 * S)
    except OSError:
        font = ImageFont.load_default()

    def rect(x0, y0, x1, y1, c):
        d.rectangle([x0 * S, y0 * S, x1 * S - 1, y1 * S - 1], fill=rgb(c))

    def text(t, x, y, c, centre_w=None):
        w = d.textlength(t, font=font) / S
        if centre_w is not None:
            if w > centre_w - 6:
                f2 = ImageFont.truetype("DejaVuSans.ttf", int(7 * S * (centre_w - 6) / w)) if font != ImageFont.load_default() else font
                d.text(((x + 3) * S, y * S + 2), t, fill=rgb(c), font=f2)
                return
            x += (centre_w - w) / 2
        d.text((x * S, y * S), t, fill=rgb(c), font=font)

    for y in range(H):
        k = y / H
        rect(0, y, W, y + 1, (int(0x12 + 0x12 * k) << 16) | (int(0x12 - 6 * k) << 8) | int(0x1A - 10 * k))
    rect(0, 0, SIDE - 1, H, 0x0A0A10)
    rect(SIDE - 1, 0, SIDE, H, 0xB02020)
    text("NINJA TOOLS", 16, 7, 0xFF5533)
    for i, t in enumerate(TABS):
        y = 30 + i * 20
        if t == "Taijutsu":
            rect(0, y, SIDE - 1, y + 20, 0x2E1216)
            rect(0, y, 3, y + 20, 0xFF5533)
        text(t, 10, y + 6, 0xFFFFFF if t == "Taijutsu" else 0x9A9AA6)
    cx = SIDE + (W - SIDE) // 2
    left = cx - colw * 2
    text("Taijutsu", cx - 18, 8, 0xFFFFFF)
    text("Grab & throw already uses Grab key on someone standing. Turn it off first.", cx - 165, 24, 0xFF5555)
    hover_at = None
    for b, moves in enumerate(BRANCHES):
        x = left + (b % 4) * colw + 4
        top = TOP + (b // 4) * (rowh + ROW_GAP)
        w = colw - 8
        text(BRANCH_NAMES[b].upper(), x, top + 1, ACCENT[b], w)
        for i, m in enumerate(moves):
            y = top + HEAD + i * STEP
            on = m not in OFF
            if i + 1 < len(moves):
                lx = x + w // 2
                rect(lx, y + BOX_H, lx + 1, y + STEP, ACCENT[b] if on else 0x555555)
            rect(x, y, x + w, y + BOX_H, ACCENT[b] if on else 0x4A4A52)
            rect(x + 1, y + 1, x + w - 1, y + BOX_H - 1, (0x1C261C if on else 0x202024) if m != HOVER else 0x303036)
            text(NAMES[m], x, y + 2, 0xFFFFFF if on else 0x6A6A72, w)
            if m == HOVER:
                hover_at = (x + w - 10, y + 8)
    if hover_at:
        hx, hy = hover_at[0] - 120, hover_at[1] + 10
        lines = [("Leaf Iron Grip", 0xAAAAAA), ("Left hand on their throat, 10 fast punches to", 0xFFFFFF),
                 ("the gut, the last one sends them flying. No pursuit", 0xFFFFFF),
                 ("Input: Grab key on someone standing", 0xFFFF55), ("OFF - click to turn on", 0x555555)]
        rect(hx, hy, hx + 206, hy + 6 + 10 * len(lines), 0x100010)
        rect(hx + 1, hy + 1, hx + 205, hy + 5 + 10 * len(lines), 0x1A0A2A)
        for i, (t, c) in enumerate(lines):
            text(t, hx + 4, hy + 3 + i * 10, c)
    img.save(sys.argv[1])
    print(sys.argv[1])


if __name__ == "__main__":
    main()
