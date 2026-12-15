"""Eyes tab top (NinjaToolsClient.EyesScreen slots rows), same numbers: left = 88+16, headers at y-12, slot cells 24x24
at x left + i*84 (labels at +28), own eyes row at OWN_Y 98 with L/R buttons 12x11 at +20, cheat list header at 136.
Text width estimated like Minecraft's font (6 px per char). GUI 480x270 drawn at 3x.
Run: python3 -I tools/preview/eyes_tab_preview.py out.png"""
import sys
from PIL import Image, ImageDraw, ImageFont

W, H, S = 480, 200, 3
img = Image.new("RGB", (W * S, H * S), (22, 16, 24))
d = ImageDraw.Draw(img)
font = ImageFont.truetype("DejaVuSans.ttf", 7 * S)


def rect(x0, y0, x1, y1, c):
    d.rectangle([x0 * S, y0 * S, x1 * S - 1, y1 * S - 1], fill=c)


def text(t, x, y, c, centre=False):
    w = len(t) * 6 if centre else 0
    d.text(((x - w / 2) * S, y * S), t, fill=c, font=font)
    return x - w / 2, x - w / 2 + len(t) * 6


side = 88
rect(0, 0, side, H, (10, 10, 16))
rect(side - 1, 0, side, H, (176, 32, 32))
cx = side + (W - side) / 2
text("Eyes", cx, 12, (255, 255, 255), True)
a, b = text("Hold ; to pick your active eye.", cx, 25, (170, 170, 170), True)
assert a > side and b < W, "subtitle overflows"
left = side + 16
text("Eye slots (click to take out)", left, 40, (255, 170, 0))
for i, (lab, st, col) in enumerate((("Left", "active", (85, 255, 85)), ("Right", "in slot", (153, 153, 153)))):
    x = left + i * 84
    rect(x, 52, x + 24, 76, (38, 38, 46))
    rect(x + 4, 56, x + 20, 72, (180, 30, 30) if i == 0 else (150, 150, 160))
    text(lab, x + 28, 55, (255, 255, 255))
    text(st, x + 28, 65, col)
text("Your eyes (L / R = put in slot)", left, 86, (255, 170, 0))
for k in range(3):
    x = left + k * 30
    rect(x + 4, 98, x + 20, 114, (120, 60, 160))
    for j, l in enumerate("LR"):
        rect(x + j * 13, 118, x + j * 13 + 12, 129, (38, 38, 46))
        text(l, x + j * 13 + 6, 119, (255, 255, 255), True)
text("Get one (cheat):", left, 136, (255, 170, 0))
text("Sharingan", left, 150, (255, 170, 0))
img.save(sys.argv[1])
print(sys.argv[1])
