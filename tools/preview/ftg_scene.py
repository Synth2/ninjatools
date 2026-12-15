"""FTG Rasengan staging pick sheet: the target lying face-down (anims.downed), the player in a candidate pose above it,
placed so the Rasengan in the right hand presses into the target's back. Your camera (behind-above) + side views.
Run: python3 -I tools/preview/ftg_scene.py out.png pose_var...
"""
import math, os, sys
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.dirname(HERE))
import anims, clip_preview as cp

MAP = {"bipedBody": "torso", "bipedHead": "head", "bipedRightArm": "right_arm", "bipedLeftArm": "left_arm",
       "bipedRightLeg": "right_leg", "bipedLeftLeg": "left_leg"}
BALL_R = 7.0


def as_cp(p):
    out = {}
    for k, (r, pos) in p.items():
        if k in MAP:
            out[MAP[k]] = (r if k != "bipedHead" else (0, 0, 0), pos)
    return out


def part_point(pose, part, local):
    pivot = cp.PARTS[part][0]
    r, pos = pose.get(part, ((0, 0, 0), (0, 0, 0)))
    q = cp.rot(r, local)
    p = tuple(q[i] + pivot[i] + (pos[0], -pos[1], pos[2])[i] for i in range(3))
    brot, bpos = pose.get("body", ((0, 0, 0), (0, 0, 0)))
    w = cp.rot(brot, tuple(p[i] - cp.BODY_PIVOT[i] for i in range(3)))
    return tuple(w[i] + cp.BODY_PIVOT[i] + (bpos[0], -bpos[1], bpos[2])[i] for i in range(3))


def shifted(faces, d):
    return [([tuple(p[i] + d[i] for i in range(3)) for p in pts], c) for pts, c in faces]


def render(target, player, yaw, pitch, size=300, scale=3.6):
    img = Image.new("RGB", (size, size), (235, 235, 240))
    dr = ImageDraw.Draw(img)
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cpp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def proj(p):
        x, y, z = p
        x, z = x * cy - z * sy, x * sy + z * cy
        y, z = y * cpp + z * sp, -y * sp + z * cpp
        return size / 2 + x * scale, size * 0.62 + y * scale, z

    g = [proj((-40, 24, -40)), proj((40, 24, -40)), proj((40, 24, 40)), proj((-40, 24, 40))]
    dr.polygon([(p[0], p[1]) for p in g], fill=(205, 210, 200))
    polys = []
    for pts, col in target[0] + player[0]:
        pp = [proj(p) for p in pts]
        polys.append((sum(p[2] for p in pp) / 4, "poly", pp, col))
    b = proj(player[1])
    polys.append((b[2], "ball", b, None))
    polys.sort(key=lambda t: -t[0])
    for _, kind, pp, col in polys:
        if kind == "ball":
            r = BALL_R * scale
            dr.ellipse([pp[0] - r, pp[1] - r, pp[0] + r, pp[1] + r], fill=(120, 200, 255), outline=(30, 90, 200), width=2)
        else:
            dr.polygon([(p[0], p[1]) for p in pp], fill=col, outline=(20, 20, 20))
    return img


def main():
    out, names = sys.argv[1], sys.argv[2:]
    down = as_cp(anims.downed[-1][1] if isinstance(anims.downed, list) else anims.downed)
    # Lying face-down on the ground (the whole model pitched 90 degrees, head forward).
    down["body"] = ((90.0, 0.0, 0.0), (0.0, -9.2, 0.0))
    tfaces, _ = cp.world(down)
    # Target's back: middle of its torso, the face pointing up (lying face-down = its back toward -y).
    back = part_point(down, "torso", (0, 6, 2))
    back_top = min(p[1] for pts, _ in tfaces for p in pts if True)
    views = [(180, 30, "your camera"), (90, 5, "side"), (180, 70, "from above")]
    W = 300
    sheet = Image.new("RGB", (W * len(views), (W + 16) * len(names)), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    for row, n in enumerate(names):
        p = as_cp(getattr(anims, n))
        hand = part_point(p, "right_arm", (-1, 10.5, 0))
        # The ball sits just past the hand (down the arm), touching the back.
        shoulder = part_point(p, "right_arm", (-1, 0, 0))
        dirv = tuple(hand[i] - shoulder[i] for i in range(3))
        ln = math.sqrt(sum(c * c for c in dirv)) or 1
        ball_local = tuple(hand[i] + dirv[i] / ln * BALL_R for i in range(3))
        want_ball = (back[0], back[1] - 2 - BALL_R, back[2])
        shift = tuple(want_ball[i] - ball_local[i] for i in range(3))
        pfaces, _ = cp.world(p)
        player = (shifted(pfaces, shift), tuple(ball_local[i] + shift[i] for i in range(3)))
        for col, (yaw, pitch, label) in enumerate(views):
            sheet.paste(render((tfaces, None), player, yaw, pitch), (col * W, row * (W + 16) + 16))
            d.text((col * W + 4, row * (W + 16) + 2), "%s - %s (player %.1f blocks up)" % (n, label, -shift[1] / 16.0), fill=(0, 0, 0))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
