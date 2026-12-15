"""The Yata Mirror: shinobiaddon's (1.12) model and texture, its grey texture tinted Itachi's Susanoo orange
(a gradient from deep red to warm orange, around CanonColors' Itachi FF4A1C).
Writes res/assets/ninjatools/textures/item/yata_mirror.png and models/item/yata_mirror.json.

Run: python3 -I tools/yata_mirror.py
"""
import io
import json
import os
import zipfile

from PIL import Image

here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
jar = zipfile.ZipFile(os.path.expanduser("~/Documents/curseforge/minecraft/Instances/AHZNB/mods/shinobiaddon-1.3.0.jar"))
src = Image.open(io.BytesIO(jar.read("assets/shinobiaddon/textures/items/yata_mirror.png"))).convert("RGBA")
# Grey to Itachi's Susanoo orange (CanonColors' FF4A1C): the darker greys a deep red, the lightest a warm orange.
dark, light = (150, 30, 12), (255, 140, 60)
out = Image.new("RGBA", src.size)
sp, op = src.load(), out.load()
lums = [sum(sp[x, y][:3]) / 765.0 for y in range(src.height) for x in range(src.width) if sp[x, y][3] > 0]
lo, hi = min(lums), max(lums)
for y in range(src.height):
    for x in range(src.width):
        r, g, b, a = sp[x, y]
        f = ((r + g + b) / 765.0 - lo) / max(1e-6, hi - lo)
        op[x, y] = tuple(int(d + (l - d) * f) for d, l in zip(dark, light)) + (a,)
out.save(os.path.join(here, "res", "assets", "ninjatools", "textures", "item", "yata_mirror.png"))

model = json.loads(jar.read("assets/shinobiaddon/models/custom/yata_mirror.json"))
model.pop("groups", None)
model["textures"] = {"layer0": "ninjatools:item/yata_mirror", "particle": "ninjatools:item/yata_mirror"}
# Its texture is see-through in places (chakra): drawn translucent (Forge's render_type), not cut out.
model["render_type"] = "minecraft:translucent"
with open(os.path.join(here, "res", "assets", "ninjatools", "models", "item", "yata_mirror.json"), "w") as f:
    json.dump(model, f, indent=1)
print("done")
