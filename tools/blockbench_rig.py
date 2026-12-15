"""Writes blockbench/ninjatools_poses.bbmodel: a Blockbench project (Modded Entity, Forge 1.17+ Mojmaps) with
ShinobiCraft's player rig (bones bipedHead, bipedBody, bipedRightArm, bipedLeftArm, bipedRightLeg, bipedLeftLeg), the
user's own skin, and anims.py poses preloaded as animations, so poses can be made by dragging limbs in Blockbench and
exported with Animate > File > Export > Export Animations (Java). The exported .java goes in
res/assets/ninjatools/taijutsu/ (any file name ending in .java; ShinobiCraft loads every one).

Conventions read from Blockbench 5.2.2's own code (modded_entity codec):
- bone offset in Java = (-origin.x, 24 - origin.y, origin.z) for root bones;
- cube in Java = (origin.x - to.x, origin.y - from.y - size.y, from.z - origin.z);
- animation export: rotation (-x, -y, z), position (-x, y, z) of the keyframe values (format 5.0).

Run: python3 -I tools/blockbench_rig.py [anim names...]
"""
import base64
import json
import os
import sys
import uuid

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import anims  # noqa: E402

ACCOUNTS = os.path.expanduser("~/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/accounts.json")
OUT = os.path.join(os.path.dirname(HERE), "blockbench", "ninjatools_poses.bbmodel")

# Java model: name, pivot, cubes [(java from, size, uv offset, inflate)]
JAVA = [
    ("bipedHead", (0, 0, 0), [((-4, -8, -4), (8, 8, 8), (0, 0), 0.0), ((-4, -8, -4), (8, 8, 8), (32, 0), 0.5)]),
    ("bipedBody", (0, 0, 0), [((-4, 0, -2), (8, 12, 4), (16, 16), 0.0), ((-4, 0, -2), (8, 12, 4), (16, 32), 0.25)]),
    ("bipedRightArm", (-5, 2, 0), [((-3, -2, -2), (4, 12, 4), (40, 16), 0.0), ((-3, -2, -2), (4, 12, 4), (40, 32), 0.25)]),
    ("bipedLeftArm", (5, 2, 0), [((-1, -2, -2), (4, 12, 4), (32, 48), 0.0), ((-1, -2, -2), (4, 12, 4), (48, 48), 0.25)]),
    ("bipedRightLeg", (-1.9, 12, 0), [((-2, 0, -2), (4, 12, 4), (0, 16), 0.0), ((-2, 0, -2), (4, 12, 4), (0, 32), 0.25)]),
    ("bipedLeftLeg", (1.9, 12, 0), [((-2, 0, -2), (4, 12, 4), (16, 48), 0.0), ((-2, 0, -2), (4, 12, 4), (0, 48), 0.25)]),
]


def box_faces(uv, size):
    """Blockbench's box-UV layout."""
    sx, sy, sz = size
    u, v = uv
    lay = {"east": ((0, sz), (sz, sy)), "west": ((sz + sx, sz), (sz, sy)), "up": ((sz + sx, sz), (-sx, -sz)),
           "down": ((sz + sx * 2, 0), (-sx, sz)), "south": ((sz * 2 + sx, sz), (sx, sy)), "north": ((sz, sz), (sx, sy))}
    return {f: {"uv": [u + a[0], v + a[1], u + a[0] + b[0], v + a[1] + b[1]], "texture": 0} for f, (a, b) in lay.items()}


def g(v):
    return float("%.4f" % v)


def main():
    names = sys.argv[1:] or ["pc_merge_right", "pc_merge_left", "pc_dive_right", "pc_dive_left"]
    elements, outliner, bone_ids = [], [], {}
    for name, pivot, cubes in JAVA:
        origin = [-pivot[0], 24 - pivot[1], pivot[2]]
        gid = str(uuid.uuid4())
        bone_ids[name] = gid
        children = []
        for i, (jf, size, uv, inflate) in enumerate(cubes):
            to_x = origin[0] - jf[0]
            frm = [to_x - size[0], origin[1] - jf[1] - size[1], jf[2] + origin[2]]
            to = [frm[0] + size[0], frm[1] + size[1], frm[2] + size[2]]
            cid = str(uuid.uuid4())
            elements.append({"name": name.replace("biped", "").lower() + ("_layer" if i else ""), "box_uv": True, "rescale": False,
                             "locked": False, "render_order": "default", "allow_mirror_modeling": True,
                             "from": [g(c) for c in frm], "to": [g(c) for c in to], "autouv": 0, "color": 0,
                             "inflate": inflate, "origin": [g(c) for c in origin], "uv_offset": list(uv),
                             "faces": box_faces(uv, size), "type": "cube", "uuid": cid})
            children.append(cid)
        outliner.append({"name": name, "origin": [g(c) for c in origin], "rotation": [0, 0, 0], "color": 0, "uuid": gid,
                         "export": True, "mirror_uv": False, "isOpen": False, "locked": False, "visibility": True,
                         "autouv": 0, "children": children})
    animations = []
    for n in names:
        keys = getattr(anims, n)
        animators = {}
        for part, gid in bone_ids.items():
            kfs = []
            # One keyframe (the held pose) at 0: easier to edit; the clip keeps its length.
            for t, pose in [(0.0, keys[-1][1])]:
                rot, pos = pose[part]
                if part != "bipedHead":
                    kfs.append({"channel": "rotation", "data_points": [{"x": str(g(-rot[0])), "y": str(g(-rot[1])), "z": str(g(rot[2]))}],
                                "uuid": str(uuid.uuid4()), "time": t, "color": -1, "interpolation": "linear"})
                kfs.append({"channel": "position", "data_points": [{"x": str(g(-pos[0])), "y": str(g(pos[1])), "z": str(g(pos[2]))}],
                            "uuid": str(uuid.uuid4()), "time": t, "color": -1, "interpolation": "linear"})
            animators[gid] = {"name": part, "type": "bone", "keyframes": kfs}
        length = max(t for t, _ in keys)
        animations.append({"uuid": str(uuid.uuid4()), "name": n, "loop": "hold", "override": False, "length": max(0.05, length),
                           "snapping": 20, "selected": False, "anim_time_update": "", "blend_weight": "", "start_delay": "",
                           "loop_delay": "", "animators": animators})
    skin = None
    try:
        acc = json.load(open(ACCOUNTS))
        for a in acc.get("accounts", []):
            data = a.get("profile", {}).get("skin", {}).get("data")
            if data:
                skin = data
                break
    except (OSError, ValueError):
        pass
    textures = []
    if skin:
        textures.append({"path": "", "name": "skin.png", "folder": "", "namespace": "", "id": "0", "width": 64, "height": 64,
                         "uv_width": 64, "uv_height": 64, "particle": False, "use_as_default": False, "layers_enabled": False,
                         "sync_to_project": "", "render_mode": "default", "render_sides": "auto", "frame_time": 1,
                         "frame_order_type": "loop", "frame_order": "", "frame_interpolate": False, "visible": True,
                         "internal": True, "saved": False, "uuid": str(uuid.uuid4()), "relative_path": "",
                         "source": "data:image/png;base64," + skin})
    model = {"meta": {"format_version": "5.0", "model_format": "modded_entity", "box_uv": True},
             "name": "ninjatools_poses", "model_identifier": "", "modded_entity_version": "1.17", "modded_entity_flip_y": True,
             "visible_box": [1, 1, 0], "variable_placeholders": "", "variable_placeholder_buttons": [],
             "timeline_setups": [], "unhandled_root_fields": {},
             "resolution": {"width": 64, "height": 64}, "elements": elements, "outliner": outliner,
             "textures": textures, "animations": animations}
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        json.dump(model, f, indent=1)
    print(OUT, "skin" if skin else "no skin", len(animations), "animations")


if __name__ == "__main__":
    main()
