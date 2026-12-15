"""Obito form 2 necklace (user: the black cubes "gotta go or rework"): 6 of ShinobiCraft's own magatama (cut from the
back of madara_jinchuriki.png) painted flat across the chest of tt_body.png in a shallow arc -> tt_body2.png.
usage: python3 -I necklace.py <SC textures dir> <tt_body.png> <out tt_body2.png>"""
import sys
import numpy as np
from PIL import Image

sc, body, out = sys.argv[1:]
src = np.asarray(Image.open(sc + '/madara_jinchuriki.png').convert('RGBA'), float) / 255
t = np.asarray(Image.open(body).convert('RGBA'), float) / 255
s = src.shape[1] // 64
back = src[20 * s:32 * s, 32 * s:40 * s]
g = back[36:50, 14:25]                                   # one magatama (top-left of the 3x3 on the back)
ink = np.clip((0.35 - g[..., :3].mean(-1)) / 0.25, 0, 1) * (g[..., 3] > 0.5)
glyph = np.asarray(Image.fromarray((ink * 255).astype(np.uint8)).resize((8, 10), Image.LANCZOS), float) / 255
fx, fy = 20 * s, 20 * s                                   # front face of the body
for i in range(6):
    dx = i - 2.5
    x = int(fx + 4 + i * 9.6); y = int(fy + 7 + 0.9 * dx * dx)
    a = glyph[..., None]
    t[y:y + 10, x:x + 8, :3] = t[y:y + 10, x:x + 8, :3] * (1 - a) + 0.06 * a
Image.fromarray((np.clip(t, 0, 1) * 255).astype(np.uint8)).save(out)
print('ok')
