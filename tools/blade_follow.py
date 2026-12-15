"""Bakes a sword's tilt inside the hand into the right arm (ShinobiCraft's format can't turn the held item).

For every frame it finds the right-arm rotation whose sword points where the original arm + in-hand tilt pointed it,
while keeping the hand close to where it was (weight HAND_W). The tilt comes from the clip's "right_item" bone
(BleachCraft rightItem) and/or a virtual extra pitch ramp ("tilt" = [[tick, degrees], ...]), e.g. to make a cleave's
blade follow through all the way down. Output: a clip json with right_arm rotations replaced, right_item removed.

Run: python3 -I tools/blade_follow.py in.json out.json clip=new[:tilt=t0:d0,t1:d1,...] ...
"""
import json
import math
import sys
import os

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "preview"))
import clip_preview as cp  # noqa: E402

HAND_W = 0.25
B0 = tuple(cp.TIP[i] - cp.GRIP[i] for i in range(3))
H0 = cp.GRIP


def norm(v):
    n = math.sqrt(sum(c * c for c in v)) or 1.0
    return tuple(c / n for c in v)


def cost(r, want_blade, want_hand):
    b = norm(cp.rot(r, B0))
    h = cp.rot(r, H0)
    hn = math.sqrt(sum(c * c for c in H0))
    return sum((b[i] - want_blade[i]) ** 2 for i in range(3)) + HAND_W * sum((h[i] - want_hand[i]) ** 2 for i in range(3)) / hn ** 2


def solve(start, want_blade, want_hand):
    """Small Nelder-Mead over the 3 Euler angles."""
    pts = [list(start)] + [[start[j] + (25.0 if j == i else 0.0) for j in range(3)] for i in range(3)]
    f = [cost(p, want_blade, want_hand) for p in pts]
    for _ in range(400):
        order = sorted(range(4), key=lambda k: f[k])
        pts = [pts[k] for k in order]
        f = [f[k] for k in order]
        c = [sum(pts[k][j] for k in range(3)) / 3.0 for j in range(3)]
        xr = [c[j] + (c[j] - pts[3][j]) for j in range(3)]
        fr = cost(xr, want_blade, want_hand)
        if fr < f[0]:
            xe = [c[j] + 2.0 * (c[j] - pts[3][j]) for j in range(3)]
            fe = cost(xe, want_blade, want_hand)
            pts[3], f[3] = (xe, fe) if fe < fr else (xr, fr)
        elif fr < f[2]:
            pts[3], f[3] = xr, fr
        else:
            xc = [c[j] + 0.5 * (pts[3][j] - c[j]) for j in range(3)]
            fc = cost(xc, want_blade, want_hand)
            if fc < f[3]:
                pts[3], f[3] = xc, fc
            else:
                for k in range(1, 4):
                    pts[k] = [pts[0][j] + 0.5 * (pts[k][j] - pts[0][j]) for j in range(3)]
                    f[k] = cost(pts[k], want_blade, want_hand)
        if max(f) - min(f) < 1e-10:
            break
    return pts[0], f[0]


def tilt_at(tilt, t):
    if not tilt:
        return 0.0
    if t <= tilt[0][0]:
        return tilt[0][1]
    for (a, da), (b, db) in zip(tilt, tilt[1:]):
        if t <= b:
            return da + (db - da) * (t - a) / (b - a)
    return tilt[-1][1]


def follow(clip, tilt):
    length = float(clip["animation_length"]) * 20.0
    ticks = [i * 0.5 for i in range(int(length * 2) + 1)]
    rots = {}
    prev = None
    for t in ticks:
        pose = cp.pose_at(clip, t)
        arm = pose.get("right_arm", ((0, 0, 0), (0, 0, 0)))[0]
        item = pose.get("right_item", ((0, 0, 0), (0, 0, 0)))[0]
        extra = tilt_at(tilt, t)
        item_tilted = (item[0] + extra, item[1], item[2])
        want_blade = norm(cp.rot(arm, cp.rot(item_tilted, B0)))
        want_hand = cp.rot(arm, H0)
        r, _ = solve(prev if prev is not None else arm, want_blade, want_hand)
        if prev is not None:
            r = [c + 360.0 * round((p - c) / 360.0) for p, c in zip(prev, r)]
        prev = r
        rots["%.4f" % (t / 20.0)] = {"vector": list(r)}
    out = json.loads(json.dumps(clip))
    out["bones"]["right_arm"] = dict(out["bones"].get("right_arm", {}))
    out["bones"]["right_arm"]["rotation"] = rots
    out["bones"].pop("right_item", None)
    return out


def main():
    data = json.load(open(sys.argv[1]))["animations"]
    result = {}
    for spec in sys.argv[3:]:
        src, _, rest = spec.partition("=")
        name, _, opt = rest.partition(":")
        tilt = []
        if opt.startswith("tilt="):
            tilt = [tuple(float(x) for x in kv.split(":")) for kv in opt[5:].split(",")]
        result[name] = follow(data[src], tilt)
        print(name, "<-", src, "tilt", tilt or "from clip")
    json.dump({"animations": result}, open(sys.argv[2], "w"))


if __name__ == "__main__":
    main()
