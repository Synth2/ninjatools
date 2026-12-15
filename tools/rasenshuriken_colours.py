"""Lava and Magnet Release Rasenshuriken textures: ShinobiCraft's own rasenshuriken.png (read from its jar) in the
Naruto Expansion addon's colours, keeping its alpha (the shape). The solid core is a lighter shade than the blades.
Written to res/assets/ninjatools/textures/entity/{lava,magnet}_rasenshuriken.png; RasenshurikenColours swaps them in.

Run: python3 -I tools/rasenshuriken_colours.py
"""
import glob
import io
import os
import zipfile

from PIL import Image

COLOURS = {"lava": ((255, 74, 18), (255, 176, 64)), "magnet": ((30, 155, 255), (184, 244, 255))}

here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
jar = glob.glob(os.path.expanduser("~/Documents/curseforge/minecraft/Instances/e (1)/mods/*shinobicraft*.jar"))[0]
src = Image.open(io.BytesIO(zipfile.ZipFile(jar).read("assets/narutomod/textures/rasenshuriken.png"))).convert("RGBA")
for name, (blade, core) in COLOURS.items():
    out = Image.new("RGBA", src.size)
    px, op = src.load(), out.load()
    for y in range(src.height):
        for x in range(src.width):
            a = px[x, y][3]
            op[x, y] = (core if a > 230 else blade) + (a,)
    path = os.path.join(here, "res", "assets", "ninjatools", "textures", "entity", name + "_rasenshuriken.png")
    out.save(path)
    print(path)
