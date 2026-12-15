#!/usr/bin/env python3
"""Generates the Falls of Truth island (terrain, falls, pool, gallery behind the falls, temple in the mountain) as
res/data/ninjatools/structures/falls.nts, placed by FallsOfTruth.java. x/z are relative to the island centre.
Run: python3 gen.py [--render]"""
import math
import sys
import numpy as np
from world import World, fbm
import temple

SEA_TOP = 53          # top water block of the flat sea
GROUND = 58           # basin ground (top block)
POOL_Y = 57           # pool surface (top water block)
LIP_Y = 112           # river water level at the lip of the falls
LIP_Z = -31           # last channel block; the falls drop down z = LIP_Z + 1
FALL_HALF = 5         # falls are x -5..5
ROCK = (0, -16)       # meditation rock centre, top 3x3 smooth stone at y GROUND
SHELF = (7, 13, -30, -25)  # rock shelf beside the falls (x1, x2, z1, z2), top y GROUND

W = World(-100, 40, -152, 201, 112, 255)
xs, ys, zs = W.coords()
X, Y, Z = W.ids.shape
rng = np.random.default_rng(7)

# ---- background (what the flat sea world already has) ----
SAND, WATER, AIR = W.p('sand'), W.p('water'), 0
for y in ys:
    if y <= 43:
        W.ids[:, y - W.y0, :] = SAND
    elif y <= SEA_TOP:
        W.ids[:, y - W.y0, :] = WATER
BG = W.ids.copy()

# ---- ground heights ----
xx, zz = np.meshgrid(xs, zs, indexing='ij')
d_isl = np.hypot(xx / 84.0, (zz + 20) / 96.0) + 0.10 * fbm(xx, 0, zz, 30, 11)
land = GROUND + 2.6 * fbm(xx, 0, zz, 20, 12) + 1.2 * fbm(xx, 5, zz, 7, 14)
t = np.clip((d_isl - 0.84) / 0.16, 0, 1)
g = np.where(d_isl < 1.0, land + (54.4 - land) * (t * t * (3 - 2 * t)), 53.6 - (d_isl - 1.0) / 0.22 * 10)
r_pool = np.hypot(xx - 0, (zz + 18) * 0.9)
w = np.clip((28 - r_pool) / 9.0, 0, 1)
g = g * (1 - w) + GROUND * w
g = np.clip(np.floor(g), 43, 200).astype(int)

# ---- the mountain ----
db = np.hypot(xx / 68.0, (zz + 78) / 52.0)
top = 115 + 15 * (1 - np.minimum(db, 1) ** 2) + 6 * fbm(xx, 0, zz, 24, 21) + 3 * fbm(xx, 1, zz, 8, 22)
e = np.clip((db - 1) / 0.42, 0, 1)
Hraw = np.where(db < 1, top, top - (top - 38) * e ** 1.15)
for s in (-1, 1):
    cx = s * (31 + 0.12 * (zz + 40))
    hz = np.interp(zz, [-60, -36, -12, 4, 14], [112, 108, 92, 70, 40])
    arm = hz - ((xx - cx) / 12.5) ** 2 * 32 + 5 * fbm(xx, 2, zz, 14, 23 + s)
    Hraw = np.maximum(Hraw, np.where((zz > -70) & (zz < 16), arm, -1000))
basin = (np.hypot(xx / 22.0, (zz + 14) / 17.0) < 1) | ((zz > -14) & (np.abs(xx) < 22 + (zz + 14) * 0.35))
Hm = np.where(basin, -1000, Hraw)

Y3 = ys[None, :, None]
wx = np.rint(5.5 * fbm(xs[:, None, None], ys[None, :, None] * 1.0, zs[None, None, :], 11, 31, 2)).astype(int)
wz = np.rint(5.5 * fbm(xs[:, None, None] + 300, ys[None, :, None] * 1.0, zs[None, None, :], 11, 37, 2)).astype(int)
ix = np.clip(np.arange(X)[:, None, None] + wx, 0, X - 1)
iz = np.clip(np.arange(Z)[None, None, :] + wz, 0, Z - 1)
solid_m = Y3 <= Hm[ix, iz]
del wx, wz, ix, iz
# The falls: a clean vertical face at LIP_Z and a clear drop in front of it.
fx1, fx2 = -8 - W.x0, 8 - W.x0 + 1
fz1, fz2 = -38 - W.z0, -27 - W.z0 + 1
zr = zs[fz1:fz2]
face_h = np.maximum(Hraw[fx1:fx2, fz1:fz2], LIP_Y + 4)
solid_m[fx1:fx2, :, fz1:fz2] = (zr[None, None, :] <= LIP_Z) & (Y3 <= face_h[:, None, :])
solid_g = Y3 <= g[:, None, :]
S = solid_g | solid_m
del solid_g

# ---- materials ----
up = np.zeros_like(S); up[:, :-1, :] = S[:, 1:, :]
side = np.zeros_like(S)
side[1:, :, :] |= ~S[:-1, :, :]; side[:-1, :, :] |= ~S[1:, :, :]
side[:, :, 1:] |= ~S[:, :, :-1]; side[:, :, :-1] |= ~S[:, :, 1:]
G3 = g[:, None, :]
rock = S & (Y3 > G3)
band = fbm(xs[:, None, None], ys[None, :, None] * 2.6, zs[None, None, :], 22, 41, 2)
moss = fbm(xs[:, None, None], ys[None, :, None], zs[None, None, :], 7, 43, 2)
rnd = rng.random(S.shape)
ids = W.ids
ids[S] = W.p('stone')
ids[rock & (band < -0.22)] = W.p('andesite')
ids[rock & (band > 0.30)] = W.p('tuff')
ids[rock & (rnd < 0.05)] = W.p('cobblestone')
face = rock & side & up
ids[face & (moss > 0.22)] = W.p('moss_block')
ids[face & (moss <= 0.22) & (rnd > 0.93)] = W.p('mossy_cobblestone')
# ground layers
gtop = S & ~up
dirt = S & (Y3 <= G3) & (Y3 > G3 - 4) & (G3 >= 55)
ids[dirt] = W.p('dirt')
beach = S & (Y3 <= G3) & (Y3 > G3 - 4) & (G3 < 55)
ids[beach] = W.p('sand')
ids[beach & (rnd < 0.12) & (G3 < 52)] = W.p('gravel')
ids[gtop & (Y3 >= 55) & ~(beach)] = W.p('grass_block')
flat = np.ones_like(S)
for sh, ax in ((1, 0), (-1, 0), (1, 2), (-1, 2)):
    flat &= np.roll(S, sh, ax)
ids[gtop & rock & ~flat] = W.p('moss_block')
ids[gtop & rock & (moss > 0.35)] = W.p('moss_block')
del flat
del up, side, band, moss, rnd, rock, face, gtop, dirt, beach
W.S = S
W.g = g


def column_top(x, z):
    col = W.ids[x - W.x0, :, z - W.z0]
    nz = np.flatnonzero((col != 0) & (col != WATER))
    return int(nz[-1] + W.y0) if len(nz) else W.y0


# ---- river on the mountain, over the lip ----
river = []
for z in range(LIP_Z, -87, -1):
    cx = 0 if z > -38 else int(round(3 * math.sin((z + 38) / 9.0)))
    river.append((z, cx))
for z, cx in river:
    hw = FALL_HALF if z > -80 else 7
    for x in range(cx - hw - 2, cx + hw + 3):
        bank = abs(x - cx) > hw
        for y in range(LIP_Y - 3, LIP_Y + 1):
            if bank or y < LIP_Y - 1:
                if W.get(x, y, z) in ('minecraft:air', 'minecraft:water'):
                    W.set(x, y, z, 'stone')
        if not bank:
            W.set(x, LIP_Y - 1, z, 'gravel' if (x * 7 + z * 3) % 5 else 'mossy_cobblestone')
            W.set(x, LIP_Y, z, 'water')
            W.box(x, LIP_Y + 1, z, x, 150, z, 'air')
        else:
            W.set(x, LIP_Y + 1, z, 'moss_block', only_air=False) if W.get(x, LIP_Y + 2, z) == 'minecraft:air' else None
            W.box(x, LIP_Y + 2, z, x, 150, z, 'air') if abs(x - cx) == hw + 1 else None
for x in range(-FALL_HALF, FALL_HALF + 1):
    W.kick.append((x, LIP_Y, LIP_Z))
W.box(-8, GROUND, LIP_Z + 1, 8, 150, LIP_Z + 3, 'air')

# ---- the pool, the rock, the shelf ----
pn = fbm(xx, 9, zz, 5, 51)
pool = ((np.hypot(xx / 14.0, (zz + 21) / 9.5) + 0.12 * pn) < 1) | ((np.abs(xx) <= 8) & (zz >= LIP_Z + 1) & (zz <= -24))
pool &= zz > LIP_Z
for i, j in zip(*np.nonzero(pool)):
    x, z = int(xs[i]), int(zs[j])
    W.set(x, 49, z, 'gravel' if (x + z) % 3 else 'clay')
    W.box(x, 50, z, x, POOL_Y, z, 'water')
    W.box(x, POOL_Y + 1, z, x, POOL_Y + 3, z, 'air')
for i, j in zip(*np.nonzero(~pool)):  # keep the pool's rim watertight
    x, z = int(xs[i]), int(zs[j])
    if abs(x) < 20 and LIP_Z < z < 0:
        for y in range(50, POOL_Y + 1):
            if W.get(x, y, z) in ('minecraft:air', 'minecraft:water'):
                W.set(x, y, z, 'stone' if y < POOL_Y else 'grass_block')
rx, rz = ROCK
for x in range(rx - 3, rx + 4):
    for z in range(rz - 3, rz + 4):
        for y in range(49, GROUND + 1):
            r = math.hypot(x - rx, (z - rz) * 1.1) - (y - 49) * 0.06
            if r < 2.7:
                W.set(x, y, z, 'smooth_stone' if (y == GROUND and abs(x - rx) <= 1 and abs(z - rz) <= 1)
                      else ('mossy_cobblestone' if (x * 5 + y * 3 + z) % 4 == 0 else 'stone'))
            elif y == GROUND:
                pass
for x, z in ((0, -12), (3, -20), (5, -23), (6, -26)):
    W.box(x, 49, z, x, POOL_Y, z, 'stone')
    W.set(x, POOL_Y, z, 'mossy_cobblestone')
x1, x2, z1, z2 = SHELF
for x in range(x1, x2 + 1):
    for z in range(z1, z2 + 1):
        W.box(x, 49, z, x, GROUND, z, 'stone')
        W.set(x, GROUND, z, 'moss_block' if (x + z) % 3 else 'mossy_cobblestone')
        W.box(x, GROUND + 1, z, x, GROUND + 6, z, 'air')
# lily pads
for i, j in zip(*np.nonzero(pool & (pn > 0.1))):
    x, z = int(xs[i]), int(zs[j])
    if z > -24 and rng.random() < 0.25 and W.get(x, POOL_Y, z) == 'minecraft:water' and W.get(x, POOL_Y + 1, z) == 'minecraft:air':
        W.set(x, POOL_Y + 1, z, 'lily_pad')

# ---- gallery behind the falls, tunnel to the temple ----
W.box(-6, GROUND, LIP_Z - 3, x2 - 2, GROUND, LIP_Z, 'mossy_cobblestone')
W.box(-6, GROUND + 1, LIP_Z - 3, x2 - 2, GROUND + 5, LIP_Z, 'air')
W.box(-7, GROUND + 6, LIP_Z - 4, x2 - 1, GROUND + 6, LIP_Z - 1, 'stone')
for x in range(x1, x2 - 1):  # shelf -> gallery
    W.box(x, GROUND + 1, LIP_Z, x, GROUND + 5, LIP_Z, 'air')
W.set(-6, GROUND + 3, LIP_Z - 3, 'soul_lantern[hanging=false]')
W.set(10, GROUND + 3, LIP_Z - 3, 'soul_lantern[hanging=false]')
temple.build(W, floor=GROUND, door_z=LIP_Z - 4)

# ---- the path from the beach to the pool ----
path = set()
for z in range(-10, 46):
    cx = int(round(3.5 * math.sin(z / 10.0)))
    for x in range(cx - 1, cx + 2):
        path.add((x, z))
for (x, z) in path:
    y = column_top(x, z)
    if W.get(x, y, z) == 'minecraft:grass_block':
        W.set(x, y, z, 'dirt_path' if (x * 3 + z) % 7 else 'coarse_dirt')

# ---- plants ----
LEAF = 'jungle_leaves[persistent=true]'
LOG = 'jungle_log[axis=y]'
VINE = {(-1, 0): 'vine[west=true]', (1, 0): 'vine[east=true]', (0, -1): 'vine[north=true]', (0, 1): 'vine[south=true]'}


def protected(x, z):
    return ((abs(x) < 17 and -32 < z < -4) or (x, z) in path or (abs(x) <= 9 and -90 < z < LIP_Z + 1)
            or abs(x) <= 2 and z > 34)

def no_big_tree(x, z):
    return abs(x - 3.5 * math.sin(z / 10.0)) < 12 and z > -10


def blob(cx, cy, cz, r, ry, leaf=LEAF):
    for x in range(int(cx - r - 1), int(cx + r + 2)):
        for y in range(int(cy - ry - 1), int(cy + ry + 2)):
            for z in range(int(cz - r - 1), int(cz + r + 2)):
                d = ((x - cx) / r) ** 2 + ((y - cy) / ry) ** 2 + ((z - cz) / r) ** 2
                if d < 1 - rng.random() * 0.25:
                    W.set(x, y, z, leaf, only_air=True)


def mega_tree(x, y, z, h):
    for dy in range(h):
        for dx in (0, 1):
            for dz in (0, 1):
                W.set(x + dx, y + dy, z + dz, LOG)
    for dx, dz in ((-1, 0), (2, 1), (0, 2), (1, -1), (-1, 1), (2, 0)):
        if rng.random() < 0.6:
            for dy in range(rng.integers(1, 4)):
                W.set(x + dx, y + dy, z + dz, LOG, only_air=True)
    cx, cz = x + 0.5, z + 0.5
    blob(cx, y + h, cz, 5.5 + rng.random() * 1.5, 2.6)
    blob(cx, y + h + 2, cz, 3.0, 1.6)
    for _ in range(rng.integers(2, 4)):
        a = rng.random() * 6.283
        by = y + int(h * (0.55 + rng.random() * 0.25))
        L = rng.integers(2, 5)
        ax = 'x' if abs(math.cos(a)) > abs(math.sin(a)) else 'z'
        for k in range(1, L + 1):
            W.set(int(round(cx + math.cos(a) * k)), by + k // 2, int(round(cz + math.sin(a) * k)), 'jungle_log[axis=%s]' % ax)
        blob(cx + math.cos(a) * L, by + L // 2 + 1, cz + math.sin(a) * L, 3.2, 1.6)
    for dy in range(2, h - 3):  # vines up the trunk
        for (vx, vz), st in VINE.items():
            if rng.random() < 0.18:
                ox = x - 1 if vx == 1 else x + 2 if vx == -1 else x + rng.integers(0, 2)
                oz = z - 1 if vz == 1 else z + 2 if vz == -1 else z + rng.integers(0, 2)
                W.set(ox, y + dy, oz, st, only_air=True)


def small_tree(x, y, z, h):
    for dy in range(h):
        W.set(x, y + dy, z, LOG)
    blob(x + 0.5, y + h - 0.5, z + 0.5, 2.8, 1.8)
    blob(x + 0.5, y + h + 1, z + 0.5, 1.6, 1.0)


def bush(x, y, z):
    W.set(x, y, z, LOG)
    blob(x + 0.5, y + 0.6, z + 0.5, 2.2 + rng.random(), 1.3, rng.choice([LEAF, 'oak_leaves[persistent=true]']))


ids = W.ids
grass = np.argwhere(ids == W.p('grass_block'))
rng.shuffle(grass)
trees = []
for gi, gy, gk in grass:
    x, y, z = int(gi + W.x0), int(gy + W.y0) + 1, int(gk + W.z0)
    if protected(x, z) or W.get(x, y, z) != 'minecraft:air':
        continue
    high = y > 90
    sp = 18 if high else 12
    if len(trees) < 45 and not no_big_tree(x, z) and all((x - a) ** 2 + (z - b) ** 2 > sp * sp for a, b in trees):
        if all(W.get(x + dx, y + dy, z + dz) == 'minecraft:air' for dx in (0, 1) for dz in (0, 1) for dy in (0, 6)) \
                and W.get(x + 1, y - 1, z + 1) != 'minecraft:air':
            mega_tree(x, y, z, int(rng.integers(11, 16) if high else rng.integers(15, 25)))
            trees.append((x, z))
            continue
    r = rng.random()
    if high and r < 0.6:
        continue
    if r < 0.006:
        small_tree(x, y, z, int(rng.integers(5, 9)))
    elif r < 0.03:
        bush(x, y, z)
    elif r < 0.36:
        W.set(x, y, z, 'grass')
    elif r < 0.50:
        W.set(x, y, z, 'fern')
    elif r < 0.54 and W.get(x, y + 1, z) == 'minecraft:air':
        kind = 'large_fern' if rng.random() < 0.6 else 'tall_grass'
        W.set(x, y, z, kind + '[half=lower]'); W.set(x, y + 1, z, kind + '[half=upper]')

# ---- vines down the cliffs ----
S = W.ids != 0
S &= W.ids != WATER
solid = lambda x, y, z: W.get(x, y, z) not in ('minecraft:air', 'minecraft:water') and 'vine' not in W.get(x, y, z) \
    and 'leaves' not in W.get(x, y, z)
faces = np.argwhere(S[1:-1, 30:95, 1:-1])
rng.shuffle(faces)
n = 0
for fi, fy, fk in faces[:400000]:
    x, y, z = int(fi + 1 + W.x0), int(fy + 30 + W.y0), int(fk + 1 + W.z0)
    if n > 2600 or rng.random() > 0.35:
        continue
    if abs(x) <= 9 and -36 < z < -20:
        continue
    if 'stone' not in W.get(x, y, z) and 'moss' not in W.get(x, y, z) and 'tuff' not in W.get(x, y, z) and 'andesite' not in W.get(x, y, z):
        continue
    for (vx, vz), st in VINE.items():
        ax, az = x - vx, z - vz  # the air cell the vine hangs in (rock is at +v from it)
        if W.get(ax, y, az) != 'minecraft:air' or W.get(ax, y + 1, az) == 'minecraft:air' and not solid(x, y + 1, z):
            continue
        if not (-60 < az < 40):
            continue
        L = int(rng.integers(3, 14))
        for k in range(L):
            if W.get(ax, y - k, az) != 'minecraft:air' or not solid(x, y - k, z):
                break
            W.set(ax, y - k, az, st)
        n += 1
        break

ARRIVE_Y = column_top(0, 40) + 1
print('floor', [W.get(x, 58, -46) for x in range(-2,3)], W.get(0,59,-46))
print('arrive y', ARRIVE_Y, 'palette', len(W.pal))
placed, runs = W.export('/home/homer/Documents/ninjatools-src/res/data/ninjatools/structures/falls.nts', BG)
print('placed', placed, 'runs', runs)

if '--render' in sys.argv:
    import render
    # what the game will add: the falls themselves (flowing water) for the preview
    for x in range(-FALL_HALF, FALL_HALF + 1):
        for y in range(POOL_Y + 1, LIP_Y + 1):
            W.set(x, y, LIP_Z + 1, 'water')
    for x, (wx_, wy_) in temple.FALLS.items():
        for y in range(GROUND + 1, wy_ + 1):
            W.set(x, y, wx_, 'water')
    out = '/tmp/claude-1000/-home-homer/ea2b9bf0-2b58-4aa0-b02c-4687e5c193bc/scratchpad/temple/'
    views = {'arrive': ((0, ARRIVE_Y + 5, 44), (0, 82, -30)), 'aerial': ((95, 150, 70), (0, 80, -40)),
             'pool': ((2, 62, -6), (0, 80, -31)), 'side': ((-120, 95, -20), (0, 85, -40)),
             'gallery': ((8, 60, -33), (-3, 60, -30)), 'hall': ((0, 63, -42), (0, 74, -100)),
             'shrine': ((0, 66, -66), (0, 74, -100)), 'corridor': ((-2, 65, -50), (10, 66, -60)), 'wall': ((0, 82, -74), (0, 80, -104)), 'statue': ((0, 66, -52), (12, 66, -58)), 'wallstat': ((-12, 66, -78), (-19, 66, -88))}
    for name in (sys.argv[sys.argv.index('--render') + 1:] or views):
        cam, look = views[name]
        render.render(W, cam, look, out + name + '.png', 800, 450)
        print('rendered', name)
