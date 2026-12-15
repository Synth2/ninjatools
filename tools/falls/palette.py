"""Full-block palette with average texture colours, for sampling reference images into blocks."""
import os
import numpy as np
from PIL import Image
from render import TEX

COLORS = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple',
          'blue', 'brown', 'green', 'red', 'black']
STONE = ['stone', 'stone_bricks', 'cracked_stone_bricks', 'andesite', 'polished_andesite', 'tuff', 'deepslate_bricks',
         'deepslate_tiles', 'polished_deepslate', 'cobbled_deepslate', 'cracked_deepslate_bricks', 'dark_prismarine',
         'prismarine', 'prismarine_bricks', 'lapis_block', 'gold_block', 'raw_gold_block', 'warped_planks', 'calcite',
         'smooth_stone',
         'polished_diorite', 'mossy_stone_bricks', 'bamboo_planks', 'oxidized_cut_copper', 'weathered_cut_copper',
         'exposed_cut_copper', 'cut_copper',
         'mossy_cobblestone', 'moss_block']


def avg(name):
    for n in (name, name + '_side'):
        p = TEX + n + '.png'
        if os.path.exists(p):
            a = np.asarray(Image.open(p).convert('RGB'), dtype=float)[:16, :16]
            return a.reshape(-1, 3).mean(0)
    return None


def lab(rgb):
    c = np.asarray(rgb, float) / 255.0
    c = np.where(c > 0.04045, ((c + 0.055) / 1.055) ** 2.4, c / 12.92)
    m = np.array([[0.4124, 0.3576, 0.1805], [0.2126, 0.7152, 0.0722], [0.0193, 0.1192, 0.9505]])
    xyz = c @ m.T / np.array([0.9505, 1.0, 1.089])
    f = np.where(xyz > 0.008856, np.cbrt(xyz), 7.787 * xyz + 16 / 116)
    return np.stack([116 * f[..., 1] - 16, 500 * (f[..., 0] - f[..., 1]), 200 * (f[..., 1] - f[..., 2])], -1)


MURAL = ['deepslate_tiles', 'deepslate_bricks', 'cobbled_deepslate', 'polished_deepslate', 'cracked_deepslate_bricks',
         'stone_bricks', 'tuff', 'dark_prismarine', 'warped_planks', 'lapis_block', 'blue_concrete', 'light_blue_concrete',
         'cyan_concrete', 'cyan_terracotta', 'prismarine', 'gold_block', 'raw_gold_block', 'yellow_terracotta',
         'orange_terracotta', 'brown_terracotta', 'green_terracotta', 'lime_terracotta', 'white_concrete', 'light_gray_concrete',
         'black_terracotta', 'gray_terracotta', 'brown_concrete']


def palette(mural=False):
    names, cols, pen = [], [], []
    if mural:
        for s in MURAL:
            names.append(s); cols.append(avg(s)); pen.append(3.0 if s.endswith('concrete') else 0.0)
        return names, np.array(cols), np.array(pen)
    for c in COLORS:
        for kind, p in (('concrete', 6.0), ('terracotta', 1.5)):
            names.append(c + '_' + kind); cols.append(avg(c + '_' + kind)); pen.append(p)
    for s in STONE:
        a = avg(s)
        if a is not None:
            names.append(s); cols.append(a); pen.append(0.0)
    return names, np.array(cols), np.array(pen)


def nearest(rgb, names, cols, pen):
    L = lab(cols)
    q = lab(np.asarray(rgb, float))
    d = np.linalg.norm(q[..., None, :] - L, axis=-1) + pen
    return np.argmin(d, -1)


if __name__ == '__main__':
    import sys
    names, cols, pen = palette()
    for h in sys.argv[1:]:
        rgb = [int(h[i:i + 2], 16) for i in (1, 3, 5)]
        L = lab(cols); d = np.linalg.norm(lab(np.array(rgb, float)) - L, axis=-1)
        print(h, [names[i] for i in np.argsort(d)[:5]])
