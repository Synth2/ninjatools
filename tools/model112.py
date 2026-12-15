"""Converts a 1.12 MCreator/Blockbench ModelBiped (compiled) into JSON parts for Ninjatools' ImportedModel.

Reads `javap -p -c` of the model class, runs its constructor symbolically (ModelRenderer parts, setRotationPoint,
setRotationAngle, addChild, ModelBox cubes) and writes {"texW", "texH", "parts": {name: part}} for the root parts
named on the command line. A part: {"pivot", "rot", "cubes": [[u, v, x, y, z, w, h, d, grow, mirror]], "children"}.

Run: python3 -I tools/model112.py <javap.txt> <out.json> Head Body RightArm LeftArm
"""
import json
import re
import sys


def arg_count(desc):
    """Number of arguments in a JVM method descriptor like (FFLjava/lang/Object;[I)V."""
    args = desc[1:desc.index(")")]
    n, i = 0, 0
    while i < len(args):
        while args[i] == "[":
            i += 1
        i = args.index(";", i) + 1 if args[i] == "L" else i + 1
        n += 1
    return n


def main(src, out, roots):
    lines = open(src).read().split("\n")
    start = next(i for i, l in enumerate(lines) if re.search(r"\$Model\w+\(", l) and "public" in l)
    parts, fields, stack, tex = {}, {}, [], {}
    for line in lines[start + 2:]:
        m = re.match(r"\s*\d+: (\w+)\s*(.*)", line)
        if not m:
            if line.strip() == "":
                break
            continue
        op, rest = m.groups()
        comment = rest.split("//", 1)[1].strip() if "//" in rest else ""
        if op in ("aload_0", "aload_1"):
            stack.append(("this",))
        elif op == "dup":
            stack.append(stack[-1])
        elif op == "pop":
            stack.pop()
        elif op == "new":
            stack.append(("new", comment.split()[-1]))
        elif op.startswith("iconst_"):
            stack.append(-1 if op.endswith("m1") else int(op[7:]))
        elif op.startswith("fconst_"):
            stack.append(float(op[7:]))
        elif op in ("bipush", "sipush"):
            stack.append(int(rest.split()[0]))
        elif op in ("ldc", "ldc_w"):
            v = comment.split()[-1]
            stack.append(float(v.rstrip("f")) if comment.startswith("float") else int(v))
        elif op == "getfield":
            obj = stack.pop()
            name = comment.split()[1].split(":")[0].split(".")[-1]
            if name == "field_78804_l":
                stack.append(("cubes", obj))
            elif obj == ("this",):
                stack.append(fields.get(name, ("field", name)))
            else:
                raise SystemExit("getfield %s on %s" % (name, obj))
        elif op == "putfield":
            val, obj = stack.pop(), stack.pop()
            name = comment.split()[1].split(":")[0].split(".")[-1]
            if name in ("field_78090_t", "field_78089_u"):
                tex[name] = val
            elif name in ("field_78809_i",):
                parts[obj[1]]["mirror"] = bool(val)
            elif name in ("field_78795_f", "field_78796_g", "field_78808_h"):
                parts[obj[1]]["rot"]["field_78795_f field_78796_g field_78808_h".split().index(name)] = val
            elif obj == ("this",):
                if isinstance(val, tuple) and val[0] == "part":
                    parts[val[1]]["name"] = name
                fields[name] = val
        elif op == "invokespecial" and '"<init>":()V' in comment and stack and stack[-1] == ("this",):
            # The superclass constructor (ModelBiped, ModelBase, or another model whose parts get replaced here).
            stack.pop()
        elif op == "invokespecial" and "$HeadWithExtra.\"<init>\"" in comment:
            # Baryon Expansion's head that also draws an `extra` part from the head's own pivot, unturned.
            extra = stack.pop()
            stack.pop()
            stack.pop()
            stack.pop()
            stack.pop()
            parts[extra[1]]["pivot"], parts[extra[1]]["rot"], parts[extra[1]]["zeroed"] = [0, 0, 0], [0.0, 0.0, 0.0], True
            pid = len(parts)
            parts[pid] = {"pivot": [0, 0, 0], "rot": [0.0, 0.0, 0.0], "cubes": [], "children": [extra[1]], "mirror": False}
            stack.append(("part", pid))
        elif op == "invokespecial" and "ModelRenderer.\"<init>\"" in comment:
            stack.pop()
            stack.pop()
            stack.pop()
            pid = len(parts)
            parts[pid] = {"pivot": [0, 0, 0], "rot": [0.0, 0.0, 0.0], "cubes": [], "children": [], "mirror": False}
            stack.append(("part", pid))
        elif op == "invokespecial" and "ModelBox.\"<init>\"" in comment:
            args = [stack.pop() for _ in range(10)][::-1]
            stack.pop()  # renderer
            stack.pop()  # dup
            stack.pop()  # new
            stack.append(("box", args))
        elif op == "invokevirtual" and "func_78793_a" in comment:
            z, y, x = stack.pop(), stack.pop(), stack.pop()
            parts[stack.pop()[1]]["pivot"] = [x, y, z]
        elif op == "invokevirtual" and "func_78792_a" in comment:
            child, parent = stack.pop(), stack.pop()
            parts[parent[1]]["children"].append(child[1])
        elif op in ("invokevirtual", "invokespecial") and "setRotationAngle" in comment:
            z, y, x = stack.pop(), stack.pop(), stack.pop()
            p = stack.pop()
            stack.pop()
            parts[p[1]]["rot"] = [x, y, z]
        elif op == "invokevirtual" and "func_78784_a" in comment:  # setTextureOffset: ignored by ModelBox
            stack.pop(), stack.pop()
        elif op == "invokeinterface" and "List.add" in comment:
            box, lst = stack.pop(), stack.pop()
            parts[lst[1][1]]["cubes"].append(box[1])
            stack.append(True)
        elif op == "return":
            break
        elif op in ("invokespecial", "invokevirtual", "invokeinterface", "invokestatic") and "Method " in comment:
            # Anything else (animation bookkeeping: maps, keyframes): take its arguments off, leave a value if it has one.
            desc = comment.split(":", 1)[1].split()[0] if ":" in comment else "()V"
            for _ in range(arg_count(desc)):
                stack.pop()
            if op != "invokestatic":
                stack.pop()
            if op == "invokespecial" and '"<init>"' in comment and stack and stack[-1][0] == "new":
                stack.pop()
                stack.append(("obj",))
            elif not desc.endswith(")V"):
                stack.append(("val",))
        elif op in ("anewarray", "newarray", "goto") or op.startswith("if"):
            # Baryon Expansion's models end with animation tables (arrays, loops) after all their geometry: stop there,
            # as long as nothing after it builds more of the model.
            later = "\n".join(lines[lines.index(line):])
            later = later[:later.find("\n\n")] if "\n\n" in later else later
            if re.search(r"ModelBox\.\"<init>\"|func_78792_a|func_78793_a|setRotationAngle", later):
                raise SystemExit("geometry after %s %s" % (op, rest))
            break
        elif op in ("aload", "iload", "fload", "astore", "istore", "fstore", "aaload", "aastore", "arraylength", "checkcast",
                    "i2f", "f2i", "fmul", "fadd", "fdiv", "fsub", "fneg"):
            raise SystemExit("unhandled local/array op %s %s" % (op, rest))
        else:
            raise SystemExit("unhandled %s %s" % (op, rest))

    def tree(pid):
        p = parts[pid]
        if p.get("zeroed"):
            p["pivot"], p["rot"] = [0, 0, 0], [0.0, 0.0, 0.0]
        return {"pivot": p["pivot"], "rot": p["rot"], "cubes": p["cubes"], "children": [tree(c) for c in p["children"]]}

    result = {"texW": tex.get("field_78090_t", 64), "texH": tex.get("field_78089_u", 32),
              "parts": {r: tree(fields[r][1]) for r in roots}}
    json.dump(result, open(out, "w"), separators=(",", ":"))
    count = lambda t: len(t["cubes"]) + sum(count(c) for c in t["children"])
    print(out, {r: count(t) for r, t in result["parts"].items()}, "tex", result["texW"], result["texH"])


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3:])
