"""Obito Ten Tails form textures v2, styled from the user's Form 1 reference (grey-mauve skin with short curved crack
strokes + speckle; dark purple ragged skirt with vertical folds). ShinobiCraft's painted torso/arms/spikes
(madara_jinchuriki.png) recoloured to the reference skin, its empty left arm (texOffs 48,0 mirrored) filled.
usage: python3 -I obito_v2.py <SC textures dir> <out dir>"""
import math, sys
import numpy as np
from PIL import Image

src, out = sys.argv[1:]
rng = np.random.default_rng(5)
SHADOW, MID, LIT = np.array([112, 114, 122]) / 255, np.array([192, 194, 200]) / 255, np.array([236, 237, 241]) / 255   # white-grey (anime/manga), not the fan art lighting


def ramp(L):
    L = np.clip(L, 0, 1)[..., None]
    lo = SHADOW + (MID - SHADOW) * np.clip(L / 0.55, 0, 1)
    return np.where(L < 0.55, lo, MID + (LIT - MID) * np.clip((L - 0.55) / 0.45, 0, 1))


def strokes(t, mask, density, s):
    """Short curved dark crack strokes with a faint light edge, like the reference skin."""
    H, W = t.shape[:2]
    ys, xs = np.nonzero(mask)
    if len(xs) == 0:
        return
    n = int(len(xs) * density)
    for i in rng.choice(len(xs), n, replace=False):
        x, y = float(xs[i]), float(ys[i])
        ang = rng.uniform(0, math.pi); bend = rng.uniform(-0.25, 0.25)
        L = int(rng.uniform(0.6, 1.6) * s)
        for k in range(L):
            xi, yi = int(x), int(y)
            if 0 <= yi < H - 1 and 0 <= xi < W - 1 and mask[yi, xi]:
                t[yi, xi, :3] = t[yi, xi, :3] * 0.35 + SHADOW * 0.25
                t[yi + 1, xi + 1, :3] = np.minimum(t[yi + 1, xi + 1, :3] * 1.12, 1)
            ang += bend; x += math.cos(ang); y += math.sin(ang)


t = np.asarray(Image.open(src + '/madara_jinchuriki.png').convert('RGBA'), float) / 255
s = t.shape[1] // 64
R = lambda x0, y0, x1, y1: (slice(y0 * s, y1 * s), slice(x0 * s, x1 * s))
# fill ShinobiCraft's empty left arm (48,0 mirrored) from its painted right arm (40,16), mirrored back
ra = t[R(40, 16, 56, 32)].copy()
la = t[R(48, 0, 64, 16)]
fill = la[..., 3] < 0.1
la[fill] = ra[:, ::-1][fill]
# any remaining hole on the arms/body: mid skin
for reg in (R(40, 16, 56, 32), R(48, 0, 64, 16), R(16, 16, 40, 32)):
    a = t[reg]; m = a[..., 3] < 0.1
    a[m, :3] = MID; a[m, 3] = 1
# recolour the skin (not the black ink / trousers) to the reference ramp, keep ShinobiCraft's shading
L = t[..., :3].mean(-1)
skin = (t[..., 3] > 0.1) & (L > 0.32)
t[skin, :3] = ramp((L[skin] - 0.32) / 0.68)
speck = rng.normal(0, 0.035, t.shape[:2])
t[skin, :3] = np.clip(t[skin, :3] + speck[skin][:, None], 0, 1)
strokes(t, skin, 0.0016, s)
Image.fromarray((t * 255).astype(np.uint8)).save(out + '/tt_body_v2.png')

# skirt panel texture: dark purple, vertical folds, ragged alpha hem (64 x 256)
W, H = 64, 256
sk = np.zeros((H, W, 4))
base = np.array([46, 24, 66]) / 255; hi = np.array([96, 58, 132]) / 255; lo = np.array([22, 12, 32]) / 255
col = np.zeros(W)
for f in range(7):
    c = rng.uniform(0, W); w = rng.uniform(2, 6); a = rng.uniform(-1, 1)
    col += a * np.exp(-((np.arange(W) - c) / w) ** 2)
col = np.clip(col, -1, 1)
for x in range(W):
    c = base + (hi - base) * max(col[x], 0) + (lo - base) * max(-col[x], 0)
    sk[:, x, :3] = c
sk[..., :3] *= np.linspace(1.05, 0.75, H)[:, None, None]
sk[..., :3] += rng.normal(0, 0.012, (H, W, 1))
sk[..., 3] = 1
hem = H - (rng.uniform(0, 1, W // 4).repeat(4) * 70 + 10)
for x in range(W):
    sk[int(hem[x]):, x, 3] = 0
# a few long ragged tears up from the hem
for _ in range(5):
    x = int(rng.uniform(4, W - 4)); h = int(rng.uniform(40, 110))
    sk[H - h:, x:x + 2, 3] = 0
Image.fromarray((np.clip(sk, 0, 1) * 255).astype(np.uint8)).save(out + '/tt_skirt_v2.png')
print('ok')

# heads: SC's pale Rinne Sharingan head, no closed third eye, recoloured to the same white-grey (not the eye layer)
h = np.asarray(Image.open(src + '/rinnesharinganhelmet.png').convert('RGBA'), float) / 255
s = h.shape[1] // 64
face = h[8 * s:16 * s, 8 * s:16 * s]
face[int(1.6 * s):int(4.3 * s), int(2.7 * s):int(5.3 * s)] = face[int(0.9 * s), int(0.9 * s)]
L = h[..., :3].mean(-1); m = (h[..., 3] > 0.1) & (L > 0.45)
m[:, 32 * s:] = False
m[:8 * s, 24 * s:] = False
k = np.clip((L[m] - 0.45) / 0.55, 0, 1)[:, None]
h[m, :3] = MID + (LIT - MID) * k
Image.fromarray((h * 255).astype(np.uint8)).save(out + '/tt_head_v2.png')
print('heads ok')
