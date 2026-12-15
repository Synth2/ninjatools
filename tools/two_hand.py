"""Two-handed grip: rewrites a clip's left arm so the left hand holds the sword's hilt just below the right hand, every
frame (the right arm and everything else stay as they are). Same maths as tools/preview/clip_preview.py.

Run: python3 -I tools/two_hand.py in.json out.json clip=new ...
"""
import json
import math
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "preview"))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import clip_preview as cp  # noqa: E402
import blade_follow as bf  # noqa: E402  (its Nelder-Mead)

# Left hand in left-arm space (bottom of the arm box, middle), and how far down the hilt it grips (px toward the pommel).
LEFT_HAND = (1.0, 9.5, 0.0)
BELOW = 2.5
# Keep the solution close to the clip's own left arm (degrees^2 weight), so it doesn't twist oddly.
STAY = 0.00002
# Shoulder shift allowed (px) and its cost: a two-handed overhead grip pulls the left shoulder in a little.
MAX_SHIFT = 3.0
SHIFT_W = 0.02


def whole(pose, p):
    brot, bpos = pose.get("body", ((0, 0, 0), (0, 0, 0)))
    q = cp.rot(brot, tuple(p[i] - cp.BODY_PIVOT[i] for i in range(3)))
    return tuple(q[i] + cp.BODY_PIVOT[i] + (bpos[0], -bpos[1], bpos[2])[i] for i in range(3))


def place(pose, part, local, rot=None):
    pivot = cp.PARTS[part][0]
    r, pos = pose.get(part, ((0, 0, 0), (0, 0, 0)))
    r = rot if rot is not None else r
    off = (pos[0], -pos[1], pos[2])
    q = cp.rot(r, local)
    return whole(pose, tuple(q[i] + pivot[i] + off[i] for i in range(3)))


def grip_target(pose):
    back = bf.norm(tuple(cp.GRIP[i] - cp.TIP[i] for i in range(3)))
    local = tuple(cp.GRIP[i] + back[i] * BELOW for i in range(3))
    return place(pose, "right_arm", local)


def solve_left(pose, start):
    """Left arm rotation (3) + a small shoulder shift (3, px, json y up) putting the left hand on the hilt."""
    target = grip_target(pose)
    orig = pose.get("left_arm", ((0, 0, 0), (0, 0, 0)))
    base_off = orig[1]

    def hand(v):
        q = dict(pose)
        q["left_arm"] = (tuple(v[:3]), tuple(base_off[i] + v[3 + i] for i in range(3)))
        return place(q, "left_arm", LEFT_HAND)

    def cost(v):
        h = hand(v)
        shift = sum(c * c for c in v[3:])
        return (sum((h[i] - target[i]) ** 2 for i in range(3)) + STAY * sum((v[i] - orig[0][i]) ** 2 for i in range(3))
                + SHIFT_W * shift + (10.0 * (math.sqrt(shift) - MAX_SHIFT) ** 2 if shift > MAX_SHIFT ** 2 else 0.0))

    n = 6
    x0 = list(start) + [0.0, 0.0, 0.0]
    pts = [x0] + [[x0[j] + ((30.0 if j < 3 else 1.5) if j == i else 0.0) for j in range(n)] for i in range(n)]
    f = [cost(p) for p in pts]
    for _ in range(3000):
        order = sorted(range(n + 1), key=lambda k: f[k])
        pts = [pts[k] for k in order]
        f = [f[k] for k in order]
        c = [sum(pts[k][j] for k in range(n)) / n for j in range(n)]
        xr = [c[j] + (c[j] - pts[n][j]) for j in range(n)]
        fr = cost(xr)
        if fr < f[0]:
            xe = [c[j] + 2.0 * (c[j] - pts[n][j]) for j in range(n)]
            fe = cost(xe)
            pts[n], f[n] = (xe, fe) if fe < fr else (xr, fr)
        elif fr < f[n - 1]:
            pts[n], f[n] = xr, fr
        else:
            xc = [c[j] + 0.5 * (pts[n][j] - c[j]) for j in range(n)]
            fc = cost(xc)
            if fc < f[n]:
                pts[n], f[n] = xc, fc
            else:
                for k in range(1, n + 1):
                    pts[k] = [pts[0][j] + 0.5 * (pts[k][j] - pts[0][j]) for j in range(n)]
                    f[k] = cost(pts[k])
        if max(f) - min(f) < 1e-10:
            break
    best = pts[0]
    return best[:3], [base_off[i] + best[3 + i] for i in range(3)], math.dist(hand(best), target)


def two_hand(clip):
    length = float(clip["animation_length"]) * 20.0
    ticks = [i * 0.5 for i in range(int(length * 2) + 1)]
    rots = {}
    poss = {}
    prev = None
    worst = 0.0
    for t in ticks:
        pose = cp.pose_at(clip, t)
        start = prev if prev is not None else list(pose.get("left_arm", ((0, 0, 0), (0, 0, 0)))[0])
        r, off, gap = solve_left(pose, start)
        if prev is not None:
            r = [c + 360.0 * round((p - c) / 360.0) for p, c in zip(prev, r)]
        prev = r
        worst = max(worst, gap)
        rots["%.4f" % (t / 20.0)] = {"vector": list(r)}
        poss["%.4f" % (t / 20.0)] = {"vector": list(off)}
    out = json.loads(json.dumps(clip))
    left = dict(out["bones"].get("left_arm", {}))
    left["rotation"] = rots
    left["position"] = poss
    out["bones"]["left_arm"] = left
    return out, worst


def main():
    data = json.load(open(sys.argv[1]))["animations"]
    result = {}
    for spec in sys.argv[3:]:
        src, _, name = spec.partition("=")
        result[name], worst = two_hand(data[src])
        print("%s <- %s: left hand at most %.1f px from the hilt" % (name, src, worst))
    json.dump({"animations": result}, open(sys.argv[2], "w"))


if __name__ == "__main__":
    main()
