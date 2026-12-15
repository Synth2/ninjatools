#!/usr/bin/env python3
"""Converts one block of a decompiled 1.12 ModelBiped constructor into JSON parts for Ninjatools' ImportedModel.
Run: python3 -I tools/modelsrc112.py <model.java> <if-condition text> <texW> <texH> <out.json>
Needed where model112.py can't go: models that pick their geometry with an if, like ItemCursemark's ModelHelmetSnug."""
import json, re, sys

ROOTS = ["field_78116_c", "field_178720_f", "field_78115_e", "field_178723_h", "field_178724_i", "field_178721_j", "field_178722_k"]


def block(src, cond):
    i = src.index(cond)
    i = src.index("{", i)
    depth, j = 0, i
    while True:
        if src[j] == "{":
            depth += 1
        elif src[j] == "}":
            depth -= 1
            if depth == 0:
                return src[i + 1:j]
        j += 1


def num(s):
    return float(s.strip().rstrip("FfDd"))


def main(path, cond, tw, th, out):
    code = block(open(path).read(), cond)
    parts, children = {}, set()
    for st in code.split(";"):
        st = " ".join(st.split())
        if m := re.match(r"this\.(\w+) = new ModelRenderer\(this\)", st):
            parts[m[1]] = {"pivot": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0], "cubes": [], "kids": []}
        elif m := re.match(r"this\.(\w+)\.func_78793_a\((.*)\)", st):
            parts[m[1]]["pivot"] = [num(x) for x in m[2].split(",")]
        elif m := re.match(r"this\.(\w+)\.func_78792_a\(this\.(\w+)\)", st):
            parts[m[1]]["kids"].append(m[2])
            children.add(m[2])
        elif m := re.match(r"this\.setRotationAngle\(this\.(\w+), (.*)\)", st):
            parts[m[1]]["rot"] = [num(x) for x in m[2].split(",")]
        elif m := re.match(r"this\.(\w+)\.field_78804_l\.add\(new ModelBox\(this\.\w+, (.*)\)\)", st):
            a = [x.strip() for x in m[2].split(",")]
            parts[m[1]]["cubes"].append([int(a[0]), int(a[1]), num(a[2]), num(a[3]), num(a[4]), int(a[5]), int(a[6]), int(a[7]),
                                         num(a[8]), a[9] == "true"])
        elif st.startswith("this.") and "ModelRenderer" not in st and st.strip():
            print("skipped:", st[:90])

    def tree(n):
        p = parts[n]
        return {"pivot": p["pivot"], "rot": p["rot"], "cubes": p["cubes"], "children": [tree(k) for k in p["kids"]]}

    extra = [n for n in parts if n not in children and n not in ROOTS]
    print("loose roots:", extra)
    res = {"texW": int(tw), "texH": int(th), "parts": {r: tree(r) for r in ROOTS if r in parts}}
    json.dump(res, open(out, "w"), separators=(",", ":"))
    print(out.split("/")[-1], len(parts), "parts", sum(len(p["cubes"]) for p in parts.values()), "cubes")


if __name__ == "__main__":
    main(*sys.argv[1:6])
