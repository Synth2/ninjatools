"""Offline preview of the Lava Rasenshuriken molten dome (same heat function as RasenshurikenClient.moltenDome, additive on a dark ground)."""
import math, sys
import numpy as np
from PIL import Image

S = 480
def render(age, elev=0.28):
    lon, lat = 96, 48
    img = np.zeros((S, S, 3), float); img[:] = (22, 22, 30)
    sink = max(0, min(1, (age - 60) / 40)); live = 1 - sink * sink; ys = 1 - 0.88 * sink
    pulse = 0.85 + 0.15 * math.sin(age * 0.35)
    def pt(th, lg):
        x = math.sin(th) * math.cos(lg); y = math.cos(th) * ys; z = math.sin(th) * math.sin(lg)
        y2 = y * math.cos(elev) - z * math.sin(elev); z2 = y * math.sin(elev) + z * math.cos(elev)
        k = 5.0 / (5.0 + z2)
        return S / 2 + x * k * 190, S / 2 + 20 - y2 * k * 190
    def heat(th, lg):
        c1 = 1 - abs(math.sin(4 * lg + 2.2 * math.sin(5 * th + age * 0.04)))
        c2 = 1 - abs(math.sin(3 * th * 2 + 3 * lg - age * 0.03))
        vein = max(c1, c2 * 0.85) ** 5
        return min(1, vein + 0.12 + 0.1 * math.cos(th))
    from PIL import ImageDraw
    layer = Image.new('RGB', (S, S), (0, 0, 0)); d = ImageDraw.Draw(layer)
    acc = np.zeros((S, S, 3), float)
    for i in range(lat):
        for j in range(lon):
            th0, th1 = math.pi * i / lat, math.pi * (i + 1) / lat
            l0, l1 = 2 * math.pi * j / lon, 2 * math.pi * (j + 1) / lon
            hm = np.mean([heat(th0, l0), heat(th0, l1), heat(th1, l1), heat(th1, l0)])
            a = live * pulse * (0.1 + 0.75 * hm) * (0.3 + hm)
            col = (1.0, 0.25 + 0.7 * hm, 0.02 + 0.5 * hm * hm)
            poly = [pt(th0, l0), pt(th0, l1), pt(th1, l1), pt(th1, l0)]
            L = Image.new('L', (S, S), 0); ImageDraw.Draw(L).polygon(poly, fill=255)
            m = np.asarray(L, float) / 255
            for ch in range(3):
                acc[:, :, ch] += m * a * col[ch] * 255
    out = np.clip(img + acc, 0, 255).astype(np.uint8)
    return Image.fromarray(out)

if __name__ == '__main__':
    o = sys.argv[1] if len(sys.argv) > 1 else 'lava_preview.png'
    sh = Image.new('RGB', (S * 3, S))
    for i, a in enumerate([10, 40, 85]): sh.paste(render(a), (i * S, 0))
    sh.save(o); print('wrote', o)
