"""Renders PlayerAnimator clips (GeckoLib-format json, e.g. Bleach Awaken's player_animation files) on a blocky player
holding a sword, as the game would play them, to pick sword animations before building.

Conventions (checked in PlayerAnimator 1.0.2 GeckoLibSerializer + vanilla ItemInHandLayer):
- limbs/head/torso: rotation = ModelPart degrees as-is (Z*Y*X); position px added, json y up -> model y down
- "body" = the whole player: rotation as-is in model space around a pivot 0.7 blocks above the feet, position px
- catmullrom keys ease in-out-sine; other keys linear; before the first key a part sits at its default
- the held sword is the vanilla third-person handheld transform

Run: python3 -I tools/preview/clip_preview.py <file.json> <clip[,clip...]|all> out.png [frames]
"""
import json
import math
import sys

from PIL import Image, ImageDraw

PARTS = {
    "head": ((0, 0, 0), (-4, -8, -4), (8, 8, 8), (235, 190, 150)),
    "torso": ((0, 0, 0), (-4, 0, -2), (8, 12, 4), (60, 90, 200)),
    "right_arm": ((-5, 2, 0), (-3, -2, -2), (4, 12, 4), (220, 80, 60)),
    "left_arm": ((5, 2, 0), (-1, -2, -2), (4, 12, 4), (60, 180, 80)),
    "right_leg": ((-1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (150, 60, 50)),
    "left_leg": ((1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (40, 120, 60)),
}
FACES = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
BODY_PIVOT = (0, 24 - 11.2, 0)
# Sword in right-arm space (px, arm hanging: y down, -z forward): from the vanilla handheld transform.
GRIP = (-1.0, 8.04, 2.29)
TIP = (-1.0, 10.96, -14.29)


def rx(a, p):
    a = math.radians(a)
    x, y, z = p
    return x, y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)


def ry(a, p):
    a = math.radians(a)
    x, y, z = p
    return x * math.cos(a) + z * math.sin(a), y, -x * math.sin(a) + z * math.cos(a)


def rz(a, p):
    a = math.radians(a)
    x, y, z = p
    return x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a), z


def rot(r, p):
    return rz(r[2], ry(r[1], rx(r[0], p)))


def add(a, b):
    return tuple(i + j for i, j in zip(a, b))


def channel(node):
    """[(tick, vec, ease)] from a rotation/position node."""
    if node is None:
        return []
    if isinstance(node, list):
        return [(0.0, node, "linear")]
    if "vector" in node and isinstance(node["vector"], list):
        return [(0.0, node["vector"], "linear")]
    keys = []
    for t, v in node.items():
        if t == "easing":
            continue
        tick = float(t) * 20.0
        if isinstance(v, list):
            keys.append((tick, v, "step"))
            continue
        ease = "sine" if v.get("lerp_mode") == "catmullrom" else v.get("easing", "linear")
        for k in ("pre", "vector", "post"):
            if k in v:
                vec = v[k] if isinstance(v[k], list) else v[k]["vector"]
                keys.append((tick, vec, ease))
    keys.sort(key=lambda k: k[0])
    return keys


def sample(keys, tick):
    if not keys:
        return (0.0, 0.0, 0.0)
    prev = (0.0, [0.0, 0.0, 0.0], "linear")
    for k in keys:
        if k[0] > tick:
            span = k[0] - prev[0]
            f = 1.0 if span <= 0 else (tick - prev[0]) / span
            if k[2] in ("sine", "easeInOutSine"):
                f = -(math.cos(math.pi * f) - 1) / 2
            elif k[2] == "easeInSine":
                f = 1 - math.cos(f * math.pi / 2)
            elif k[2] == "easeOutSine":
                f = math.sin(f * math.pi / 2)
            elif k[2] == "step":
                f = 0.0
            return tuple(float(a) + (float(b) - float(a)) * f for a, b in zip(prev[1], k[1]))
        prev = k
    return tuple(float(v) for v in prev[1])


def pose_at(clip, tick):
    out = {}
    for bone, node in clip.get("bones", {}).items():
        out[bone] = (sample(channel(node.get("rotation")), tick), sample(channel(node.get("position")), tick))
    return out


def world(pose):
    """Polygons (points in model space) + the sword segment."""
    brot, bpos = pose.get("body", ((0, 0, 0), (0, 0, 0)))
    boff = (bpos[0], -bpos[1], bpos[2])

    def whole(p):
        q = rot(brot, (p[0] - BODY_PIVOT[0], p[1] - BODY_PIVOT[1], p[2] - BODY_PIVOT[2]))
        return add(add(q, BODY_PIVOT), boff)

    faces = []
    sword = None
    for part, (pivot, mn, size, col) in PARTS.items():
        r, pos = pose.get(part, ((0, 0, 0), (0, 0, 0)))
        off = (pos[0], -pos[1], pos[2])

        def place(c):
            return whole(add(add(rot(r, c), pivot), off))

        pts = [place((mn[0] + size[0] * i, mn[1] + size[1] * j, mn[2] + size[2] * k))
               for i in (0, 1) for j in (0, 1) for k in (0, 1)]
        for fi, f in enumerate(FACES):
            c = col
            if fi == 4 and part in ("head", "torso"):
                c = tuple(int(v * 0.55) for v in col)
            faces.append(([pts[i] for i in f], c))
        if part == "right_arm":
            ir = pose.get("right_item", ((0, 0, 0), (0, 0, 0)))[0]
            tip = cp_tip = add(GRIP, rot(ir, tuple(TIP[i] - GRIP[i] for i in range(3))))
            sword = (place(GRIP), place(tip))
    return faces, sword


def view(faces, sword, yaw, pitch, trail, size=200, scale=4.2):
    img = Image.new("RGB", (size, size), (235, 235, 240))
    d = ImageDraw.Draw(img)
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def proj(p):
        x, y, z = p
        x, z = x * cy - z * sy, x * sy + z * cy
        y, z = y * cp + z * sp, -y * sp + z * cp
        return size / 2 + x * scale, size * 0.36 + y * scale, z

    # ground
    g = [proj((-30, 24, -30)), proj((30, 24, -30)), proj((30, 24, 30)), proj((-30, 24, 30))]
    d.polygon([(p[0], p[1]) for p in g], fill=(205, 210, 200))
    for a, b in trail:
        pa, pb = proj(a), proj(b)
        d.line([(pa[0], pa[1]), (pb[0], pb[1])], fill=(190, 200, 235), width=1)
    polys = []
    for pts, col in faces:
        pp = [proj(p) for p in pts]
        polys.append((sum(p[2] for p in pp) / 4, pp, col, False))
    if sword:
        a, b = proj(sword[0]), proj(sword[1])
        polys.append(((a[2] + b[2]) / 2, (a, b), (30, 30, 30), True))
    polys.sort(key=lambda t: -t[0])
    for _, pp, col, line in polys:
        if line:
            d.line([(pp[0][0], pp[0][1]), (pp[1][0], pp[1][1])], fill=(250, 250, 255), width=4)
            d.line([(pp[0][0], pp[0][1]), (pp[1][0], pp[1][1])], fill=col, width=2)
        else:
            d.polygon([(p[0], p[1]) for p in pp], fill=col, outline=(20, 20, 20))
    return img


# Player camera: third person behind (yaw 180 = seeing the back) a little above; plus a side view.
VIEWS = [(180, 18, "your camera"), (90, 5, "side")]


def main():
    path, names, out = sys.argv[1], sys.argv[2], sys.argv[3]
    frames = int(sys.argv[4]) if len(sys.argv) > 4 else 7
    data = json.load(open(path))["animations"]
    names = list(data) if names == "all" else names.split(",")
    W = 200
    rows = [(n, v) for n in names for v in VIEWS]
    sheet = Image.new("RGB", (W * frames, (W + 16) * len(rows)), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    for ri, (n, (yaw, pitch, label)) in enumerate(rows):
        clip = data[n]
        length = float(clip.get("animation_length", 1.0)) * 20.0
        trail = []
        last = None
        step = max(1.0, length / (frames - 1))
        for fi in range(frames):
            tick = min(length, fi * step)
            faces, sword = world(pose_at(clip, tick))
            # sword path so far (sub-sampled) as a faint trail
            steps = 6
            t0 = min(length, max(0, fi - 1) * step)
            for s in range(steps + 1):
                tt = t0 + (tick - t0) * s / steps
                _, sw = world(pose_at(clip, tt))
                if last is not None:
                    trail.append((last, sw[1]))
                last = sw[1]
            img = view(faces, sword, yaw, pitch, trail)
            sheet.paste(img, (fi * W, ri * (W + 16) + 16))
            d.text((fi * W + 4, ri * (W + 16) + 2), "%s  %s  t%.0f" % (n, label, tick), fill=(0, 0, 0))
        last = None
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
