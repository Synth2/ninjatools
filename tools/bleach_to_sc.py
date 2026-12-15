"""Converts PlayerAnimator clips (GeckoLib json, e.g. Bleach Awaken's player_animation files) into ShinobiCraft taijutsu
clips in res/assets/ninjatools/taijutsu/ninjatoolsAnimations.java (+ .properties).

Exact bake, one LINEAR key per tick: PlayerAnimator's whole-player "body" bone (which ShinobiCraft's format doesn't
have) is folded into every part: pivot' = Rb(pivot + offset - P) + P + boff, rotation' = Rb * Rpart (Z*Y*X Euler).
Sampling = tools/preview/clip_preview.py (the same maths the previews show). Head rotation is left out like every
other clip of ours (the head keeps looking where you look).
ShinobiCraft semantics (CustomAnimations$Resources): degreeVec = ModelPart degrees; posVec = pivot offset, y up;
names starting kenjutsu_ get the sword style (SC's sword trail); missing parts are held at 0; legs walk unless
walkingRight/Left=false.

Run: python3 -I tools/bleach_to_sc.py <file.json> <clip>=<our_name>[:full][@start] ...
  (":full" = legs follow the clip; "@5" = skip the first 5 ticks, the wind-up)
BleachCraft clips: tools/ref/bleachcraft_katana_mapped.json (bone names mapped, rightItem dropped: SC can't turn
the held item).
"""
import json
import math
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "preview"))
import clip_preview as cp  # noqa: E402

OUT = os.path.join(os.path.dirname(HERE), "res", "assets", "ninjatools", "taijutsu", "ninjatoolsAnimations.java")
SC = {"torso": "bipedBody", "right_arm": "bipedRightArm", "left_arm": "bipedLeftArm", "right_leg": "bipedRightLeg",
      "left_leg": "bipedLeftLeg", "head": "bipedHead"}


def matrix(r):
    """3x3 of rot(r) (columns = images of the unit axes)."""
    cols = [cp.rot(r, e) for e in ((1, 0, 0), (0, 1, 0), (0, 0, 1))]
    return [[cols[c][row] for c in range(3)] for row in range(3)]


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def euler(m):
    """M = Rz(c) Ry(b) Rx(a) -> (a, b, c) degrees."""
    b = math.asin(max(-1.0, min(1.0, -m[2][0])))
    if abs(m[2][0]) < 0.99999:
        a = math.atan2(m[2][1], m[2][2])
        c = math.atan2(m[1][0], m[0][0])
    else:  # gimbal: put it all in x
        a = math.atan2(-m[1][2], m[1][1])
        c = 0.0
    return tuple(math.degrees(v) for v in (a, b, c))


def bake(pose):
    brot, bpos = pose.get("body", ((0, 0, 0), (0, 0, 0)))
    rb = matrix(brot)
    boff = (bpos[0], -bpos[1], bpos[2])
    out = {}
    for part, sc in SC.items():
        pivot = cp.PARTS[part][0]
        r, pos = pose.get(part, ((0, 0, 0), (0, 0, 0)))
        off = (pos[0], -pos[1], pos[2])
        rel = tuple(pivot[i] + off[i] - cp.BODY_PIVOT[i] for i in range(3))
        new_pivot = cp.add(cp.add(cp.rot(brot, rel), cp.BODY_PIVOT), boff)
        o = tuple(new_pivot[i] - pivot[i] for i in range(3))
        out[sc] = (euler(mul(rb, matrix(r))), (o[0], -o[1], o[2]))
    return out


def unwrap(prev, cur):
    return tuple(c + 360.0 * round((p - c) / 360.0) for p, c in zip(prev, cur))


def fmt(v):
    s = ("%.3f" % v).rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    return (s + ".0F") if "." not in s else s + "F"


def convert(clip, name, start=0.0):
    """start: skip the clip's first `start` ticks (its wind-up), so the cut comes right after the click."""
    full = float(clip.get("animation_length", 1.0)) * 20.0
    length = full - start
    ticks = [float(t) for t in range(int(math.floor(length)) + 1)]
    if length - ticks[-1] > 1e-3:
        ticks.append(length)
    frames = [bake(cp.pose_at(clip, t + start)) for t in ticks]
    for part in SC.values():
        for i in range(1, len(frames)):
            r, p = frames[i][part]
            frames[i][part] = (unwrap(frames[i - 1][part][0], r), p)
    lines = ["\tpublic static final AnimationDefinition %s = AnimationDefinition.Builder.withLength(%s)" % (name, fmt(length / 20.0))]
    for part in SC.values():
        for target, idx, fn in (("ROTATION", 0, "degreeVec"), ("POSITION", 1, "posVec")):
            if part == "bipedHead" and target == "ROTATION":
                continue
            keys = ["\t\t\tnew Keyframe(%s, KeyframeAnimations.%s(%s), AnimationChannel.Interpolations.LINEAR)"
                    % (fmt(t / 20.0), fn, ", ".join(fmt(c) for c in f[part][idx])) for t, f in zip(ticks, frames)]
            lines.append("\t\t.addAnimation(\"%s\", new AnimationChannel(AnimationChannel.Targets.%s, \n%s\n\t\t))"
                         % (part, target, ",\n".join(keys)))
    lines.append("\t\t.build();")
    return "\n".join(lines), ticks, frames


def check(clip, ticks, frames, start=0.0):
    """Largest vertex gap (px) between the original (incl. head turn left out) and the baked pose, at each tick."""
    worst = 0.0
    inv = {v: k for k, v in SC.items()}
    for t, f in zip(ticks, frames):
        orig = cp.pose_at(clip, t + start)
        baked = {inv[p]: (r, (pos[0], pos[1], pos[2])) for p, (r, pos) in f.items()}
        a, sa = cp.world(orig)
        b, sb = cp.world(baked)
        for (pa, _), (pb, _), part in zip(a, b, [p for p in cp.PARTS for _ in range(6)]):
            if part == "head":
                continue
            for x, y in zip(pa, pb):
                worst = max(worst, math.dist(x, y))
        worst = max(worst, math.dist(sa[1], sb[1]))
    return worst


def main():
    data = json.load(open(sys.argv[1]))["animations"]
    src = open(OUT).read()
    for spec in sys.argv[2:]:
        clip_name, rest = spec.split("=")
        rest, _, start = rest.partition("@")
        start = float(start) if start else 0.0
        name, _, full = rest.partition(":")
        text, ticks, frames = convert(data[clip_name], name, start)
        err = check(data[clip_name], ticks, frames, start)
        pat = re.compile(r"\tpublic static final AnimationDefinition %s = .*?\.build\(\);" % re.escape(name), re.S)
        if pat.search(src):
            src = pat.sub(lambda m: text, src)
        else:
            src = src.rstrip().rstrip("}").rstrip() + "\n\n" + text + "\n}\n"
        props = os.path.join(os.path.dirname(OUT), name + ".properties")
        if full == "full":
            with open(props, "w") as f:
                f.write("walkingRight=false\nwalkingLeft=false\n")
        elif os.path.exists(props):
            os.remove(props)
        print("%s <- %s: %d keys, max bake error %.4f px%s" % (name, clip_name, len(ticks), err, " (legs from clip)" if full else ""))
    with open(OUT, "w") as f:
        f.write(src)


if __name__ == "__main__":
    main()
