"""Karma marks for players, three stages each, after the user's references (tools/ref/karma_borushiki_ref.png: Boruto,
thin blue squared lines up the right side of the face into a tan horn; tools/ref/karma_kawaki_stage3_ref.png: Kawaki,
thick dark-red curved marks over the left hand, arm, shoulder, face and ankle, a horn on the left of the head).

Writes res/assets/ninjatools/textures/entity/karma_{boruto,kawaki}_{1,2,3}.png (player skin layout, 64x64 units at
S px per unit, transparent except the marks) and karma_horn_{boruto,kawaki}.png, and draws
tools/preview/output/karma_marks.png: the marks and the Stage 3 horn on the user's skin (tools/ref/user_skin.png).

HORNS below (rings of the horn, head space, px, y down, -z front, -x the character's right) are the same numbers
BorutoClient uses to draw the horn in game.

Run: python3 -I tools/karma_marks.py [preview-only]
"""
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
TEX = os.path.join(ROOT, "res/assets/ninjatools/textures/entity")
OUT = os.path.join(HERE, "preview/output/karma_marks.png")
S = 1          # the marks are pixel art at the skin's own resolution

BLUE = (52, 120, 255, 255)
PALE = (214, 222, 255, 255)
RED = (178, 44, 32, 255)
GOLD = (255, 190, 40, 255)
DARK = (58, 12, 10, 255)

# Skin layout (64x64), base layer only: marks are on the skin, so clothes (the skin's outer layer, armour) cover them.
R_ARM = (40, 20)   # side strip, 16 x 12: outer 0-3, front 4-7, inner 8-11, back 12-15
L_ARM = (32, 52)   # inner 0-3, front 4-7, outer 8-11, back 12-15
L_LEG = (16, 52)   # inner, front, outer, back
HEAD_FRONT = (8, 8)     # x 0 = the character's right
HEAD_RIGHT = (0, 8)     # x: back -> front
HEAD_LEFT = (16, 8)     # x: front -> back
BODY_FRONT = (20, 20)
R_PALM = (48, 16)
L_PALM = (40, 48)


def stamp(im, origin, rows, colours):
    """rows: strings, one char per pixel ('.' = nothing), colours: char -> RGBA."""
    for y, row in enumerate(rows):
        for x, ch in enumerate(row.replace(" ", "")):
            if ch != ".":
                im.putpixel((origin[0] + x, origin[1] + y), colours[ch])


def boruto(stage):
    """Right side. Ref: one bold line straight down past the inner corner of the eye, a squared snake down the outer
    cheek; both run up into the horn."""
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    c = {"B": BLUE, "E": PALE}
    stamp(im, R_PALM, [". B B .", "B B B B", "B B B B", ". B B ."], c)
    hand = [". . . ."] * 8 + [". B B .", "B B B B", ". B B .", ". . . ."]
    stamp(im, R_ARM, hand, c)
    if stage >= 2:
        stamp(im, R_ARM, [
            # outer   front    inner    back
            "B . . B  . . . .  . . . .  . . . .",
            "B . . B  . B B .  . . . .  . B B .",
            "B . . B  . B . .  . . . .  . . B .",
            "B . B B  . B . .  . . . .  . . B .",
            "B . B .  . B . .  . . . .  . . B .",
            "B . B .  . B . .  . . . .  . . B .",
            "B . B .  . B . .  . . . .  . . B .",
            "B B B .  . B . .  . . . .  . . B .",
            ". B B .  B B . .  . . . .  . . B B",
            "B B B B  . . . .  . . . .  . . . .",
            ". B B .  . . . .  . . . .  . . . .",
        ], c)
        stamp(im, HEAD_FRONT, [
            "B . B . . . . .",
            "B . B . . . . .",
            "B . B B . . . .",
            "B . . B . . . .",
            "B . . B . . . .",
            "B B . B . . . .",
            "B . . B . . . .",
            "B . . B . . . .",
        ], c)
        stamp(im, HEAD_RIGHT, [
            ". . . . . . . .",
            ". . . . . . . .",
            ". . . . . . . .",
            ". . . . . . B B",
            ". . . . . . B .",
            ". . . . . B B .",
            ". . . . . B . .",
            ". . . . . B . .",
        ], c)
    return im


def kawaki(stage):
    """Left side. Ref: a bold band from the hairline down across the brow, a stroke from the eye's outer corner down
    the cheek, a tick under the eye; on the arm a disc on the hand, a band at the elbow, a swirl on the shoulder."""
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    c = {"R": RED, "G": GOLD, "D": DARK}
    stamp(im, L_PALM, [". R R .", "R R R R", "R R R R", ". R R ."], c)
    stamp(im, L_ARM, [". . . .  . . . .  . . . .  . . . ."] * 9 + [
        ". . . .  . . . .  . R R .  . . . .",
        ". . . .  . . . .  . R R .  . . . .",
    ], c)
    if stage >= 2:
        stamp(im, L_ARM, [
            # inner   front    outer    back
            ". . . .  . . . .  . R R .  . . . .",
            ". . . .  . . . .  R R R R  . . . .",
            ". . . .  . . . .  R R R R  . . . .",
            ". . . .  . . . .  . R R .  . . . .",
            ". . . .  . . . .  . . . .  . . . .",
            ". . . .  . . . .  . . . .  . . . .",
            ". . . .  R R R R  R R R R  R R R R",
        ], c)
        stamp(im, HEAD_FRONT, [
            ". . . . . . . R",
            ". . . . . . R .",
            ". . . . . R . .",
            ". . . . R . . R",
            ". . . . . . . R",
            ". . . . . R . R",
            ". . . . . R . R",
            ". . . . . . . R",
        ], c)
        stamp(im, HEAD_LEFT, [
            "R R . . . . . .",
            ". . . . . . . .",
            ". . . . . . . .",
            "R . . . . . . .",
            ". . . . . . . .",
            ". R . . . . . .",
            ". R . . . . . .",
            ". R R . . . . .",
        ], c)
    if stage >= 3:
        stamp(im, BODY_FRONT, [". . . . . R . .", ". . . . R R R .", ". . . . . R . ."], c)
        stamp(im, L_LEG, [". . . .  . . . .  . . . .  . . . ."] * 6 + [
            ". . . .  . . . .  . . . .  . . . .",
            ". . . .  R . . R  R . . R  . . . .",
            ". . . .  . R R .  . R R .  . . . .",
        ], c)
    return im


# ---- the horns -----------------------------------------------------------------------------------------------
# Blocky: overlapping boxes along a curve, in head space (px, y down, -z the face, -x the character's right).
# Each box: (x0, y0, z0, x1, y1, z1, mark?, v) - mark boxes are the blue lines / red bands, v = where along the horn
# (0 root .. 1 tip) for the horn's own shade. BorutoClient has the same list (printed by this script).
def bez(p0, p1, p2, t):
    return tuple((1 - t) ** 2 * a + 2 * (1 - t) * t * b + t * t * c for a, b, c in zip(p0, p1, p2))


def build_horn(who):
    out = []
    if who == "boruto":
        # From the brow above the right eye up through the hairline, bending toward the middle at the top (ref).
        p0, p1, p2 = (-2.5, -5.0, -4.3), (-3.5, -9.8, -4.6), (-2.3, -12.6, -0.6)
        n = 9
        for i in range(n):
            t = i / (n - 1)
            x, y, z = bez(p0, p1, p2, t)
            hw, hd, hh = 1.6 - 0.95 * t, 0.8 - 0.35 * t, 0.8
            out.append((x - hw, y - hh, z - hd, x + hw, y + hh, z + hd, 0, t))
            if t < 0.8:
                # The two blue lines running up its face.
                for off in (-0.55, 0.45):
                    lx = x + off * (hw / 1.6)
                    out.append((lx - 0.2, y - hh, z - hd - 0.06, lx + 0.2, y + hh, z - hd + 0.02, 1, t))
    else:
        # From the left temple up and over the top of the head, the point rising on the far side (ref).
        p0, p1, p2 = (4.4, -5.2, -1.0), (4.8, -11.4, -1.0), (-2.2, -11.0, -0.8)
        n = 15
        for i in range(n):
            t = i / (n - 1)
            x, y, z = bez(p0, p1, p2, t)
            y -= 1.6 * max(0.0, t - 0.75) / 0.25 * (t - 0.75) * 4     # the tip turns up
            h = 1.5 - 0.95 * t
            out.append((x - h, y - h, z - h, x + h, y + h, z + h, 0, t))
            if i in (1, 3, 5):
                g = h + 0.3
                out.append((x - g, y - 0.22, z - g, x + g, y + 0.22, z + g, 1, t))
    return [tuple(round(v, 3) for v in b) for b in out]


HORNS = {who: build_horn(who) for who in ("boruto", "kawaki")}


def horn_texture(who):
    """2 x 16: column 0 the horn from the root (v 0) to the tip (v 1), column 1 the mark colour."""
    im = Image.new("RGBA", (2, 16))
    for y in range(16):
        t = y / 15.0
        if who == "boruto":
            col = [int(a + (b - a) * t) for a, b in zip((206, 178, 148), (236, 218, 192))]
            mark = BLUE
        else:
            col = [int(a + (b - a) * t) for a, b in zip((128, 90, 70), (214, 190, 160))]
            mark = RED
        im.putpixel((0, y), tuple(col) + (255,))
        im.putpixel((1, y), mark)
    return im


def horn_tris(who):
    """Triangles of the horn boxes: (3 points, 3 uvs in horn texture px, shade)."""
    out = []
    for x0, y0, z0, x1, y1, z1, mark, v in HORNS[who]:
        uv = [((1.5 if mark else 0.5), min(15.5, v * 16))] * 3
        quads = [
            ([(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], 1.0),
            ([(x1, y0, z1), (x0, y0, z1), (x0, y1, z1), (x1, y1, z1)], 0.72),
            ([(x0, y0, z1), (x0, y0, z0), (x0, y1, z0), (x0, y1, z1)], 0.84),
            ([(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)], 0.84),
            ([(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)], 1.08),
            ([(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], 0.6),
        ]
        for pts, shade in quads:
            sh = 1.0 if mark else shade
            out.append(((pts[0], pts[1], pts[2]), uv, sh))
            out.append(((pts[0], pts[2], pts[3]), uv, sh))
    return out


def java():
    for k, who in enumerate(("boruto", "kawaki")):
        print("            {" + ", ".join("{" + ", ".join("%sF" % v for v in b) + "}" for b in HORNS[who]) + "},")


# ---- the preview -----------------------------------------------------------------------------------------------
# (box min, size, uv, inflate, outer layer?)
BOXES = [
    ((-4, -8, -4), (8, 8, 8), (0, 0), 0.0), ((-4, -8, -4), (8, 8, 8), (32, 0), 0.5),
    ((-4, 0, -2), (8, 12, 4), (16, 16), 0.0), ((-4, 0, -2), (8, 12, 4), (16, 32), 0.25),
    ((-8, 0, -2), (4, 12, 4), (40, 16), 0.0), ((-8, 0, -2), (4, 12, 4), (40, 32), 0.25),
    ((4, 0, -2), (4, 12, 4), (32, 48), 0.0), ((4, 0, -2), (4, 12, 4), (48, 48), 0.25),
    ((-4, 12, -2), (4, 12, 4), (0, 16), 0.0), ((-4, 12, -2), (4, 12, 4), (0, 32), 0.25),
    ((0, 12, -2), (4, 12, 4), (16, 48), 0.0), ((0, 12, -2), (4, 12, 4), (0, 48), 0.25),
]


def box_tris(mn, size, uv, g):
    x0, y0, z0 = mn[0] - g, mn[1] - g, mn[2] - g
    x1, y1, z1 = mn[0] + size[0] + g, mn[1] + size[1] + g, mn[2] + size[2] + g
    w, h, d = size
    u, v = uv
    quads = [  # 4 corners (texture order: top-left, top-right, bottom-right, bottom-left), uv box, shade
        ([(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], (u + d, v + d, w, h), 1.0),            # front
        ([(x1, y0, z1), (x0, y0, z1), (x0, y1, z1), (x1, y1, z1)], (u + d + w + d, v + d, w, h), 0.72),   # back
        ([(x0, y0, z1), (x0, y0, z0), (x0, y1, z0), (x0, y1, z1)], (u, v + d, d, h), 0.84),               # right (-x)
        ([(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)], (u + d + w, v + d, d, h), 0.84),       # left (+x)
        ([(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)], (u + d, v, w, d), 1.08),               # top
        ([(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], (u + d + w, v, w, d), 0.6),            # bottom
    ]
    out = []
    for pts, (fu, fv, fw, fh), shade in quads:
        uvs = [(fu, fv), (fu + fw, fv), (fu + fw, fv + fh), (fu, fv + fh)]
        out.append(((pts[0], pts[1], pts[2]), (uvs[0], uvs[1], uvs[2]), shade))
        out.append(((pts[0], pts[2], pts[3]), (uvs[0], uvs[2], uvs[3]), shade))
    return out


class Canvas:
    def __init__(self, w, h, bg):
        self.rgb = np.zeros((h, w, 3), np.float32)
        self.rgb[:] = bg
        self.z = np.full((h, w), 1e9, np.float32)

    def tri(self, pts, uvs, tex, shade, emissive=False):
        """pts: screen (x, y, depth); tex: float RGBA array (texture px), uvs in texture px. Nearest sampling."""
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = pts
        den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
        if abs(den) < 1e-9:
            return
        h, w = self.z.shape
        xa, xb = max(0, int(math.floor(min(x0, x1, x2)))), min(w - 1, int(math.ceil(max(x0, x1, x2))))
        ya, yb = max(0, int(math.floor(min(y0, y1, y2)))), min(h - 1, int(math.ceil(max(y0, y1, y2))))
        if xa > xb or ya > yb:
            return
        ys, xs = np.mgrid[ya:yb + 1, xa:xb + 1]
        px, py = xs + 0.5, ys + 0.5
        a = ((y1 - y2) * (px - x2) + (x2 - x1) * (py - y2)) / den
        b = ((y2 - y0) * (px - x2) + (x0 - x2) * (py - y2)) / den
        c = 1 - a - b
        inside = (a >= -1e-6) & (b >= -1e-6) & (c >= -1e-6)
        depth = a * z0 + b * z1 + c * z2
        u = a * uvs[0][0] + b * uvs[1][0] + c * uvs[2][0]
        v = a * uvs[0][1] + b * uvs[1][1] + c * uvs[2][1]
        ui = np.clip(u.astype(int), 0, tex.shape[1] - 1)
        vi = np.clip(v.astype(int), 0, tex.shape[0] - 1)
        texel = tex[vi, ui]
        alpha = texel[..., 3] / 255.0
        zs = self.z[ya:yb + 1, xa:xb + 1]
        bias = 0.02 if emissive else 0.0
        ok = inside & (alpha > 0.02) & (depth - bias <= zs)
        col = texel[..., :3] * (1.0 if emissive else shade)
        dst = self.rgb[ya:yb + 1, xa:xb + 1]
        al = alpha[..., None]
        dst[ok] = (col * al + dst * (1 - al))[ok]
        if not emissive:
            zs[ok & (alpha > 0.5)] = depth[ok & (alpha > 0.5)]


# What the user wears in game (their screenshots): a dark robe over the body, the legs and the upper arms.
ROBE = [((-4, 0, -2), (8, 12, 4)), ((-4, 12, -2), (4, 11, 4)), ((0, 12, -2), (4, 11, 4)),
        ((-8, 0, -2), (4, 5, 4)), ((4, 0, -2), (4, 5, 4))]


def render(skin, marks, horn, horn_tex, yaw, pitch, scale, size, robe=False, dy=-3.0):
    w, h = size
    cv = Canvas(w, h, (96, 132, 190))
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def proj(p):
        x, y, z = p
        x, z = x * cy - z * sy, x * sy + z * cy
        y, z = y * cp - z * sp, y * sp + z * cp
        return (w / 2 + x * scale, h * 0.5 + (y + dy) * scale, z)

    sk = np.asarray(skin.convert("RGBA"), np.float32)
    mk = np.asarray(marks.convert("RGBA"), np.float32)
    ks, km = skin.size[0] / 64.0, marks.size[0] / 64.0
    tris = []
    for i, (mn, size3, uv, g) in enumerate(BOXES):
        tris += [(t, i % 2) for t in box_tris(mn, size3, uv, g)]
    for outer in (0, 1):
        for (pts, uvs, shade), o in tris:
            if o == outer:
                cv.tri([proj(p) for p in pts], [(u * ks, v * ks) for u, v in uvs], sk, shade)
    if robe:
        cloth = np.zeros((1, 1, 4), np.float32)
        cloth[0, 0] = (34, 36, 62, 255)
        for mn, size3 in ROBE:
            for pts, uvs, shade in box_tris(mn, size3, (0, 0), 0.6):
                cv.tri([proj(p) for p in pts], [(0, 0)] * 3, cloth, shade)
    if horn:
        ht = np.asarray(horn_tex.convert("RGBA"), np.float32)
        for pts, uvs, shade in horn:
            cv.tri([proj(p) for p in pts], uvs, ht, shade)
    for (pts, uvs, shade), o in tris:
        if o == 0:
            cv.tri([proj(p) for p in pts], [(u * km, v * km) for u, v in uvs], mk, 1.0, emissive=True)
    return Image.fromarray(np.clip(cv.rgb, 0, 255).astype(np.uint8))


# Stage 3 eye (user 2026-11-12): one real dojutsu eye pasted from the eye textures, same 2048 layout (32 px a unit):
# Boruto's right eye = ShinobiCraft's Byakugan, Kawaki's left eye = our Kokugan (Isshiki's). Box without the brow.
EYES = {"boruto": ("byakugan", (286, 400, 360, 452)), "kawaki": ("kokugan", (414, 400, 494, 452))}
EYE_SRC = {"byakugan": os.path.join(HERE, "ref/byakuganhelmet.png"),
           "kokugan": os.path.join(ROOT, "res/assets/ninjatools/textures/kokugan_helmet.png")}


# User 2026-11-12: "the old textures werent that bad" - Stage 2 and 3 use the BorutoMod Addon's marks again
# (kept in old/karma-before-4.263.0); Stage 1 stays the pixel seal on the hand; Stage 3 adds the eye (and the horn).
OLD_MARKS = os.path.join(ROOT, "old/karma-before-4.263.0/karma_%s.png")


def right_arm(big):
    """User 2026-11-12: the mark on the RIGHT arm (the Senju one), over the bandages. Whatever is on the left arm moves
    there mirrored (each face flipped: left strip inner,front,outer,back -> right strip outer,front,inner,back), onto
    both the base arm and the sleeve (the bandage is drawn on the sleeve, the marks layer after it)."""
    k = big.width // 64

    def box(u, v, w, h):
        return (u * k, v * k, (u + w) * k, (v + h) * k)

    out = big.copy()
    for base in ((40, 16), (40, 32)):
        out.paste(Image.new("RGBA", (16 * k, 16 * k), (0, 0, 0, 0)), (base[0] * k, base[1] * k))
    moved = Image.new("RGBA", (16 * k, 16 * k), (0, 0, 0, 0))
    for src in ((32, 48), (48, 48)):
        part = big.crop(box(src[0], src[1], 16, 16))
        moved.alpha_composite(part)
        out.paste(Image.new("RGBA", (16 * k, 16 * k), (0, 0, 0, 0)), (src[0] * k, src[1] * k))
    right = Image.new("RGBA", (16 * k, 16 * k), (0, 0, 0, 0))
    # left (inner 0, front 4, outer 8, back 12) -> right (outer 0, front 4, inner 8, back 12)
    for lu, ru in ((8, 0), (4, 4), (0, 8), (12, 12)):
        face = moved.crop((lu * k, 4 * k, (lu + 4) * k, 16 * k)).transpose(Image.FLIP_LEFT_RIGHT)
        right.alpha_composite(face, (ru * k, 4 * k))
    for u in (4, 8):   # top, bottom
        face = moved.crop((u * k, 0, (u + 4) * k, 4 * k)).transpose(Image.FLIP_LEFT_RIGHT)
        right.alpha_composite(face, (u * k, 0))
    # Plus anything already on the right arm (Boruto's own seal).
    right.alpha_composite(big.crop(box(40, 16, 16, 16)))
    right.alpha_composite(big.crop(box(40, 32, 16, 16)))
    out.alpha_composite(right, (40 * k, 16 * k))
    out.alpha_composite(right, (40 * k, 32 * k))
    return out


def with_eye(im, who, stage):
    """Up to 2048 (nearest, so the pixel art stays sharp); Stage 3 gets the eye."""
    if stage >= 2:
        big = Image.open(OLD_MARKS % who).convert("RGBA")
    else:
        big = im.resize((2048, 2048), Image.NEAREST)
    big = right_arm(big)
    if stage >= 3:
        src, box = EYES[who]
        big.alpha_composite(Image.open(EYE_SRC[src]).convert("RGBA").crop(box), box[:2])
    return big


def main():
    made = {}
    for who, fn in (("boruto", boruto), ("kawaki", kawaki)):
        for stage in (1, 2, 3):
            im = with_eye(fn(stage), who, stage)
            made[(who, stage)] = im
            im.save(os.path.join(TEX, "karma_%s_%d.png" % (who, stage)))
        horn_texture(who).save(os.path.join(TEX, "karma_horn_%s.png" % who))
    skin = Image.open(os.path.join(HERE, "ref/user_skin.png"))
    cell = (300, 470)
    sheet = Image.new("RGB", (cell[0] * 6, cell[1] * 2 + 40), (30, 31, 36))
    d = ImageDraw.Draw(sheet)
    for row, who in enumerate(("boruto", "kawaki")):
        side = 30 if who == "boruto" else -30
        # (stage, yaw, pitch, scale, robe, head only, caption)
        views = [(1, side, -6, 11, False, False, "Stage 1"), (2, side, -6, 11, False, False, "Stage 2"),
                 (3, side, -6, 11, False, False, "Stage 3"), (3, 0, 8, 11, True, False, "Stage 3, your robe, from below"),
                 (3, 0, -4, 24, False, True, "Stage 3 face"), (3, side * 2.2, -8, 24, False, True, "Stage 3 side")]
        for col, (stage, yaw, pitch, scale, robe, head, cap) in enumerate(views):
            horn = horn_tris(who) if stage == 3 else None
            im = render(skin, made[(who, stage)], horn, horn_texture(who), yaw, pitch, scale, cell, robe,
                        dy=8.0 if head else -1.0)
            sheet.paste(im, (col * cell[0], row * cell[1] + 40))
            d.text((col * cell[0] + 8, row * cell[1] + 46), "%s - %s" % (who.capitalize(), cap), fill=(255, 255, 255))
    d.text((10, 12), "Karma look, redo (offline preview on your skin). Marks are on skin only: clothes cover them.", fill=(255, 255, 255))
    sheet.save(OUT)
    print(OUT)


if __name__ == "__main__":
    if "java" in sys.argv:
        java()
    else:
        main()
