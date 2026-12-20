"""Target Lock-On preview (LockOnClient): F5 over-the-shoulder view locked onto a Training Dummy 9 blocks ahead,
showing the crisp rotating diamond L-bracket reticle pulled in front of the target's chest and the compact top-center
target name/distance/HP pill. Same proportions and colours as LockOnClient.java.

Run: python3 -I tools/preview/lock_on_preview.py ~/Pictures/ninjatools-previews/lock_on.png
"""
import math
import os
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 960, 540
FOV = math.radians(70.0)
F = (H * 0.5) / math.tan(FOV * 0.5)

CAM = (0.0, 2.35, -3.8)
LOOK_AT = (0.0, 1.05, 9.0)


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def norm(v):
    l = math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) or 1.0
    return (v[0] / l, v[1] / l, v[2] / l)


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


FWD = norm(sub(LOOK_AT, CAM))
RIGHT = norm(cross(FWD, (0.0, 1.0, 0.0)))
UP = norm(cross(RIGHT, FWD))


def proj(p):
    d = sub(p, CAM)
    z = dot(d, FWD)
    if z <= 0.1:
        return None
    x = dot(d, RIGHT)
    y = dot(d, UP)
    return (W * 0.5 + (x / z) * F, H * 0.5 - (y / z) * F, z)


def draw_box(draw, cx, cy, cz, sx, sy, sz, fill, outline):
    hx, hy, hz = sx * 0.5, sy * 0.5, sz * 0.5
    corners = [
        (cx + dx, cy + dy, cz + dz)
        for dx in (-hx, hx)
        for dy in (-hy, hy)
        for dz in (-hz, hz)
    ]
    pts = [proj(c) for c in corners]
    if any(p is None for p in pts):
        return
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    draw.rectangle([min(xs), min(ys), max(xs), max(ys)], fill=fill, outline=outline, width=1)


def draw_figure(draw, x, y, z, body_col, head_col):
    draw_box(draw, x - 0.15, y + 0.37, z, 0.24, 0.74, 0.24, (36, 40, 50, 255), (20, 22, 28, 255))
    draw_box(draw, x + 0.15, y + 0.37, z, 0.24, 0.74, 0.24, (36, 40, 50, 255), (20, 22, 28, 255))
    draw_box(draw, x, y + 1.10, z, 0.50, 0.72, 0.26, body_col, (24, 28, 36, 255))
    draw_box(draw, x - 0.37, y + 1.10, z, 0.22, 0.70, 0.22, body_col, (24, 28, 36, 255))
    draw_box(draw, x + 0.37, y + 1.10, z, 0.22, 0.70, 0.22, body_col, (24, 28, 36, 255))
    draw_box(draw, x, y + 1.70, z, 0.46, 0.46, 0.46, head_col, (24, 28, 36, 255))


def main():
    out_path = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser(
        "~/Pictures/ninjatools-previews/lock_on.png"
    )
    os.makedirs(os.path.dirname(out_path), exist_ok=True)

    img = Image.new("RGBA", (W, H), (28, 36, 52, 255))
    d = ImageDraw.Draw(img)

    # Sky gradient + arena ground
    for y in range(H):
        t = y / float(H)
        if y < H * 0.46:
            r = int(84 + 58 * (y / (H * 0.46)))
            g = int(128 + 60 * (y / (H * 0.46)))
            b = int(188 + 42 * (y / (H * 0.46)))
        else:
            k = (y - H * 0.46) / (H * 0.54)
            r = int(142 - 36 * k)
            g = int(134 - 38 * k)
            b = int(106 - 32 * k)
        d.line([(0, y), (W, y)], fill=(r, g, b, 255))

    # Subtle ground grid lines
    for gz in range(0, 26, 2):
        p0, p1 = proj((-16.0, 0.0, float(gz))), proj((16.0, 0.0, float(gz)))
        if p0 and p1:
            d.line([(p0[0], p0[1]), (p1[0], p1[1])], fill=(110, 102, 82, 110), width=1)
    for gx in range(-16, 18, 2):
        p0, p1 = proj((float(gx), 0.0, 0.5)), proj((float(gx), 0.0, 26.0))
        if p0 and p1:
            d.line([(p0[0], p0[1]), (p1[0], p1[1])], fill=(110, 102, 82, 110), width=1)

    # Opponent 9 blocks ahead
    draw_figure(d, 0.0, 0.0, 9.0, (56, 72, 62, 255), (212, 178, 148, 255))
    # Player in foreground (left-of-center F5 silhouette)
    draw_figure(d, -0.55, 0.0, 0.0, (44, 52, 74, 255), (222, 188, 156, 255))

    # 3D Reticle pulled in front of target chest (same formula as LockOnClient)
    chest = (0.0, 1.8 * 0.58, 9.0)
    to_cam = norm(sub(CAM, chest))
    dist = math.sqrt(sum((CAM[i] - chest[i]) ** 2 for i in range(3)))
    pull = 0.6 * 0.55 + 0.18
    c3 = (chest[0] + to_cam[0] * pull, chest[1] + to_cam[1] * pull, chest[2] + to_cam[2] * pull)
    r_world = min(0.75, 0.24 + dist * 0.014)
    arm_world = r_world * 0.42
    spin = 0.22

    glow_layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow_layer)
    core_layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    cd = ImageDraw.Draw(core_layer)

    def world_pt(ox, oy):
        return (
            c3[0] + RIGHT[0] * ox + UP[0] * oy,
            c3[1] + RIGHT[1] * ox + UP[1] * oy,
            c3[2] + RIGHT[2] * ox + UP[2] * oy,
        )

    for i in range(4):
        a = spin + i * (math.pi * 0.5)
        ca, sa = math.cos(a), math.sin(a)
        tx, ty = -sa, ca
        ex1, ey1 = (-ca + tx) * 0.7071, (-sa + ty) * 0.7071
        ex2, ey2 = (-ca - tx) * 0.7071, (-sa - ty) * 0.7071
        p_c = proj(world_pt(ca * r_world, sa * r_world))
        p_1 = proj(world_pt(ca * r_world + ex1 * arm_world, sa * r_world + ey1 * arm_world))
        p_2 = proj(world_pt(ca * r_world + ex2 * arm_world, sa * r_world + ey2 * arm_world))
        for p_end in (p_1, p_2):
            gd.line([(p_c[0], p_c[1]), (p_end[0], p_end[1])], fill=(90, 225, 255, 160), width=7)
            cd.line([(p_c[0], p_c[1]), (p_end[0], p_end[1])], fill=(246, 252, 255, 240), width=3)

    pc = proj(c3)
    s = 4
    pip = [(pc[0], pc[1] - s), (pc[0] + s, pc[1]), (pc[0], pc[1] + s), (pc[0] - s, pc[1])]
    gd.polygon([(pc[0], pc[1] - 7), (pc[0] + 7, pc[1]), (pc[0], pc[1] + 7), (pc[0] - 7, pc[1])], fill=(90, 225, 255, 140))
    cd.polygon(pip, fill=(250, 255, 255, 240))

    glow_layer = glow_layer.filter(ImageFilter.GaussianBlur(radius=3))
    img = Image.alpha_composite(img, glow_layer)
    img = Image.alpha_composite(img, core_layer)

    # Top-center compact HUD pill (scaled 2x like Minecraft GUI scale 2)
    hud = ImageDraw.Draw(img)
    box_w, box_h = 288, 46
    x0 = (W - box_w) // 2
    y0 = 20
    hud.rectangle([x0, y0, x0 + box_w, y0 + box_h], fill=(16, 20, 28, 175))
    hud.rectangle([x0, y0, x0 + box_w, y0 + 2], fill=(123, 232, 255, 255))
    font = ImageFont.load_default()
    hud.text((x0 + 10, y0 + 9), "Training Dummy", fill=(242, 247, 255, 255), font=font)
    hud.text((x0 + box_w - 30, y0 + 9), "9m", fill=(156, 220, 235, 255), font=font)
    bx0, bx1, by0, by1 = x0 + 10, x0 + box_w - 10, y0 + 30, y0 + 40
    hud.rectangle([bx0, by0, bx1, by1], fill=(30, 36, 46, 210))
    hud.rectangle([bx0, by0, bx0 + int((bx1 - bx0) * 0.72), by1], fill=(92, 224, 123, 255))

    img.convert("RGB").save(out_path)
    print(f"Saved {out_path}")


if __name__ == "__main__":
    main()
