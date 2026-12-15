"""Edo Tensei cracks for Ninjatools' reanimated bodies: a 64x64 overlay on the player skin layout (its base layer
only), dark jagged cracks over a faint grey wash, transparent elsewhere.

Run: python3 -I tools/edo_cracks.py
"""
import os
import math
import random

from PIL import Image, ImageDraw

# Base-layer faces of the 64x64 player skin: head, body, right arm, left arm, right leg, left leg.
PARTS = [(0, 0, 32, 16), (16, 16, 40, 32), (40, 16, 56, 32), (32, 48, 48, 64), (0, 16, 16, 32), (16, 48, 32, 64)]
CRACK = (38, 32, 32, 235)
WASH = (150, 150, 150, 45)


def main():
    random.seed(7)
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    for x0, y0, x1, y1 in PARTS:
        draw.rectangle((x0, y0, x1 - 1, y1 - 1), fill=WASH)
    for x0, y0, x1, y1 in PARTS:
        area = (x1 - x0) * (y1 - y0)
        for _ in range(max(2, area // 60)):
            x = random.uniform(x0, x1 - 1)
            y = random.uniform(y0, y1 - 1)
            angle = random.uniform(0, 6.283)
            for _ in range(random.randint(3, 7)):
                angle += random.uniform(-0.9, 0.9)
                nx = min(x1 - 1, max(x0, x + 2.0 * math.cos(angle)))
                ny = min(y1 - 1, max(y0, y + 2.0 * math.sin(angle)))
                draw.line((x, y, nx, ny), fill=CRACK, width=1)
                x, y = nx, ny
    here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(here, "res", "assets", "ninjatools", "textures", "entity", "edo_cracks.png")
    img.save(out)
    print(out)


if __name__ == "__main__":
    main()
