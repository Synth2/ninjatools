"""Matatabi's stage-2 cloak: ShinobiCraft's yellow Kurama cloak (bijucloak_kurama.png) recoloured to Two-Tails blue flame.
Coloured pixels get their hue turned from yellow/orange to blue (bright ones toward pale cyan, like the flame's core);
black markings, greys and transparency stay as they are."""
import colorsys, sys, zipfile, io
from PIL import Image

SC = sys.argv[1]
OUT = "res/assets/ninjatools/textures/bijucloak_matatabi.png"
with zipfile.ZipFile(SC) as z:
    im = Image.open(io.BytesIO(z.read("assets/narutomod/textures/bijucloak_kurama.png"))).convert("RGBA")
px = im.load()
for y in range(im.height):
    for x in range(im.width):
        r, g, b, a = px[x, y]
        if a == 0:
            continue
        h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
        if s < 0.12:
            continue
        # yellow/orange (about 0.08-0.17) -> blue (about 0.56-0.62), bright parts paler and a little cyan
        h = (0.61 - (h - 0.12) * 0.8) % 1.0
        s = min(1.0, s * 1.9 + 0.15)
        v = v * 0.92
        nr, ng, nb = colorsys.hsv_to_rgb(h, s, v)
        px[x, y] = (int(nr * 255), int(ng * 255), int(nb * 255), a)
im.save(OUT)
print("wrote", OUT)
