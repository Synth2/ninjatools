"""Textured renderer for ModelDump quads (model, part path, 4 x (x y z u v), player-model pixels, y down).
draw(layers, yaw, pitch, scale, size) -> PIL image; layers = [(quads, texture RGBA ndarray or (r,g,b) colour, alpha)]
plus extra 'spheres' = [(x,y,z,r,(r,g,b))]. Orthographic, flat shading by face normal, nearest texel, alpha test 0.1."""
import math
import numpy as np
from PIL import Image


def load_quads(path):
    out = []
    for line in open(path):
        p = line.split()
        if len(p) != 22:
            continue
        v = np.array(list(map(float, p[2:]))).reshape(4, 5)
        out.append((p[0], p[1], v))
    return out


def pick(quads, model, test=lambda path: True):
    return [q[2] for q in quads if q[0] == model and test(q[1])]


def draw(layers, yaw, pitch=12, scale=9, size=(330, 420), spheres=(), centre=(0, 12, 0), bg=(46, 46, 52)):
    W, H = size
    img = np.zeros((H, W, 3)); img[:] = np.array(bg) / 255.0
    zb = np.full((H, W), np.inf)
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
    light = np.array([0.35, -0.8, -0.5]); light /= np.linalg.norm(light)

    def proj(P):
        x, y, z = P[..., 0] - centre[0], P[..., 1] - centre[1], P[..., 2] - centre[2]
        x1 = x * cy - z * sy; z1 = x * sy + z * cy           # yaw about y
        y2 = y * cp - z1 * sp; z2 = y * sp + z1 * cp          # pitch (camera above looks down)
        return np.stack([W / 2 + x1 * scale, H / 2 + y2 * scale, z2], -1)

    def tri(a, b, c, uva, uvb, uvc, tex, shade, alpha):
        xs = [a[0], b[0], c[0]]; ys = [a[1], b[1], c[1]]
        x0, x1 = max(int(min(xs)), 0), min(int(max(xs)) + 1, W - 1)
        y0, y1 = max(int(min(ys)), 0), min(int(max(ys)) + 1, H - 1)
        if x0 > x1 or y0 > y1:
            return
        den = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
        if abs(den) < 1e-9:
            return
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        l1 = ((b[1] - c[1]) * (gx - c[0]) + (c[0] - b[0]) * (gy - c[1])) / den
        l2 = ((c[1] - a[1]) * (gx - c[0]) + (a[0] - c[0]) * (gy - c[1])) / den
        l3 = 1 - l1 - l2
        m = (l1 >= -1e-4) & (l2 >= -1e-4) & (l3 >= -1e-4)
        if not m.any():
            return
        z = l1 * a[2] + l2 * b[2] + l3 * c[2]
        if isinstance(tex, np.ndarray):
            u = l1 * uva[0] + l2 * uvb[0] + l3 * uvc[0]
            v = l1 * uva[1] + l2 * uvb[1] + l3 * uvc[1]
            th, tw = tex.shape[:2]
            ti = np.clip((v * th).astype(int), 0, th - 1); tj = np.clip((u * tw).astype(int), 0, tw - 1)
            col = tex[ti, tj]
            m &= col[..., 3] > 0.1
            rgb = col[..., :3]
        else:
            rgb = np.broadcast_to(np.array(tex, float) / 255.0, z.shape + (3,))
        sub = zb[y0:y1 + 1, x0:x1 + 1]
        m &= z < sub
        if not m.any():
            return
        tgt = img[y0:y1 + 1, x0:x1 + 1]
        tgt[m] = tgt[m] * (1 - alpha) + rgb[m] * shade * alpha
        if alpha > 0.6:
            sub[m] = z[m]

    for quads, tex, alpha in layers:
        for q in quads:
            P = proj(q[:, :3]); uv = q[:, 3:]
            n = np.cross(q[1, :3] - q[0, :3], q[2, :3] - q[0, :3])
            if np.linalg.norm(n) < 1e-9:
                n = np.cross(q[2, :3] - q[0, :3], q[3, :3] - q[0, :3])
            if np.linalg.norm(n) < 1e-9:
                continue
            n = n / np.linalg.norm(n)
            shade = 0.55 + 0.45 * abs(float(n @ light))
            tri(P[0], P[1], P[2], uv[0], uv[1], uv[2], tex, shade, alpha)
            tri(P[0], P[2], P[3], uv[0], uv[2], uv[3], tex, shade, alpha)
    for (x, y, z, r, colr) in spheres:
        c = proj(np.array([x, y, z], float)); R = r * scale
        x0, x1 = max(int(c[0] - R), 0), min(int(c[0] + R) + 1, W - 1)
        y0, y1 = max(int(c[1] - R), 0), min(int(c[1] + R) + 1, H - 1)
        if x0 > x1 or y0 > y1:
            continue
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        dx, dy = (gx - c[0]) / R, (gy - c[1]) / R
        d2 = dx * dx + dy * dy
        m = d2 <= 1
        dz = np.sqrt(np.clip(1 - d2, 0, 1))
        z = c[2] - dz * r
        sub = zb[y0:y1 + 1, x0:x1 + 1]
        m &= z < sub
        nrm = np.stack([dx, dy, -dz], -1)
        sh = np.clip(nrm @ light, 0, 1) * 0.6 + 0.25
        spec = np.clip(nrm @ light, 0, 1) ** 24 * 0.6
        tgt = img[y0:y1 + 1, x0:x1 + 1]
        rgb = np.array(colr, float)[None, None] / 255.0 * sh[..., None] + spec[..., None]
        tgt[m] = rgb[m]; sub[m] = z[m]
    return Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8))
