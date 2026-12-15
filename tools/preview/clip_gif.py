"""Looping GIF grid of PlayerAnimator clips (charge -> release sequences) from the player's 3rd-person camera.
Run: python3 -I tools/preview/clip_gif.py out.gif <file.json>:<clipA+clipB+...>[=label] ...  (uses clip_preview.py)"""
import json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image, ImageDraw
import clip_preview as cp

HOLD = 6.0      # ticks held between/after clips
CHARGE = 10.0   # ticks a charge_ clip is held
STEP = 0.5      # ticks per gif frame (gif shows 2 frames per tick = real speed at 25ms... see duration)

def build(spec):
    path, rest = spec.split(":", 1)
    label = rest.split("=")[1] if "=" in rest else rest
    data = json.load(open(path))["animations"]
    seq = []
    for n in rest.split("=")[0].split("+"):
        c = data[n]
        ln = float(c.get("animation_length", 1)) * 20
        seq.append((c, ln, max(ln, CHARGE) if n.startswith("charge") else ln))
    return label, seq

def pose(seq, t):
    for c, ln, dur in seq:
        if t < dur:
            return cp.pose_at(c, min(t, ln))
        t -= dur
    c, ln, _ = seq[-1]
    return cp.pose_at(c, ln)

def main():
    out, specs = sys.argv[1], [build(s) for s in sys.argv[2:]]
    lengths = [sum(d for _, _, d in seq) + HOLD for _, seq in specs]
    total = max(lengths)
    cols = 4
    W = 230
    rows = (len(specs) + cols - 1) // cols
    frames = []
    t = 0.0
    while t < total:
        sheet = Image.new("RGB", (W * cols, (W + 16) * rows), (255, 255, 255))
        d = ImageDraw.Draw(sheet)
        for i, ((label, seq), ln) in enumerate(zip(specs, lengths)):
            tt = t % ln
            faces, sword = cp.world(pose(seq, tt))
            trail = []
            last = None
            for k in range(8):
                _, sw = cp.world(pose(seq, max(0.0, tt - 2.0 + k * 0.25)))
                if last is not None:
                    trail.append((last, sw[1]))
                last = sw[1]
            img = cp.view(faces, sword, 155, 18, trail, size=W, scale=4.6)
            x, y = (i % cols) * W, (i // cols) * (W + 16)
            sheet.paste(img, (x, y + 16))
            d.text((x + 4, y + 2), "%d. %s" % (i + 1, label), fill=(0, 0, 0))
        frames.append(sheet)
        t += STEP
    # real time: one tick = 50 ms -> STEP 0.5 tick = 25 ms; gif minimum reliable ~20ms, use 50ms per frame at half speed
    frames[0].save(out, save_all=True, append_images=frames[1:], duration=int(50 * STEP * 2), loop=0)
    print(out, len(frames), "frames (half speed)")

if __name__ == "__main__":
    main()
