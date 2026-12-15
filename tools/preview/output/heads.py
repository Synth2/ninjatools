import sys; sys.path.insert(0, '/home/homer/Documents/ninjatools-src/tools/preview')
sys.argv = ['x', sys.argv[1], sys.argv[2]]
import ten_tails_forms as F, tex_render as tr
from PIL import Image
rows = [[(F.head, F.oh, 1), (F.eyes, F.oh, 1), (F.crown, F.oh, 1), (F.obito_hair(), F.HAIR, 1)],
        [(F.head, F.HELM, 1), (F.eyes, F.HELM, 1), (F.third, F.HELM, 1), (F.horn_left + F.mirror_x(F.horn_left), F.HELM, 1), (F.madara_mane(), F.HAIR, 1)]]
sheet = Image.new('RGB', (4 * 260, 2 * 300))
for r, layers in enumerate(rows):
    for c, yaw in enumerate((0, 40, 90, 180)):
        sheet.paste(tr.draw(layers, yaw, pitch=8, scale=11, size=(260, 300), centre=(0, -1, 0)), (c * 260, r * 300))
sheet.save(sys.argv[3] if len(sys.argv) > 3 else '/home/homer/Pictures/ninjatools-previews/ten_tails_heads.png')
