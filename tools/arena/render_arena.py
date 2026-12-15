"""Arena copy of tools/falls/render.py (grass plain outside the box, alias textures). Tiny voxel ray caster for previewing generated structures with Minecraft block textures.
render(world, cam, look, out, w, h, fov): world has .ids (X,Y,Z) uint16, .pal names, .x0 .y0 .z0 origin."""
import os
import numpy as np
from PIL import Image

TEX = os.environ.get('MCTEX', '/tmp/claude-1000/-home-homer/ea2b9bf0-2b58-4aa0-b02c-4687e5c193bc/scratchpad/temple/tex/assets/minecraft/textures/block/')
FOLIAGE = np.array([0x30, 0xBB, 0x0B]) / 255.0 * 0.75 + 0.1
GRASS = np.array([0x59, 0xC9, 0x3C]) / 255.0 * 0.85
WATER = np.array([0x2F, 0x8F, 0xA9]) / 255.0
BASES = {'brick': 'bricks', 'tile': 'tiles'}


def _load(name):
    p = TEX + name + '.png'
    if not os.path.exists(p):
        return None
    a = np.asarray(Image.open(p).convert('RGBA'), dtype=float)[:16, :16] / 255.0
    return a


def _base(n):
    for suf in ('_stairs', '_slab', '_wall'):
        if n.endswith(suf):
            b = n[:-len(suf)]
            for cand in (b, b + 's', b.replace('brick', 'bricks').replace('tile', 'tiles'), b + '_planks', b + '_block'):
                if os.path.exists(TEX + cand + '.png') or os.path.exists(TEX + cand + '_side.png'):
                    return cand
            return b
    return n


def textures(state):
    """(top, side, bottom, kind) RGBA 16x16 arrays for a block state string."""
    n = state.split('[')[0].replace('minecraft:', '')
    n = {'oak_pressure_plate': 'oak_planks', 'wall_torch': 'torch', 'glass_pane': 'glass', 'oak_wall_sign': 'oak_planks', 'oak_fence': 'oak_planks', 'iron_door': 'iron_block', 'snow_block': 'snow'}.get(n, n)
    if n in ('air', 'light', 'cave_air', 'barrier'):
        return None
    if n == 'water':
        t = np.ones((16, 16, 4)); t[..., :3] = WATER
        return t, t, t, 'water'
    if n == 'grass_block':
        top = _load('grass_block_top'); top[..., :3] *= GRASS
        side = _load('dirt').copy(); ov = _load('grass_block_side_overlay')
        m = ov[..., 3:4]; side[..., :3] = side[..., :3] * (1 - m) + ov[..., :3] * GRASS * m
        return top, side, _load('dirt'), 'solid'
    b = _base(n)
    if b.startswith('smooth_') and not os.path.exists(TEX + b + '.png'):
        b = b[7:] + '_top' if os.path.exists(TEX + b[7:] + '_top.png') else b[7:]
    names = {'top': [b + '_top', b + '_end', b], 'side': [b + '_side', b], 'bottom': [b + '_bottom', b + '_top', b]}
    if 'log' in b or 'stem' in b:
        names['top'] = [b + '_top']
    if n.endswith('froglight'):
        names = {'top': [b + '_top'], 'side': [b + '_side'], 'bottom': [b + '_top']}
    if n in ('tall_grass', 'large_fern', 'sunflower', 'lilac', 'rose_bush', 'peony'):
        half = 'upper' if 'half=upper' in state else 'lower'
        names = {k: [b + '_bottom' if half == 'lower' else b + '_top'] for k in names}
    out = []
    for k in ('top', 'side', 'bottom'):
        t = None
        for c in names[k]:
            t = _load(c)
            if t is not None:
                break
        if t is None:
            t = np.ones((16, 16, 4)); t[..., :3] = (1, 0, 1)
        out.append(t.copy())
    if 'leaves' in n or n in ('vine', 'grass', 'fern', 'tall_grass', 'large_fern', 'lily_pad', 'moss_carpet') and n != 'moss_carpet':
        for t in out:
            t[..., :3] *= FOLIAGE if ('leaves' in n or n == 'vine' or n == 'lily_pad') else GRASS
    kind = 'cut' if (out[1][..., 3] < 0.5).any() else 'solid'
    return out[0], out[1], out[2], kind


def render(world, cam, look, out, w=800, h=450, fov=70, steps=700):
    pal = world.pal
    tex = [textures(s) for s in pal]
    T = np.zeros((len(pal), 3, 16, 16, 4))
    kind = np.zeros(len(pal), int)  # 0 air 1 solid 2 cut 3 water
    for i, t in enumerate(tex):
        if t is None:
            continue
        T[i, 0], T[i, 1], T[i, 2] = t[0], t[1], t[2]
        kind[i] = {'solid': 1, 'cut': 2, 'water': 3}[t[3]]
    ids = world.ids
    X, Y, Z = ids.shape
    grass = pal.index('minecraft:grass_block') if 'minecraft:grass_block' in pal else 0
    water = pal.index('minecraft:water') if 'minecraft:water' in pal else 0
    cam = np.array(cam, float) - (world.x0, world.y0, world.z0)
    look = np.array(look, float) - (world.x0, world.y0, world.z0)
    f = look - cam; f /= np.linalg.norm(f)
    r = np.cross(f, [0, 1, 0]); r /= np.linalg.norm(r)
    u = np.cross(r, f)
    tn = np.tan(np.radians(fov) / 2)
    px, py = np.meshgrid((np.arange(w) + 0.5) / w * 2 - 1, 1 - (np.arange(h) + 0.5) / h * 2)
    d = f + r * (px[..., None] * tn) + u * (py[..., None] * tn * h / w)
    d = d.reshape(-1, 3); d /= np.linalg.norm(d, axis=1, keepdims=True)
    d[np.abs(d) < 1e-9] = 1e-9
    N = len(d)
    o = np.repeat(cam[None], N, 0)
    cell = np.floor(o).astype(int)
    step = np.sign(d).astype(int)
    tmax = ((cell + (step > 0)) - o) / d
    tdel = np.abs(1 / d)
    color = np.zeros((N, 3)); done = np.zeros(N, bool)
    wet = np.zeros(N, bool); wett = np.zeros(N)
    tl = np.zeros(N); ax = np.zeros(N, int)
    act = np.arange(N)
    sky_top, sky_hor = np.array([0.45, 0.62, 0.85]), np.array([0.80, 0.86, 0.90])
    for _ in range(steps):
        if len(act) == 0:
            break
        tm = tmax[act]; a = np.argmin(tm, 1)
        t = tm[np.arange(len(act)), a]
        cell[act, a] += step[act, a]
        tmax[act, a] += tdel[act, a]
        c = cell[act]
        inb = (c[:, 0] >= 0) & (c[:, 0] < X) & (c[:, 1] >= 0) & (c[:, 1] < Y) & (c[:, 2] >= 0) & (c[:, 2] < Z)
        b = np.zeros(len(act), int)
        cc = c[inb]
        b[inb] = ids[cc[:, 0], cc[:, 1], cc[:, 2]]
        wy = c[:, 1] + world.y0
        b[~inb & (wy <= 3)] = grass
        k = kind[b]
        # water: tint once, keep going
        wm = (k == 3) & ~wet[act]
        wet[act[wm]] = True; wett[act[wm]] = t[wm]
        hit = (k == 1) | (k == 2)
        if hit.any():
            hi = np.where(hit)[0]; ai = act[hi]
            p = o[ai] + d[ai] * t[hi, None]
            aa = a[hi]
            face = np.where(aa == 1, np.where(step[ai, 1] > 0, 2, 0), 1)
            uu = np.where(aa == 0, p[:, 2], p[:, 0]); vv = np.where(aa == 1, p[:, 2], p[:, 1])
            ui = (np.floor((uu % 1) * 16).astype(int)) % 16
            vi = 15 - (np.floor((vv % 1) * 16).astype(int)) % 16
            vi = np.where(aa == 1, 15 - vi, vi)
            tx = T[b[hi], face, vi, ui]
            ok = tx[:, 3] > 0.5
            shade = np.where(aa == 1, np.where(face == 0, 1.0, 0.5), np.where(aa == 0, 0.82, 0.68))
            sel = ai[ok]
            color[sel] = tx[ok, :3] * shade[ok, None]
            tl[sel] = t[hi][ok]
            done[sel] = True
        far = (c[:, 1] < -5) | (c[:, 1] > Y + 60) | (t > 600)
        done[act[far]] |= False
        keep = ~done[act] & ~far
        act = act[keep]
    sky = sky_hor + (sky_top - sky_hor) * np.clip(d[:, 1:2] * 2, 0, 1)
    color[~done] = sky[~done]; tl[~done] = 1e9
    fog = np.clip(tl / 380.0, 0, 1)[:, None] ** 1.3
    color = color * (1 - fog) + sky_hor * fog
    wv = wet & (wett < tl)
    deep = np.clip((tl - wett) / 6, 0.45, 0.9)[:, None]
    color[wv] = color[wv] * (1 - deep[wv]) + WATER * deep[wv]
    img = (np.clip(color, 0, 1).reshape(h, w, 3) * 255).astype(np.uint8)
    Image.fromarray(img).save(out)
