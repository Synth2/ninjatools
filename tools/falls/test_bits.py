import sys
import numpy as np
from PIL import Image
from world import World
import temple, palette, render
OUT = '/tmp/claude-1000/-home-homer/ea2b9bf0-2b58-4aa0-b02c-4687e5c193bc/scratchpad/temple/'
# mural mapped back to colours
names, cols, pen = palette.palette(mural=True)
im = Image.open(temple.REF).convert('RGB')
im = im.crop((0, 0, im.width, int(im.height * 400 / 720))).resize((57, 26), Image.LANCZOS)
a = temple.prep(np.asarray(im, float)) if hasattr(temple, 'prep') else np.asarray(im, float)
pick = palette.nearest(a, names, cols, pen)
Image.fromarray(cols[pick].astype(np.uint8)).resize((57 * 12, 26 * 12), Image.NEAREST).save(OUT + 'mural.png')
from collections import Counter
print(Counter(names[i] for i in pick.reshape(-1)).most_common(14))
# one statue
W = World(-20, 0, -12, 41, 20, 30)
W.box(-20, 0, -12, 20, 0, 17, 'polished_andesite')
temple.statue(W, -9, 1, -4, (0, 1), 1.1)
temple.statue(W, 9, 1, -4, (0, 1), 0.72)
render.render(W, (3, 9, 22), (0, 6, 0), OUT + 'one.png', 600, 400)
render.render(W, (-26, 9, 12), (-9, 6, 0), OUT + 'one_side.png', 500, 400)
