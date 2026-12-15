"""GeckoLib / Bedrock .geo.json -> textured quads in player-model pixels (y down, feet at y 24), the same format
tex_render.draw takes ([4 x (x y z u v)] arrays). Box UV and per-face UV, inflate, bone + cube rotations about pivots
(GeckoLib: x negated, rotX/rotY negated, applied Z then Y then X)."""
import json, math
import numpy as np


def _rot(p, pivot, rx, ry, rz):
    p = p - pivot
    for ax, a in (('x', rx), ('y', ry), ('z', rz)):
        if not a:
            continue
        c, s = math.cos(a), math.sin(a)
        x, y, z = p[..., 0].copy(), p[..., 1].copy(), p[..., 2].copy()
        if ax == 'x':
            p[..., 1], p[..., 2] = y * c - z * s, y * s + z * c
        elif ax == 'y':
            p[..., 0], p[..., 2] = x * c + z * s, -x * s + z * c
        else:
            p[..., 0], p[..., 1] = x * c - y * s, x * s + y * c
    return p + pivot


def load(path, tw=None, th=None, skip=()):
    g = json.load(open(path))['minecraft:geometry'][0]
    tw = tw or g['description']['texture_width']; th = th or g['description']['texture_height']
    bones = {b['name']: b for b in g['bones']}
    out = []

    def chain(b):
        c = []
        while b is not None:
            c.append(b)
            b = bones.get(b.get('parent'))
        return c

    for b in g['bones']:
        if any(s in b['name'] for s in skip):
            continue
        for cube in b.get('cubes', []):
            o = np.array(cube['origin'], float); sz = np.array(cube['size'], float); inf = cube.get('inflate', 0.0)
            x0, y0, z0 = -(o[0] + sz[0]) - inf, o[1] - inf, o[2] - inf
            x1, y1, z1 = -o[0] + inf, o[1] + sz[1] + inf, o[2] + sz[2] + inf
            C = {}
            for i, x in enumerate((x0, x1)):
                for j, y in enumerate((y0, y1)):
                    for k, z in enumerate((z0, z1)):
                        C[(i, j, k)] = np.array([x, y, z])
            w, h, d = sz
            uv = cube.get('uv', [0, 0])
            if isinstance(uv, list):
                u, v = uv
                faces = {'north': (u + d, v + d, w, h), 'south': (u + d + w + d, v + d, w, h), 'east': (u, v + d, d, h),
                         'west': (u + d + w, v + d, d, h), 'up': (u + d, v + d, w, -d), 'down': (u + d + w, v, w, d)}
            else:
                faces = {k: (f['uv'][0], f['uv'][1], f['uv_size'][0], f['uv_size'][1]) for k, f in uv.items() if 'uv' in f}
            # corners per face (Java-style after the x flip): north = -z, south = +z, east = -x (GeckoLib flip), west = +x
            corner = {'north': [(1, 1, 0), (0, 1, 0), (0, 0, 0), (1, 0, 0)], 'south': [(0, 1, 1), (1, 1, 1), (1, 0, 1), (0, 0, 1)],
                      'east': [(0, 1, 0), (0, 1, 1), (0, 0, 1), (0, 0, 0)], 'west': [(1, 1, 1), (1, 1, 0), (1, 0, 0), (1, 0, 1)],
                      'up': [(1, 1, 1), (0, 1, 1), (0, 1, 0), (1, 1, 0)], 'down': [(1, 0, 0), (0, 0, 0), (0, 0, 1), (1, 0, 1)]}
            for name, (fu, fv, fw, fh) in faces.items():
                P = np.array([C[c] for c in corner[name]], float)
                if 'rotation' in cube:
                    pv = np.array(cube.get('pivot', [0, 0, 0]), float); pv[0] = -pv[0]
                    r = cube['rotation']
                    P = _rot(P, pv, -math.radians(r[0]), -math.radians(r[1]), math.radians(r[2]))
                for bb in chain(b):
                    if 'rotation' in bb:
                        pv = np.array(bb.get('pivot', [0, 0, 0]), float); pv[0] = -pv[0]
                        r = bb['rotation']
                        P = _rot(P, pv, -math.radians(r[0]), -math.radians(r[1]), math.radians(r[2]))
                UV = np.array([[fu + fw, fv], [fu, fv], [fu, fv + fh], [fu + fw, fv + fh]], float) / [tw, th]
                Q = np.hstack([P * [1, -1, 1] + [0, 24, 0], UV])
                out.append(Q)
    return out
