"""Black-flame Kirin texture: ShinobiCraft's dragon_lightning.png (its Kirin's), alpha kept, its lightning turned to
Amaterasu's black fire - the bright strokes a dark ember purple-red, everything else near black.
Writes res/assets/ninjatools/textures/entity/black_kirin.png.

Run: python3 -I tools/black_kirin.py
"""
import glob
import io
import os
import zipfile

from PIL import Image

here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
jar = glob.glob(os.path.expanduser("~/Documents/curseforge/minecraft/Instances/e (1)/mods/*shinobicraft*.jar"))[0]
src = Image.open(io.BytesIO(zipfile.ZipFile(jar).read("assets/narutomod/textures/dragon_lightning.png"))).convert("RGBA")
out = Image.new("RGBA", src.size)
sp, op = src.load(), out.load()
dark, ember = (6, 2, 10), (95, 18, 70)
for y in range(src.height):
    for x in range(src.width):
        r, g, b, a = sp[x, y]
        f = ((r + g + b) / 765.0) ** 2
        op[x, y] = tuple(int(d + (e - d) * f) for d, e in zip(dark, ember)) + (a,)
out.save(os.path.join(here, "res", "assets", "ninjatools", "textures", "entity", "black_kirin.png"))
print(src.size)
