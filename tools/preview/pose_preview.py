"""Draws a pose from tools/anims.py as a blocky player (head/body/arms/legs boxes) from several views, to check a pose
before building. Model space as in anims.py (y down, the face toward -z); export positions y up.

Run: python3 -I tools/preview/pose_preview.py <pose variable name> [more...] out.png
"""
import math
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, HERE)
import anims  # noqa: E402

# part: (pivot, box min, box size, colour)
PARTS = {
    "bipedHead": ((0, 0, 0), (-4, -8, -4), (8, 8, 8), (235, 190, 150)),
    "bipedBody": ((0, 0, 0), (-4, 0, -2), (8, 12, 4), (60, 90, 200)),
    "bipedRightArm": ((-5, 2, 0), (-3, -2, -2), (4, 12, 4), (220, 80, 60)),
    "bipedLeftArm": ((5, 2, 0), (-1, -2, -2), (4, 12, 4), (60, 180, 80)),
    "bipedRightLeg": ((-1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (150, 60, 50)),
    "bipedLeftLeg": ((1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (40, 120, 60)),
}
FACES = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]


def corners(mn, size):
    return [(mn[0] + size[0] * i, mn[1] + size[1] * j, mn[2] + size[2] * k) for i in (0, 1) for j in (0, 1) for k in (0, 1)]


def world(pose):
    """Faces in model space after the pose: list of (polygon points, colour, is the front face of the head)."""
    out = []
    for part, (pivot, mn, size, col) in PARTS.items():
        rot, pos = pose.get(part, ((0, 0, 0), (0, 0, 0)))
        if part == "bipedHead":
            rot = (0, 0, 0)
        off = (pos[0], -pos[1], pos[2])
        pts = []
        for c in corners(mn, size):
            r = anims.rot(rot, c)
            pts.append((r[0] + pivot[0] + off[0], r[1] + pivot[1] + off[1], r[2] + pivot[2] + off[2]))
        for fi, f in enumerate(FACES):
            face_col = col
            # The front (-z) face of the head and body darker so you can tell which way it faces.
            if fi == 4 and part in ("bipedHead", "bipedBody"):
                face_col = tuple(int(v * 0.55) for v in col)
            out.append(([pts[i] for i in f], face_col))
    return out


def view(faces, yaw, pitch, size=260, scale=7.0):
    """Orthographic: the model turned by yaw (degrees, 0 = looking at its face) and seen from pitch above."""
    img = Image.new("RGB", (size, size), (235, 235, 240))
    d = ImageDraw.Draw(img)
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def proj(p):
        # model: x left(+)/right(-) of the model, y down, z: -z is its front. Camera at -z looking +z for yaw 0.
        x, y, z = p
        x, z = x * cy - z * sy, x * sy + z * cy
        y, z = y * cp + z * sp, -y * sp + z * cp
        return (size / 2 + x * scale, size * 0.42 + y * scale, z)

    polys = []
    for pts, col in faces:
        pp = [proj(p) for p in pts]
        depth = sum(p[2] for p in pp) / 4
        polys.append((depth, pp, col))
    polys.sort(key=lambda t: -t[0])
    for _, pp, col in polys:
        d.polygon([(p[0], p[1]) for p in pp], fill=col, outline=(20, 20, 20))
    # ground line at feet (y = 24)
    return img


def main():
    names, out = sys.argv[1:-1], sys.argv[-1]
    views = [(0, 0, "front"), (90, 0, "side (its right)"), (180, 0, "back"), (200, 35, "from above-behind"),
             (35, 15, "3/4 front")]
    W = 260
    sheet = Image.new("RGB", (W * len(views), (W + 18) * len(names)), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    for row, n in enumerate(names):
        keys = getattr(anims, n)
        pose = keys[-1][1] if isinstance(keys, list) else keys
        faces = world(pose)
        for col, (yaw, pitch, label) in enumerate(views):
            sheet.paste(view(faces, yaw, pitch), (col * W, row * (W + 18) + 18))
            d.text((col * W + 4, row * (W + 18) + 2), n + " - " + label, fill=(0, 0, 0))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
