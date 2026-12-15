"""FTG Rasengan whole-scene preview from the cinematic camera (FtgClient: side 5.5, back 1.2 along f, +0.4 up, looking at
your position 2 down). Three moments: hover (target standing, you upside down above), grind (target face-down, ball on
its back, cracks), release (blast). Row 1 = what 4.283.1 drew, row 2 = the fix (small cracks, small blast, ball on the
back). Boxes = players (red/green arms), blue = Rasengan, black lines = ground cracks, pale circle = blast.
Run: python3 -I tools/preview/ftg_cine.py out.png
"""
import math, os, random, sys
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.dirname(HERE))
import anims, clip_preview as cp

PX = 16.0
HAND_UP, HAND_RIGHT = 2.03, 0.33
MAP = {"bipedBody": "torso", "bipedHead": "head", "bipedRightArm": "right_arm", "bipedLeftArm": "left_arm",
       "bipedRightLeg": "right_leg", "bipedLeftLeg": "left_leg"}


def as_cp(p):
    return {MAP[k]: ((r if k != "bipedHead" else (0, 0, 0)), pos) for k, (r, pos) in p.items() if k in MAP}


def faces_world(pose, feet, flip=False, lie=False):
    """Model faces -> world blocks (x east, y up, z south); the model faces +z (f = (0,0,1))."""
    faces, _ = cp.world(pose)
    out = []
    for pts, col in faces:
        w = []
        for (mx, my, mz) in pts:
            # model: x = model left(+)... facing -z. World facing +z: world x = -mx, z = -mz, y = (24 - my)
            x, y, z = -mx / PX, (24 - my) / PX, -mz / PX
            if flip:  # 180 about f (z axis): x -> -x, y -> -y
                x, y = -x, -y
            if lie:  # 90 about axis across f: up -> f (z), front -> down; shifted back 0.9, raised 0.15
                y, z = -z, y
                z -= 0.9
                y += 0.15
            w.append((x + feet[0], y + feet[1], z + feet[2]))
        out.append((w, col))
    return out


def scene(phase, fixed):
    random.seed(7)
    f = (0.0, 0.0, 1.0)
    right = (-f[2], 0.0, f[0])
    r = 0.35
    stand = as_cp(anims.downed_pose) if False else as_cp(anims.pose())
    down = as_cp(anims.downed_pose)
    target_feet = (0.0, 0.0, 0.0)
    if phase == "hover":
        tf = faces_world(stand, target_feet)
        back = (0.0, 1.3, -0.3)
    else:
        tf = faces_world(down, target_feet, lie=True)
        back = (0.0, 0.32, 0.2)
    hand = (back[0], back[1] + 2 * r, back[2])
    feet = (hand[0] + right[0] * HAND_RIGHT, hand[1] + HAND_UP, hand[2] + right[2] * HAND_RIGHT)
    pf = faces_world(as_cp(anims.ftg_handstand_pose), feet, flip=True)
    ball = (hand[0], hand[1] - r, hand[2]) if fixed else (feet[0] + 0.9, feet[1] - 1.0, feet[2])
    cracks = []
    blast = None
    if phase in ("grind", "release"):
        lengths = ([1.5, 2.4, 3.3, 4.2] + ([6.0] if phase == "release" else [])) if not fixed else ([1.2] + ([2.2] if phase == "release" else []))
        for L in lengths:
            for k in range(7 if not fixed else 6):
                a = random.random() * math.tau
                pts = [(0.0, 0.01, 0.0)]
                x = z = 0.0
                steps = 5
                for s in range(steps):
                    a += (random.random() - 0.5) * 0.7
                    x += math.cos(a) * L / steps
                    z += math.sin(a) * L / steps
                    pts.append((x, 0.01, z))
                cracks.append((pts, (25, 25, 25) if not fixed else (55, 50, 45), 4 if not fixed else 2))
    if phase == "release":
        blast = (0.0, 0.5, 0.0, 6.0 if not fixed else 3.0)
    return tf, pf, ball, r, cracks, blast, feet


def render(phase, fixed, size=360):
    tf, pf, ball, r, cracks, blast, feet = scene(phase, fixed)
    focus = (feet[0], feet[1] - 2.0, feet[2])
    cam = (focus[0] - 5.5, focus[1] + 0.4, focus[2] - 1.2)  # side = -x for f=+z (FtgClient: side = (-fz, 0, fx))
    d = (focus[0] - cam[0], focus[1] - cam[1], focus[2] - cam[2])
    yaw = -math.atan2(d[0], d[2])
    pitch = math.atan2(d[1], math.hypot(d[0], d[2]))
    img = Image.new("RGBA", (size, size), (175, 205, 245, 255))
    dr = ImageDraw.Draw(img, "RGBA")
    scale = 46.0

    focal = 250.0
    fl = math.sqrt(sum(c * c for c in d))
    fw = tuple(c / fl for c in d)
    rt = (fw[2], 0.0, -fw[0])  # forward x up
    rl = math.sqrt(sum(c * c for c in rt)) or 1.0
    rt = tuple(c / rl for c in rt)
    up = (rt[1] * fw[2] - rt[2] * fw[1], rt[2] * fw[0] - rt[0] * fw[2], rt[0] * fw[1] - rt[1] * fw[0])

    def proj(p):
        v = (p[0] - cam[0], p[1] - cam[1], p[2] - cam[2])
        z = max(0.2, sum(v[i] * fw[i] for i in range(3)))
        x = sum(v[i] * rt[i] for i in range(3))
        y = sum(v[i] * up[i] for i in range(3))
        return size / 2 - x / z * focal, size / 2 + y / z * focal, z

    ground = [proj((-12, 0, -12)), proj((12, 0, -12)), proj((12, 0, 12)), proj((-12, 0, 12))]
    dr.polygon([(p[0], p[1]) for p in ground], fill=(110, 160, 80, 255))
    for pts, col, w in cracks:
        pp = [proj(p) for p in pts]
        dr.line([(p[0], p[1]) for p in pp], fill=col + (255,), width=w)
    polys = []
    for pts, col in tf + pf:
        pp = [proj(p) for p in pts]
        polys.append((sum(p[2] for p in pp) / 4, pp, col))
    polys.sort(key=lambda t: -t[0])
    for _, pp, col in polys:
        dr.polygon([(p[0], p[1]) for p in pp], fill=col + (255,), outline=(20, 20, 20, 255))
    b = proj(ball)
    rr = r / b[2] * focal
    dr.ellipse([b[0] - rr, b[1] - rr, b[0] + rr, b[1] + rr], fill=(140, 210, 255, 255), outline=(30, 90, 200, 255), width=2)
    if blast:
        c = proj(blast[:3])
        R = blast[3] / c[2] * focal
        dr.ellipse([c[0] - R, c[1] - R, c[0] + R, c[1] + R], fill=(225, 245, 230, 150), outline=(240, 250, 240, 220), width=3)
    return img


def main():
    out = sys.argv[1]
    W = 360
    sheet = Image.new("RGB", (W * 3, (W + 18) * 2), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    for row, fixed in enumerate((False, True)):
        for col, ph in enumerate(("hover", "grind", "release")):
            sheet.paste(render(ph, fixed).convert("RGB"), (col * W, row * (W + 18) + 18))
            d.text((col * W + 4, row * (W + 18) + 3), ("FIXED - " if fixed else "NOW (4.283.1) - ") + ph, fill=(0, 0, 0))
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
