"""Parent and Child Rasengan staging preview: both parents (anims.py pose + its mirror) placed round the ball the way
ParentChild.spot() does, drawn from the front (the ref's angle) and from behind-above (your third-person camera).
Also prints the inner hand's offset from the feet (blocks: forward, up, inward) for ParentChild.HAND_*.

Run: python3 -I tools/preview/scene_preview.py <pose var> <radius> out.png
"""
import math
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(HERE, "preview"))
import anims  # noqa: E402
import pose_preview as pp  # noqa: E402


def to_world(p, feet, side_sign):
    """Model point (px, y down, -z front) -> world blocks (x right of the move, y up, z forward). side_sign -1 = the
    left parent. Model +x is the model's own left."""
    x, y, z = p
    return (feet[0] - x / 16.0, feet[1] + (24.0 - y) / 16.0, feet[2] - z / 16.0)


def hand(pose, right=True):
    """The hand (bottom middle of the arm box) in model space."""
    part = "bipedRightArm" if right else "bipedLeftArm"
    pivot, mn, size, _ = pp.PARTS[part]
    rot, pos = pose[part]
    tip = (mn[0] + size[0] / 2.0, mn[1] + size[1] - 1.0, mn[2] + size[2] / 2.0)
    r = anims.rot(rot, tip)
    return (r[0] + pivot[0] + pos[0], r[1] + pivot[1] - pos[1], r[2] + pivot[2] + pos[2])


def main():
    name, radius, out = sys.argv[1], float(sys.argv[2]), sys.argv[3]
    pose_r = getattr(anims, name)[-1][1]
    pose_l = anims.mirror(pose_r)
    h = to_world(hand(pose_r, True), (0, 0, 0), -1)
    print("right-hand parent: inner hand from feet  side %.2f  up %.2f  forward %.2f" % (h[0], h[1], h[2]))
    # Where the hands go: on the ball's top-back, either side of the middle (same formula as ParentChild.spot).
    import json
    cfg = json.loads(os.environ.get("PC", '{"back":0.55,"up":0.83,"gap":0.22}'))
    n = (0.0, cfg["up"], -cfg["back"])
    ln = math.sqrt(n[1] ** 2 + n[2] ** 2)
    contact = (0.0, n[1] / ln * radius, n[2] / ln * radius)
    figs = []
    for side, pose, inner_right in ((-1, pose_r, True), (1, pose_l, False)):
        hw = to_world(hand(pose, inner_right), (0, 0, 0), side)
        target = (side * cfg["gap"], contact[1], contact[2])
        feet = (target[0] - hw[0], target[1] - hw[1], target[2] - hw[2])
        figs.append((pose, feet, side))
        print("side %+d feet %.2f %.2f %.2f" % (side, *feet))
    views = [("front (ref angle)", 180, 10), ("behind-above (your camera)", 0, float(os.environ.get("PITCH", "35"))), ("side", 90, 5)]
    W = 420
    sheet = Image.new("RGB", (W * len(views), W + 18), (255, 255, 255))
    d0 = ImageDraw.Draw(sheet)
    for col, (label, yaw, pitch) in enumerate(views):
        img = Image.new("RGB", (W, W), (225, 230, 238))
        d = ImageDraw.Draw(img, "RGBA")
        cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
        cp, sp_ = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
        scale = float(os.environ.get("SCALE", "70"))

        def proj(w):
            # camera behind (yaw 0) looks along +z; yaw turns round the up axis.
            x, y, z = w
            x, z = x * cy - z * sy, x * sy + z * cy
            y, z = y * cp + z * sp_, -y * sp_ + z * cp
            return (W / 2 + x * scale, W * 0.62 - y * scale, z)

        polys = []
        for pose, feet, side in figs:
            for pts, colr in pp.world(pose):
                q = [proj(to_world(p, feet, side)) for p in pts]
                polys.append((sum(v[2] for v in q) / 4, q, colr))
        c = proj((0, 0, 0))
        polys.sort(key=lambda t: -t[0])
        # ball split by depth: figures behind it first, then the ball, then those in front.
        behind = [t for t in polys if t[0] > c[2]]
        front = [t for t in polys if t[0] <= c[2]]
        for _, q, colr in behind:
            d.polygon([(v[0], v[1]) for v in q], fill=colr, outline=(20, 20, 20))
        rr = radius * scale
        d.ellipse((c[0] - rr, c[1] - rr, c[0] + rr, c[1] + rr), fill=(120, 190, 255, 150), outline=(40, 140, 255, 255), width=3)
        for _, q, colr in front:
            d.polygon([(v[0], v[1]) for v in q], fill=colr, outline=(20, 20, 20))
        sheet.paste(img, (col * W, 18))
        d0.text((col * W + 4, 2), "%s r=%.1f - %s" % (name, radius, label), fill=(0, 0, 0))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
