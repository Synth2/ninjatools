"""Dojutsu slots preview (EyeSlotsClient): the face as the Eyes layer draws it, from the real eye textures - the right
half of the face (u 8-12 of the 64x16 eye layout, the player's right eye) from the Right-slot eye, the left half
(u 12-16) from the Left one, head face + hat face over the skin's face; a plucked side = dark 2x1 socket on face row 4;
and the screen with a missing left eye (dark edge, 45% wide, alpha 235*k^2 over 30 steps).

Run: python3 -I tools/preview/eyeslots_preview.py <steve.png> out.png
"""
import os
import sys

from PIL import Image, ImageDraw

TEX = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "res/assets/ninjatools/textures")
S = 24  # pixels per skin pixel in the picture
FACE = 8 * S


def face_of_skin(skin):
    return skin.crop((8, 8, 16, 16)).convert("RGBA"), skin.crop((40, 8, 48, 16)).convert("RGBA")


def eye_half(name, left_side, hat=False, highlight=False):
    """The face of an eye texture (64x16 layout) at FACE px, only one half kept (full texture detail, as in game)."""
    im = Image.open(os.path.join(TEX, name)).convert("RGBA")
    k = im.size[0] / 64
    u, v = (24, 0) if highlight else (40 if hat else 8, 8)
    f = im.crop((int(u * k), int(v * k), int((u + 8) * k), int((v + 8) * k))).resize((FACE, FACE), Image.LANCZOS)
    out = Image.new("RGBA", (FACE, FACE))
    box = (FACE // 2, 0, FACE, FACE) if left_side else (0, 0, FACE // 2, FACE)
    out.paste(f.crop(box), box[:2])
    return out


def head(skin, right_eye, left_eye, miss_left=False, miss_right=False):
    face, hat = face_of_skin(skin)
    img = face.copy()
    img.alpha_composite(hat)
    img = img.resize((FACE, FACE), Image.NEAREST)
    for name, side in ((right_eye, False), (left_eye, True)):
        if name:
            img.alpha_composite(eye_half(name, side))
            img.alpha_composite(eye_half(name, side, hat=True))
            img.alpha_composite(eye_half(name, side, highlight=True))
    d = ImageDraw.Draw(img)
    px = FACE / 8
    # Socket: the quad covers x 1..3 / -3..-1 and y -4.2..-2.8 (face rows ~3.8-5.2).
    if miss_right and not right_eye:
        d.rectangle([1 * px, 3.8 * px, 3 * px, 5.2 * px], fill=(20, 5, 5, 255))
    if miss_left and not left_eye:
        d.rectangle([5 * px, 3.8 * px, 7 * px, 5.2 * px], fill=(20, 5, 5, 255))
    return img


def vignette(w, h, left=True):
    img = Image.new("RGB", (w, h), (110, 160, 210))
    d = ImageDraw.Draw(img)
    d.rectangle([0, h * 0.6, w, h], fill=(90, 140, 60))
    over = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    od = ImageDraw.Draw(over)
    band = w * 45 // 100
    for i in range(30):
        k = 1 - i / 30
        a = int(235 * k * k)
        x0, x1 = band * i // 30, band * (i + 1) // 30
        if left:
            od.rectangle([x0, 0, x1, h], fill=(0, 0, 0, a))
    img = img.convert("RGBA")
    img.alpha_composite(over)
    ImageDraw.Draw(img).text((w // 2 - 4, h // 2 - 6), "+", fill=(255, 255, 255))
    return img


def main():
    skin = Image.open(sys.argv[1]).convert("RGBA")
    panels = [
        (head(skin, "itachi_mangekyo_helmet.png", "itachi_mangekyo_helmet.png"), "Today: one eye, both sides (Itachi MS)"),
        (head(skin, "sasuke_rinnegan_helmet.png", "madara_ems_helmet.png"), "Slots: Right = Rinnegan, Left = EMS"),
        (head(skin, "shisui_mangekyo_helmet.png", None), "Right = Shisui MS, Left empty (normal eye)"),
        (head(skin, "itachi_mangekyo_helmet.png", None, miss_left=True), "Right = Itachi MS, Left PLUCKED (socket)"),
    ]
    pw, ph = 8 * S, 8 * S + 30
    vig = vignette(4 * pw + 30, 260)
    sheet = Image.new("RGB", (4 * pw + 30, ph + 40 + vig.size[1]), (24, 24, 30))
    d = ImageDraw.Draw(sheet)
    for i, (img, label) in enumerate(panels):
        x = i * (pw + 10)
        sheet.paste(img, (x, 0), img)
        d.text((x + 2, 8 * S + 8), label, fill=(255, 255, 255))
    sheet.paste(vig.convert("RGB"), (0, ph + 30))
    d.text((6, ph + 14), "Your screen with a plucked LEFT eye: dark edge on the left (heals after 5 min or when an eye goes in)",
           fill=(255, 200, 120))
    sheet.save(sys.argv[2])
    print(sys.argv[2])


if __name__ == "__main__":
    main()
