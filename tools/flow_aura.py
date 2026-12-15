"""Flow aura sprite from the user's reference (tools/ref/flow_aura_ref.png): premultiplied for additive drawing
(black = nothing), softened so the jagged outline doesn't show, faded out toward the edges."""
import math
from PIL import Image, ImageFilter

SRC = "tools/ref/flow_aura_ref.png"
OUT = "res/assets/ninjatools/textures/entity/flow_aura.png"
W, H = 256, 512
im = Image.open(SRC).convert("RGBA").resize((W, H), Image.LANCZOS)
px = im.load()
out = Image.new("RGB", (W, H))
op = out.load()
for y in range(H):
    for x in range(W):
        r, g, b, a = px[x, y]
        # soft capsule falloff: 1 inside, to 0 at the sprite's edge
        nx = (x + 0.5) / W * 2 - 1
        ny = (y + 0.5) / H * 2 - 1
        d = math.sqrt(nx * nx + max(0.0, abs(ny) * 2 - 1) ** 2) if abs(ny) > 0.5 else abs(nx)
        edge = max(0.0, min(1.0, (1.0 - d) / 0.25))
        k = a / 255 * edge
        op[x, y] = (int(r * k), int(g * k), int(b * k))
out = out.filter(ImageFilter.GaussianBlur(1.5))
out.save(OUT)
print("wrote", OUT)
