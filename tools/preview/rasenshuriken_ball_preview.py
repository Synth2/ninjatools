"""Offline preview of the plain Rasenshuriken ball as a bright white four-armed pinwheel (user reference: Rasenshuriken seen
from above, fat curved white arms with dark gaps, small cyan core, thin translucent rim). Usage: python3 rasenshuriken_ball_preview.py out.png"""
import math, sys
from PIL import Image, ImageDraw, ImageFilter

S = 420

def arm(base, R, steps=14, sweep=1.0, hw_max=0.80):
    left, right = [], []
    for i in range(steps + 1):
        t = i / steps
        r = R * (0.10 + 0.90 * t)
        th = base + sweep * t
        hw = hw_max * (0.12 + 0.88 * math.sin(min(1, t * 1.5) * math.pi / 2))
        left.append((r, th + hw * 0.55)); right.append((r, th - hw * 0.45))
    return left, right

def frame(spin, blades=1.0):
    img = Image.new('RGBA', (S, S), (176, 108, 66, 255))
    d = ImageDraw.Draw(img, 'RGBA')
    for k in range(30):
        x = (k * 97) % S; y = (k * 53) % S
        d.ellipse([x - 22, y - 16, x + 22, y + 16], fill=(150, 90, 55, 70))
    c = S / 2; R = 150 * blades
    layer = Image.new('RGBA', (S, S), (0, 0, 0, 0)); ld = ImageDraw.Draw(layer, 'RGBA')
    # soft cyan glow
    for i in range(30, 0, -1):
        rr = R * 0.5 * i / 30
        ld.ellipse([c - rr, c - rr, c + rr, c + rr], fill=(150, 235, 255, int(9 + 4 * (30 - i) / 30)))
    for k in range(4):
        base = spin + k * math.pi / 2
        L, Rt = arm(base, R)
        pl = lambda p: (c + p[0] * math.cos(p[1]), c - p[0] * math.sin(p[1]))
        a_l, a_r = L[-1][1], Rt[-1][1]
        cap = [pl((R, a_l + (a_r - a_l) * j / 8)) for j in range(9)]
        poly = [pl(p) for p in L] + cap + [pl(p) for p in reversed(Rt)]
        ld.polygon(poly, fill=(255, 255, 255, 235))
        ld.line([pl(p) for p in L], fill=(255, 255, 255, 255), width=3)
        ld.line([pl(p) for p in Rt], fill=(235, 248, 255, 200), width=2)
    # rim
    ld.ellipse([c - R * 1.07, c - R * 1.07, c + R * 1.07, c + R * 1.07], outline=(190, 225, 255, 150), width=3)
    ld.ellipse([c - R * 1.12, c - R * 1.12, c + R * 1.12, c + R * 1.12], outline=(170, 210, 255, 70), width=2)
    # core
    ld.ellipse([c - R * 0.17, c - R * 0.17, c + R * 0.17, c + R * 0.17], fill=(90, 205, 255, 235))
    layer = layer.filter(ImageFilter.GaussianBlur(1.1))
    return Image.alpha_composite(img, layer).convert('RGB')

if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else 'ball_preview.png'
    sheet = Image.new('RGB', (S * 4, S))
    for i, (sp, bl) in enumerate([(0.2, 0.45), (0.5, 0.75), (0.9, 1.0), (1.5, 1.0)]):
        sheet.paste(frame(sp, bl), (i * S, 0))
    sheet.save(out); print('wrote', out)
