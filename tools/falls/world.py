"""Voxel world buffer + noise helpers shared by the Falls of Truth generator."""
import gzip
import struct
import numpy as np


class World:
    def __init__(self, x0, y0, z0, X, Y, Z):
        self.x0, self.y0, self.z0 = x0, y0, z0
        self.pal = ['minecraft:air']
        self.idx = {'minecraft:air': 0}
        self.ids = np.zeros((X, Y, Z), np.uint16)
        self.kick = []

    def p(self, state):
        if not state.startswith('minecraft:'):
            state = 'minecraft:' + state
        if state not in self.idx:
            self.idx[state] = len(self.pal)
            self.pal.append(state)
        return self.idx[state]

    def inb(self, x, y, z):
        X, Y, Z = self.ids.shape
        return 0 <= x - self.x0 < X and 0 <= y - self.y0 < Y and 0 <= z - self.z0 < Z

    def set(self, x, y, z, state, only_air=False):
        if not self.inb(x, y, z):
            return
        i = (x - self.x0, y - self.y0, z - self.z0)
        if only_air and self.pal[self.ids[i]] != 'minecraft:air':
            return
        self.ids[i] = self.p(state) if isinstance(state, str) else state

    def get(self, x, y, z):
        if not self.inb(x, y, z):
            return 'minecraft:air'
        return self.pal[self.ids[x - self.x0, y - self.y0, z - self.z0]]

    def box(self, x1, y1, z1, x2, y2, z2, state):
        v = self.p(state)
        X, Y, Z = self.ids.shape
        a = [max(min(x1, x2) - self.x0, 0), max(min(y1, y2) - self.y0, 0), max(min(z1, z2) - self.z0, 0)]
        b = [min(max(x1, x2) - self.x0 + 1, X), min(max(y1, y2) - self.y0 + 1, Y), min(max(z1, z2) - self.z0 + 1, Z)]
        self.ids[a[0]:b[0], a[1]:b[1], a[2]:b[2]] = v

    def coords(self):
        X, Y, Z = self.ids.shape
        return (np.arange(X) + self.x0, np.arange(Y) + self.y0, np.arange(Z) + self.z0)

    def export(self, path, bg):
        """Palette + RLE of palette ids (0 = leave the world as it is), x/y/z order (z fastest); then kick positions."""
        ids = self.ids.astype(np.int32) + 1
        ids[self.ids == bg] = 0  # bg: the world's own blocks, same shape
        flat = ids.reshape(-1)
        change = np.flatnonzero(np.diff(flat)) + 1
        starts = np.concatenate([[0], change])
        runs = np.diff(np.concatenate([starts, [len(flat)]]))
        vals = flat[starts]
        out = bytearray()
        out += b'NTS1' + struct.pack('>6i', self.x0, self.y0, self.z0, *self.ids.shape)
        out += struct.pack('>i', len(self.pal))
        for s in self.pal:
            b = s.encode(); out += struct.pack('>H', len(b)) + b
        out += struct.pack('>i', len(runs))

        def varint(v):
            r = bytearray()
            while True:
                if v < 0x80:
                    r.append(v); return r
                r.append((v & 0x7F) | 0x80); v >>= 7
        for r, v in zip(runs.tolist(), vals.tolist()):
            out += varint(r); out += varint(v)
        out += struct.pack('>i', len(self.kick))
        for k in self.kick:
            out += struct.pack('>3i', *k)
        with gzip.open(path, 'wb') as f:
            f.write(bytes(out))
        return int((ids != 0).sum()), len(runs)


def _hash(ix, iy, iz, seed):
    h = (ix.astype(np.int64) * 73856093) ^ (iy.astype(np.int64) * 19349663) ^ (iz.astype(np.int64) * 83492791) ^ (seed * 2654435761)
    h = (h ^ (h >> 13)) * 1274126177
    h = h ^ (h >> 16)
    return (h & 0xFFFF).astype(np.float64) / 32767.5 - 1.0


def vnoise(x, y, z, s, seed):
    x, y, z = np.broadcast_arrays(np.asarray(x, float) / s, np.asarray(y, float) / s, np.asarray(z, float) / s)
    ix, iy, iz = np.floor(x), np.floor(y), np.floor(z)
    fx, fy, fz = x - ix, y - iy, z - iz
    ux, uy, uz = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy), fz * fz * (3 - 2 * fz)
    ix, iy, iz = ix.astype(np.int64), iy.astype(np.int64), iz.astype(np.int64)
    r = 0
    for dx in (0, 1):
        wx = ux if dx else 1 - ux
        for dy in (0, 1):
            wy = uy if dy else 1 - uy
            for dz in (0, 1):
                wz = uz if dz else 1 - uz
                r = r + wx * wy * wz * _hash(ix + dx, iy + dy, iz + dz, seed)
    return r


def fbm(x, y, z, s, seed, oct=3):
    r, a, t = 0, 1.0, 0
    for o in range(oct):
        r = r + a * vnoise(x, y, z, s / 2 ** o, seed + o * 101)
        t += a; a *= 0.5
    return r / t
