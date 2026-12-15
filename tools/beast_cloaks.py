"""Custom tailed beast cloaks (the user's idea: not everyone in Kurama's red/yellow): for each beast 2..8 a stage-1 cloak
(ShinobiCraft's bubbly red bijucloakl1.png recoloured) and a stage-2 cloak (the yellow Kurama cloak bijucloak_kurama.png
recoloured, keeping its black markings and eyes), each with the beast's own markings painted over the body area (the
left 512x512 of the 1024x512 texture is the tiled cloak surface). Matatabi's stage 2 is the blue one the user already
liked (bijucloak_matatabi.png, copied). Writes res/assets/ninjatools/textures/cloak/b<tails>_l<level>.png, which the
patched ItemBijuCloak.getArmorTexture returns (tools/patches/BeastCloakPatch.java).

Run: python3 -I tools/beast_cloaks.py <ShinobiCraft jar>
"""
import io
import math
import os
import random
import shutil
import sys
import zipfile

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(HERE, "res", "assets", "ninjatools", "textures", "cloak")

# Per beast: hue (0-1), saturation scale/add, value scale/add, for stage 1 and stage 2.
BEASTS = {
    2: dict(name="matatabi", h=0.60, s=(1.6, 0.15), v=(0.95, 0.05)),
    3: dict(name="isobu", h=0.47, s=(0.45, 0.05), v=(0.85, 0.12)),
    4: dict(name="songoku", h=0.03, s=(1.3, 0.1), v=(0.85, 0.0)),
    5: dict(name="kokuo", h=0.0, s=(0.12, 0.0), v=(0.55, 0.45)),
    6: dict(name="saiken", h=0.54, s=(0.35, 0.03), v=(0.6, 0.38)),
    7: dict(name="chomei", h=0.44, s=(1.2, 0.1), v=(0.9, 0.05)),
    8: dict(name="gyuki", h=0.88, s=(0.6, 0.05), v=(0.7, 0.0)),
}


def recolour(img, hue, s_mul, s_add, v_mul, v_add, keep_dark):
    a = np.asarray(img.convert("RGBA")).astype(np.float32) / 255.0
    rgb = a[..., :3]
    alpha = a[..., 3]
    mx = rgb.max(-1)
    mn = rgb.min(-1)
    sat = np.where(mx > 0, (mx - mn) / np.maximum(mx, 1e-6), 0)
    val = mx
    # Black markings and greys keep their colour (only coloured pixels change).
    coloured = (sat >= 0.12) & (alpha > 0)
    if keep_dark:
        coloured &= val > 0.18
    ns = np.clip(sat * s_mul + s_add, 0, 1)
    nv = np.clip(val * v_mul + v_add, 0, 1)
    out = hsv_to_rgb(np.full(sat.shape, hue), ns, nv)
    rgb = np.where(coloured[..., None], out, rgb)
    res = np.concatenate([rgb, alpha[..., None]], -1)
    return Image.fromarray((res * 255).astype(np.uint8), "RGBA")


def hsv_to_rgb(h, s, v):
    i = np.floor(h * 6).astype(int) % 6
    f = h * 6 - np.floor(h * 6)
    p = v * (1 - s)
    q = v * (1 - f * s)
    t = v * (1 - (1 - f) * s)
    choices = [(v, t, p), (q, v, p), (p, v, t), (p, q, v), (t, p, v), (v, p, q)]
    r = np.select([i == k for k in range(6)], [c[0] for c in choices])
    g = np.select([i == k for k in range(6)], [c[1] for c in choices])
    b = np.select([i == k for k in range(6)], [c[2] for c in choices])
    return np.stack([r, g, b], -1)


def overlay(base, layer, strength=1.0):
    """Paints `layer` (RGBA, same size) over the body area, keeping the cloak's own transparency."""
    a = np.asarray(base).astype(np.float32) / 255.0
    l = np.asarray(layer).astype(np.float32) / 255.0
    la = l[..., 3:4] * strength
    rgb = a[..., :3] * (1 - la) + l[..., :3] * la
    return Image.fromarray((np.concatenate([rgb, a[..., 3:4]], -1) * 255).astype(np.uint8), "RGBA")


def pattern(n, stage, size):
    """The beast's markings, painted over the 512x512 body area only."""
    rnd = random.Random(n * 10 + stage)
    w, h = size
    img = Image.new("RGBA", size, (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    body = 512
    if n == 2:
        # Wisps of pale blue flame rising.
        for _ in range(40):
            x = rnd.uniform(0, body)
            y = rnd.uniform(60, body)
            pts = [(x + math.sin(k * 0.6 + x) * 8, y - k * 9) for k in range(8)]
            d.line(pts, fill=(170, 225, 255, 150), width=rnd.randint(3, 6))
    elif n == 3:
        # Isobu's shell: hexagon plates with dark seams, coral nubs.
        r = 38
        for row in range(-1, body // int(r * 1.5) + 2):
            for col in range(-1, body // int(r * 1.75) + 2):
                cx = col * r * 1.75 + (row % 2) * r * 0.87
                cy = row * r * 1.5
                pts = [(cx + r * math.cos(math.pi / 3 * k + math.pi / 6), cy + r * math.sin(math.pi / 3 * k + math.pi / 6)) for k in range(7)]
                d.line(pts, fill=(30, 50, 45, 210), width=5)
        for _ in range(25):
            x, y = rnd.uniform(0, body), rnd.uniform(0, body)
            d.ellipse([x - 6, y - 6, x + 6, y + 6], fill=(230, 120, 110, 200))
    elif n == 4:
        # Glowing lava cracks.
        for _ in range(30):
            x, y = rnd.uniform(0, body), rnd.uniform(0, body)
            pts = [(x, y)]
            for _ in range(rnd.randint(4, 9)):
                x += rnd.uniform(-30, 30)
                y += rnd.uniform(-30, 30)
                pts.append((x, y))
            d.line(pts, fill=(255, 150, 30, 255), width=rnd.randint(3, 6))
            d.line(pts, fill=(255, 230, 120, 255), width=2)
    elif n == 5:
        # Kokuo: soft red stripes on white.
        for k in range(10):
            y = k * 52 + rnd.uniform(-8, 8)
            d.line([(0, y), (body * 0.3, y + 14), (body * 0.7, y - 10), (body, y + 6)], fill=(205, 70, 70, 170), width=8)
    elif n == 6:
        # Saiken: slime bubbles.
        for _ in range(70):
            x, y, r = rnd.uniform(0, body), rnd.uniform(0, body), rnd.uniform(6, 22)
            d.ellipse([x - r, y - r, x + r, y + r], outline=(235, 255, 255, 200), width=3)
            d.ellipse([x - r * 0.45, y - r * 0.6, x - r * 0.1, y - r * 0.25], fill=(255, 255, 255, 200))
    elif n == 7:
        # Chomei: shining segment bands like a beetle's shell.
        for k in range(12):
            y = k * 44
            d.rectangle([0, y, body, y + 6], fill=(15, 60, 55, 200))
            d.rectangle([0, y + 8, body, y + 14], fill=(190, 255, 220, 120))
        for _ in range(20):
            x, y = rnd.uniform(0, body), rnd.uniform(0, body)
            d.ellipse([x - 9, y - 4, x + 9, y + 4], fill=(255, 170, 60, 170))
    elif n == 8:
        # Gyuki: ink blots and tentacle-sucker rings.
        for _ in range(30):
            x, y, r = rnd.uniform(0, body), rnd.uniform(0, body), rnd.uniform(10, 30)
            d.ellipse([x - r, y - r * 0.7, x + r, y + r * 0.7], fill=(25, 10, 30, 190))
        for _ in range(40):
            x, y, r = rnd.uniform(0, body), rnd.uniform(0, body), rnd.uniform(5, 10)
            d.ellipse([x - r, y - r, x + r, y + r], outline=(235, 200, 220, 200), width=3)
    img = img.filter(ImageFilter.GaussianBlur(1.2 if stage == 2 else 2.5))
    # Only the body area: the right half holds the eyes and markings.
    ImageDraw.Draw(img).rectangle([body, 0, w, h], fill=(0, 0, 0, 0))
    # Stage 1 is bubbly see-through chakra: markings fainter.
    return img


def main():
    jar = sys.argv[1]
    with zipfile.ZipFile(jar) as z:
        l1 = Image.open(io.BytesIO(z.read("assets/narutomod/textures/bijucloakl1.png"))).convert("RGBA")
        l2 = Image.open(io.BytesIO(z.read("assets/narutomod/textures/bijucloak_kurama.png"))).convert("RGBA")
    os.makedirs(OUT, exist_ok=True)
    for n, b in BEASTS.items():
        for stage, base in ((1, l1), (2, l2)):
            if n == 2 and stage == 2:
                shutil.copy(os.path.join(HERE, "res", "assets", "ninjatools", "textures", "bijucloak_matatabi.png"),
                            os.path.join(OUT, "b2_l2.png"))
                continue
            img = recolour(base, b["h"], b["s"][0], b["s"][1], b["v"][0], b["v"][1], keep_dark=stage == 2)
            img = overlay(img, pattern(n, stage, img.size), 0.55 if stage == 1 else 0.9)
            path = os.path.join(OUT, "b%d_l%d.png" % (n, stage))
            img.save(path)
            print("wrote", path)


if __name__ == "__main__":
    main()
