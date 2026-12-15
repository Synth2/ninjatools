"""Chunin arena (user's 2012 McRegion world ~/Downloads/'chunin arena.zip') -> 1.20.1 block states in a falls World.
usage: python3 -I convert.py <world dir> [out.nts]   (structure coords: arena centre = x/z 0, old grass level y3 -> y3)"""
import os, sys
import numpy as np
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.join(HERE, '..', 'falls'))
import mcr
from world import World

CX0, CX1, CZ0, CZ1 = -116, -106, 13, 21          # chunk bounds of the built area
TORCH = {1: 'east', 2: 'west', 3: 'south', 4: 'north'}
SIGN = {2: 'north', 3: 'south', 4: 'west', 5: 'east'}
STAIR = {0: 'east', 1: 'west', 2: 'south', 3: 'north'}
DOOR = {0: 'east', 1: 'south', 2: 'west', 3: 'north'}  # 1.2 iron door lower half: hinge-side facing
WOOL = {0: 'white', 4: 'yellow', 8: 'light_gray', 14: 'red', 15: 'black'}
SIMPLE = {1: 'stone', 2: 'grass_block', 3: 'dirt', 6: 'oak_sapling', 7: 'bedrock', 12: 'sand', 17: 'oak_log',
          18: 'oak_leaves[persistent=true]', 22: 'lapis_block', 24: 'sandstone', 31: 'grass', 37: 'dandelion',
          38: 'poppy', 43: 'smooth_stone_slab[type=double]', 44: 'smooth_stone_slab[type=bottom]',
          72: 'oak_pressure_plate', 76: 'redstone_torch', 80: 'snow_block', 89: 'glowstone', 111: 'lily_pad'}
CONNECT = {85: 'oak_fence', 101: 'iron_bars', 102: 'glass_pane'}
SOLID = {1, 2, 3, 7, 12, 17, 22, 24, 35, 43, 80, 89}


def load(world_dir):
    X, Z, Y = (CX1 - CX0 + 1) * 16, (CZ1 - CZ0 + 1) * 16, 128
    B = np.zeros((X, Y, Z), np.uint8); D = np.zeros((X, Y, Z), np.uint8)
    for ch in mcr.chunks(os.path.join(world_dir, 'region')):
        cx, cz = ch['xPos'], ch['zPos']
        if not (CX0 <= cx <= CX1 and CZ0 <= cz <= CZ1):
            continue
        b = np.frombuffer(ch['Blocks'], np.uint8).reshape(16, 16, 128)  # x z y
        d = np.frombuffer(ch['Data'], np.uint8); dd = np.empty(32768, np.uint8); dd[0::2] = d & 15; dd[1::2] = d >> 4
        dd = dd.reshape(16, 16, 128)
        ox, oz = (cx - CX0) * 16, (cz - CZ0) * 16
        B[ox:ox + 16, :, oz:oz + 16] = b.transpose(0, 2, 1); D[ox:ox + 16, :, oz:oz + 16] = dd.transpose(0, 2, 1)
    return B, D


def build(world_dir):
    B, D = load(world_dir)
    nz = np.argwhere(np.isin(B[:, 4:, :], [0, 31, 37, 38, 6], invert=True))
    lo, hi = nz.min(0), nz.max(0)
    x0, x1, z0, z1 = lo[0] - 2, hi[0] + 2, lo[2] - 2, hi[2] + 2
    ytop = hi[1] + 4 + 2
    cxw, czw = (x0 + x1) // 2, (z0 + z1) // 2   # array index of the arena centre
    W = World(x0 - cxw, 0, z0 - czw, x1 - x0 + 1, ytop + 1, z1 - z0 + 1)
    unknown = {}
    for ax in range(x0, x1 + 1):
        for az in range(z0, z1 + 1):
            for y in range(0, ytop + 1):
                bid, dv = int(B[ax, y, az]), int(D[ax, y, az])
                if bid == 0:
                    continue
                s = None
                if bid in SIMPLE:
                    s = SIMPLE[bid]
                elif bid == 9:
                    s = 'water' if dv == 0 else None
                    if dv == 0 and (B[ax, y - 1, az] == 0 or any(B[ax + dx, y, az + dz] in (0, 9) and D[ax + dx, y, az + dz] for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)))):
                        W.kick.append((ax - cxw, y, az - czw))
                elif bid == 35:
                    s = WOOL.get(dv, 'white') + '_wool'
                elif bid == 50:
                    s = 'torch' if dv == 5 else 'wall_torch[facing=%s]' % TORCH.get(dv, 'north')
                elif bid == 53:
                    s = 'oak_stairs[facing=%s,half=%s]' % (STAIR[dv & 3], 'top' if dv & 4 else 'bottom')
                elif bid == 68:
                    s = 'oak_wall_sign[facing=%s]' % SIGN.get(dv, 'north')
                elif bid == 71:
                    if dv & 8:
                        low = int(D[ax, y - 1, az])
                        s = 'iron_door[half=upper,facing=%s,hinge=%s,open=%s]' % (DOOR[low & 3], 'right' if dv & 1 else 'left', 'true' if low & 4 else 'false')
                    else:
                        up = int(D[ax, y + 1, az])
                        s = 'iron_door[half=lower,facing=%s,hinge=%s,open=%s]' % (DOOR[dv & 3], 'right' if up & 1 else 'left', 'true' if dv & 4 else 'false')
                elif bid == 106:
                    s = 'vine[north=%s,south=%s,west=%s,east=%s]' % tuple('true' if dv & m else 'false' for m in (4, 1, 2, 8))
                elif bid in CONNECT:
                    sides = []
                    for name, dx, dz in (('north', 0, -1), ('south', 0, 1), ('west', -1, 0), ('east', 1, 0)):
                        n = int(B[ax + dx, y, az + dz])
                        sides.append('%s=%s' % (name, 'true' if (n == bid or n in SOLID or (bid != 85 and n in CONNECT)) else 'false'))
                    s = '%s[%s]' % (CONNECT[bid], ','.join(sides))
                else:
                    unknown[(bid, dv)] = unknown.get((bid, dv), 0) + 1
                if s:
                    W.set(ax - cxw, y, az - czw, s)
    print('size', W.ids.shape, 'origin', W.x0, W.y0, W.z0, 'old world centre', (CX0 * 16 + cxw, CZ0 * 16 + czw), 'kicks', len(W.kick), 'unknown', unknown)
    return W


if __name__ == '__main__':
    W = build(sys.argv[1])
    if len(sys.argv) > 2:
        bg = np.zeros(W.ids.shape, np.uint16)  # flat dimension underneath: bedrock 0, dirt 1-2, grass 3
        bg[:, 0, :] = W.p('bedrock'); bg[:, 1:3, :] = W.p('dirt'); bg[:, 3, :] = W.p('grass_block')
        print('placed / runs', W.export(sys.argv[2], bg))
