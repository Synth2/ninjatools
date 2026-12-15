"""Ten Tails host forms textures from ShinobiCraft's own (madara_jinchuriki.png, rinnesharinganhelmet.png), as in the
preview the user OK'd (tools/preview/ten_tails_forms.py v3, 2026-11-16). usage: python3 -I textures.py <SC textures dir> <out dir>"""
import math, sys
import numpy as np
from PIL import Image

src, out = sys.argv[1:]
T = lambda f: np.asarray(Image.open(src + '/' + f).convert('RGBA'), float) / 255
save = lambda a, f: Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8)).save(out + '/' + f)


def cracks(tex, seed, count, colour=0.12, region=None):
    t = tex.copy(); H, W = t.shape[:2]; s = W // 64
    x0, y0, x1, y1 = region or (0, 0, 64, 64)
    rng = np.random.default_rng(seed)
    w = max(s // 8, 1)
    for _ in range(count):
        x, y = rng.uniform(x0, x1) * s, rng.uniform(y0, y1) * s
        ang = rng.uniform(0, math.pi)
        for _ in range(int(rng.uniform(1.0, 2.5) * s)):
            xi, yi = int(x), int(y)
            if 0 <= yi < H and 0 <= xi < W and t[yi, xi, 3] > 0.1:
                t[yi:yi + w, xi:xi + w, :3] = t[yi:yi + w, xi:xi + w, :3] * 0.3 + colour * 0.7
            ang += rng.uniform(-0.5, 0.5); x += math.cos(ang); y += math.sin(ang)
    return t


# body: SC's bare torso with cracks (stages 1-2); stage 3 uses SC's own texture
save(cracks(T('madara_jinchuriki.png'), 12, 260, region=(16, 16, 56, 32)), 'tt_body.png')

# pale cracked skin over a player's arms, body and legs (64x64 skin layout, 4x); head, hat and the overlay areas empty
S = 4
skin = np.zeros((64 * S, 64 * S, 4))
for (x0, y0, x1, y1) in ((16, 16, 40, 32), (40, 16, 56, 32), (32, 48, 48, 64), (0, 16, 16, 32), (16, 48, 32, 64)):
    skin[y0 * S:y1 * S, x0 * S:x1 * S, :3] = (0.80, 0.80, 0.82); skin[y0 * S:y1 * S, x0 * S:x1 * S, 3] = 1
save(cracks(skin, 11, 160), 'tt_skin.png')

# heads: SC's pale Rinne Sharingan head without the closed third eye (stage 1), plus lines on the face (stage 2)
h = T('rinnesharinganhelmet.png'); s = h.shape[1] // 64
face = h[8 * s:16 * s, 8 * s:16 * s]
skin_c = face[int(0.9 * s), int(0.9 * s)].copy()
face[int(1.6 * s):int(4.3 * s), int(2.7 * s):int(5.3 * s)] = skin_c
save(h, 'tt_head1.png')
save(cracks(h, 13, 12, region=(8, 9, 16, 16)), 'tt_head2.png')

# skirt strip: vertical streaks, white (tinted per stage by vertex colour)
rng = np.random.default_rng(3)
sk = np.ones((64, 16, 4))
for x in range(16):
    sk[:, x, :3] *= 0.75 + 0.25 * rng.random()
sk[:, :, :3] *= np.linspace(1.0, 0.7, 64)[:, None, None]
save(sk, 'tt_skirt.png')
save(np.ones((4, 4, 4)), 'tt_white.png')
print('ok')
