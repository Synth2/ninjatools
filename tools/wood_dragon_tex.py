"""wood_dragon_tex.py <dragon_gray.png> <woodblock.png> <out.png>: ShinobiCraft's dragon texture recoloured as dark wood (bark grain)."""
import sys
from PIL import Image
gray = Image.open(sys.argv[1]).convert('RGBA')
wood = Image.open(sys.argv[2]).convert('RGBA')
out = Image.new('RGBA', gray.size, (0, 0, 0, 0))
W, H = gray.size
for y in range(H):
    for x in range(W):
        r, g, b, a = gray.getpixel((x, y))
        if a == 0:
            continue
        L = (r + g + b) / 765.0
        if L > 0.8 and 16 <= y < 32 and 16 <= x < 32:   # the eye slits on the face: white, glow yellow in game
            out.putpixel((x, y), (255, 255, 255, a))
            continue
        if L > 0.88 and y >= 40:   # teeth: old bone
            out.putpixel((x, y), (214, 204, 178, a))
            continue
        br, bg, bb, _ = wood.getpixel((x % 64, 16 + (y // 2) % 16))   # the bark strip, stretched along the grain
        k = 0.35 + L * 0.95
        # darker, slightly grey-green like the anime's dragon
        out.putpixel((x, y), (min(255, int(br * k * 0.78)), min(255, int(bg * k * 0.80)), min(255, int(bb * k * 0.78)), a))
out.save(sys.argv[3])
