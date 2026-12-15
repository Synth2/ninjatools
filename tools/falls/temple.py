"""The Tailed Beast Temple, inside the mountain behind the falls (after the Island Turtle temple, user reference images
tools/ref/temple*.png): a tunnel from the gallery behind the falls into a tall hall; a corridor between two platforms of
headless meditating statues; steps up to a terrace; a row of statues before a wall topped with bamboo; the shrine with the
glowing door in its middle; three stepped towers behind; the back wall's mural sampled from the reference picture, with two
thin waterfalls pouring from it."""
import numpy as np
from PIL import Image
import palette

FALLS = {}        # x -> (z, top y) of the hall's waterfalls (the game starts them: World.kick)
DOOR = None       # (x, y, z) of the glowing door's centre
REF = '/home/homer/Documents/ninjatools-src/tools/ref/temple_wall.png'

HX = 28           # hall interior x -HX..HX
Z_IN, Z_BACK = -40, -103   # hall interior z range (back wall at Z_BACK - 1)
STATUE = 'smooth_sandstone'
STATUE_GOLD = 'raw_gold_block'


def _cap(p, a, b, r):
    a, b = np.array(a, float), np.array(b, float)
    ab = b - a
    t = np.clip(((p - a) @ ab) / (ab @ ab), 0, 1)
    return np.linalg.norm(p - (a + t[..., None] * ab), axis=-1) < r


def _ell(p, c, r):
    return (((p - np.array(c, float)) / np.array(r, float)) ** 2).sum(-1) < 1


def statue_cells(scale):
    """A headless figure sitting cross-legged, hands in its lap, facing +z; cells (lx, ly, lz, part)."""
    g = np.stack(np.meshgrid(np.arange(-10, 11), np.arange(0, 20), np.arange(-3, 14), indexing='ij'), -1).astype(float)
    p = (g + (0, 0.5, 0)) / scale
    legs = _ell(p, (0, 1.0, 3.6), (5.2, 1.8, 2.9)) | _ell(p, (-3.6, 1.7, 4.6), (1.8, 1.3, 1.7)) | _ell(p, (3.6, 1.7, 4.6), (1.8, 1.3, 1.7))
    body = _ell(p, (0, 4.2, 2.2), (2.6, 2.4, 2.1)) | _ell(p, (0, 6.6, 2.0), (3.0, 2.1, 1.9)) | _cap(p, (-3.0, 7.8, 2.0), (3.0, 7.8, 2.0), 1.15)
    arms = np.zeros(p.shape[:-1], bool)
    bands = np.zeros(p.shape[:-1], bool)
    for s in (-1, 1):
        arms |= _cap(p, (s * 3.5, 7.6, 2.1), (s * 3.7, 4.8, 2.9), 1.0)
        arms |= _cap(p, (s * 3.7, 4.8, 2.9), (s * 1.0, 3.4, 4.6), 0.9)
        bands |= (np.abs(p[..., 1] - 6.4) < 0.4) & (np.abs(p[..., 0] - s * 3.55) < 1.6)
    hands = _ell(p, (0, 3.3, 4.7), (1.5, 0.9, 1.0))
    neck = (np.hypot(p[..., 0], p[..., 2] - 2.0) < 1.3) & (p[..., 1] > 8.4) & (p[..., 1] < 10.0)
    collar = (np.abs(np.hypot(p[..., 0], (p[..., 2] - 2.0) * 1.15) - 1.9) < 0.55) & (np.abs(p[..., 1] - 8.5) < 0.45)
    solid = (legs & (p[..., 1] >= 0)) | body | arms | hands | neck
    front = solid & ~np.concatenate([solid[:, :, 1:], np.zeros_like(solid[:, :, :1])], 2)
    gold = front & body & (np.abs(p[..., 1] - 7.2) < 0.55) & (np.abs(p[..., 0]) < 2.6)
    out = []
    for i, j, k in zip(*np.nonzero(solid)):
        out.append((int(g[i, j, k, 0]), int(g[i, j, k, 1]), int(g[i, j, k, 2]), bool(gold[i, j, k])))
    return out


def statue(W, ox, y, oz, f, scale=1.0):
    """f: the way it faces; (ox, oz) is the middle of its back row."""
    fx, fz = f
    rx, rz = fz, -fx
    for lx, ly, lz, dark in statue_cells(scale):
        lz += 2
        W.set(ox + lx * rx + lz * fx, y + ly, oz + lx * rz + lz * fz, STATUE_GOLD if dark else STATUE)


def prep(a):
    """The picture is dim; brighten and saturate it so it reads under the hall's light."""
    m = a.mean(-1, keepdims=True)
    a = m + (a - m) * 1.5
    return np.clip(a * 1.45 + 8, 0, 255)


def wall_block(x, y, z):
    h = (x * 73856093 ^ y * 19349663 ^ z * 83492791) & 0xFF
    return ('deepslate_bricks', 'deepslate_bricks', 'cracked_deepslate_bricks', 'deepslate_tiles', 'cyan_terracotta',
            'cobbled_deepslate', 'deepslate_bricks', 'polished_deepslate')[h % 8]


def build(W, floor, door_z):
    global DOOR
    F = floor           # floor block y; you walk at F + 1
    T = F + 3           # terrace top block
    CEIL = F + 36
    # shell, then the hall
    for x in range(-HX - 3, HX + 4):
        for z in range(Z_BACK - 4, Z_IN + 4):
            for y in range(F - 3, CEIL + 4):
                W.set(x, y, z, wall_block(x, y, z))
    W.box(-HX, F + 1, Z_BACK, HX, CEIL - 1, Z_IN, 'air')
    for x in range(-HX, HX + 1):
        for z in range(Z_BACK, Z_IN + 1):
            grout = x % 4 == 0 or z % 4 == 0
            h = (x * 31 + z * 17) % 9
            W.set(x, F, z, ('mossy_stone_bricks' if h < 4 else 'stone_bricks') if grout else
                  ('smooth_stone' if h else 'polished_andesite'))
            W.set(x, CEIL, z, 'deepslate_tiles')
    # tunnel from the gallery behind the falls
    W.box(-2, F, Z_IN + 1, 2, F, door_z, 'polished_deepslate')
    W.box(-2, F + 1, Z_IN + 1, 2, F + 5, door_z, 'air')
    for z in range(Z_IN + 1, door_z + 1, 2):
        W.set(0, F + 6, z, 'light[level=12]')
    # corridor platforms with big statues facing in
    for s in (-1, 1):
        for x in range(7, 14):
            for z in range(-73, -41):
                for y in range(F + 1, T + 1):
                    top = y == T
                    W.set(s * x, y, z, 'polished_deepslate' if top else ('cracked_stone_bricks' if (x + y + z) % 5 == 0 else 'stone_bricks'))
        for zc in (-47, -58, -69):
            statue(W, s * 13, T + 1, zc, (-s, 0), 0.95)
    # steps and the terrace
    for i, z in enumerate((-74, -75, -76)):
        W.box(-HX, F + 1, z, HX, F + i, z, 'polished_andesite') if i else None
        W.box(-HX, F + 1 + i, z, HX, F + 1 + i, z, 'polished_andesite_stairs[facing=north]')
    for x in range(-HX, HX + 1):
        for z in range(-91, -76):
            W.box(x, F + 1, z, x, T - 1, z, 'polished_andesite')
            W.set(x, T, z, 'smooth_stone' if (x % 4 and z % 4) else 'stone_bricks')
    # the statue wall: stone, a band of bamboo, a dark cap; statues sitting in front
    for x in range(-HX, HX + 1):
        for z in range(-91, -88):
            for y in range(T + 1, T + 15):
                st = ('cracked_stone_bricks' if (x * 7 + y * 3 + z) % 6 == 0 else 'stone_bricks') if y <= T + 10 else \
                    'bamboo_block[axis=y]' if y <= T + 13 else 'polished_deepslate'
                W.set(x, y, z, st)
    for s in (-1, 1):
        for xc in (12, 19, 26):
            statue(W, s * xc, T + 1, -88, (0, 1), 0.72)
    # the shrine: low pale walls, the glowing door, two stacked gables with wide eaves
    W.box(-4, T + 1, -91, 4, T + 7, -80, 'polished_diorite')
    W.box(-2, T + 1, -80, 2, T + 6, -80, 'polished_andesite')
    W.box(-1, T + 1, -81, 1, T + 5, -80, 'air')
    W.box(-1, T + 1, -81, 1, T + 5, -81, 'pearlescent_froglight[axis=y]')
    DOOR = (0, T + 3, -81)

    def gable(z1, z2, half, eave, wall_z):
        for k in range(half, -1, -1):
            y = eave + half - k
            for s in ((-1, 1) if k else (1,)):
                x = s * k
                for z in range(z1, z2 - 1, -1):
                    if k == 0:
                        W.set(x, y, z, 'polished_andesite')
                        W.set(x, y + 1, z, 'polished_andesite_slab[type=bottom]')
                    else:
                        W.set(x, y, z, 'polished_andesite_stairs[facing=%s]' % ('east' if s < 0 else 'west'))
                        W.set(x, y - 1, z1, 'polished_andesite_stairs[facing=%s,half=top]' % ('west' if s < 0 else 'east'), only_air=True) if k == half else None
                    if k < half - 2:
                        for z in range(wall_z, z2 - 1, -1):
                            W.box(x, T + 8, z, x, y - 1, z, 'polished_diorite')
    gable(-79, -85, 7, T + 7, -80)
    gable(-85, -92, 9, T + 10, -86)
    # three stepped towers behind
    for xc, w, d in ((0, 4, 4), (-8, 3, 3), (8, 3, 3)):
        zc = -97
        for y in range(F + 1, T + 15):
            W.box(xc - w, y, zc - d, xc + w, y, zc + d, 'deepslate_bricks')
        y = T + 15
        for k in range(w + 1):
            ww, dd = w - k, max(d - k, 0)
            W.box(xc - ww - 1, y, zc - dd - 1, xc + ww + 1, y, zc + dd + 1, 'polished_deepslate')
            for yy in (y + 1, y + 2):
                for x in range(xc - ww, xc + ww + 1):
                    for z in range(zc - dd, zc + dd + 1):
                        W.set(x, yy, z, 'cracked_deepslate_bricks' if (x + yy * 3 + z) % 7 == 0 else 'deepslate_bricks')
            y += 3
        W.set(xc, y, zc, 'deepslate_tile_wall'); W.set(xc, y + 1, zc, 'deepslate_tile_wall')
    # the mural, sampled from the reference picture
    names, cols, pen = palette.palette(mural=True)
    rows = CEIL - 1 - (T + 8) + 1
    im = Image.open(REF).convert('RGB')
    im = im.crop((0, 0, im.width, int(im.height * 400 / 720))).resize((2 * HX + 1, rows), Image.LANCZOS)
    a = prep(np.asarray(im, float))
    pick = palette.nearest(a, names, cols, pen)
    for r in range(rows):
        for c in range(2 * HX + 1):
            W.set(-HX + c, CEIL - 1 - r, Z_BACK - 1, names[pick[r, c]])
    # waterfalls out of the mural, into troughs
    for x, img_y in ((-19, 85), (13, 85)):
        y = CEIL - 1 - int(img_y / 400 * rows)
        W.set(x, y, Z_BACK - 1, 'water')
        W.kick.append((x, y, Z_BACK - 1))
        FALLS[x] = (Z_BACK, y - 1)
        W.box(x - 1, F, Z_BACK, x + 1, F, Z_BACK + 1, 'water')
    # light beams, hidden lights
    for x in (-HX + 1, HX - 1):
        for z in (-46, -56, -66, -100):
            W.box(x, F + 1, z, x, CEIL - 1, z, 'end_rod[facing=up]')
    for y in (F + 10, F + 28):
        for x in range(-24, 25, 12):
            for z in range(-44, -102, -10):
                W.set(x, y, z, 'light[level=13]', only_air=True)
