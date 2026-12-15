"""One of Baryon Mode's flame tails for Ninjatools, after the user's reference (tools/ref/baryon_ref.png): a soft,
see-through tongue of red flame, narrow at the root (bottom), widest past the middle and curling to a point at the
top. Deep red inside, a pale pink glow toward the edge that fades out (no hard outline), and streaks of flame
running up it. 64x128, drawn on quads.

Run: python3 -I tools/baryon_petal.py
"""
import math
import os

from PIL import Image

W, H = 64, 128
SAMPLES = 3
DEEP = (175, 12, 10)
EDGE = (245, 70, 55)
GLOW = (255, 205, 195)


def shape(v):
    """Centre (x, -0.5..0.5) and half width of the flame at height v (0 root, 1 tip)."""
    half = 0.48 * math.sin(math.pi * min(1.0, v ** 0.7)) ** 0.9 * (1.0 - v ** 3) + 0.03 * (1.0 - v)
    centre = 0.12 * math.sin(math.pi * v) - 0.22 * v ** 3
    return centre, half


def colour(x, v):
    centre, half = shape(v)
    if half <= 0.0:
        return None
    d = abs(x - centre) / half
    if d >= 1.0:
        return None
    # Red deepening inward, a pale glow near the edge.
    t = min(1.0, d / 0.8)
    c = [DEEP[i] + (EDGE[i] - DEEP[i]) * t ** 1.4 for i in range(3)]
    glow = max(0.0, 1.0 - abs(d - 0.82) / 0.14)
    c = [c[i] + (GLOW[i] - c[i]) * glow * 0.55 for i in range(3)]
    # Fades out to nothing at the edge and toward the tip; streaks of flame running up it.
    alpha = (1.0 - d ** 3.0) ** 0.9 * (1.0 - 0.5 * v ** 3)
    streak = 0.88 + 0.12 * math.sin(x * 22.0 + math.sin(v * 6.0) * 2.0 + v * 4.0)
    alpha *= streak
    return tuple(int(ch) for ch in c) + (int(235 * alpha),)


def main():
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()
    for y in range(H):
        for x in range(W):
            rgb = [0, 0, 0]
            alpha = 0
            covered = 0
            for sy in range(SAMPLES):
                for sx in range(SAMPLES):
                    c = colour((x + (sx + 0.5) / SAMPLES) / W - 0.5, 1.0 - (y + (sy + 0.5) / SAMPLES) / H)
                    if c:
                        covered += 1
                        alpha += c[3]
                        for i in range(3):
                            rgb[i] += c[i]
            if covered:
                px[x, y] = tuple(v // covered for v in rgb) + (alpha // (SAMPLES * SAMPLES),)
    here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(here, "res", "assets", "ninjatools", "textures", "entity", "baryon_petal.png")
    img.save(out)
    print(out)


if __name__ == "__main__":
    main()
