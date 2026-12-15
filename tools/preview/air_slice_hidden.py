"""4.302 Celestial Air Slice HIDDEN passes (user: "the character completely disappears and there's only the yellow
lines"): same as air_slice_fly.py, but during the 9 passes you are not drawn (no body, no golden afterimage); you show
again for the final strike. Sheet: before / now (your third person) / now (side view) at a few ticks + a gif of "now".
Run: python3 -I tools/preview/air_slice_hidden.py out.png
"""
import os, sys
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.dirname(HERE))
import air_slice_fly as af


def hidden_state(tick):
    s = af.state(tick)
    if tick < 31:  # passes: hidden (the server shows you at appear)
        s["ghosts"] = []
        s["hidden"] = True
    return s


def main():
    out = sys.argv[1]
    W = 340
    ticks = (1.5, 4.0, 13.0, 22.5, 32.0)
    sheet = Image.new("RGB", (W * 3, (W + 20) * len(ticks) + 24), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    for i, lab in enumerate(("BEFORE (4.285): your third person", "NOW: your third person", "NOW: side view")):
        d.text((i * W + 6, 6), lab, fill=(0, 0, 0))
    for j, tick in enumerate(ticks):
        y = 24 + j * (W + 20)
        old = af.state(tick)
        new = hidden_state(tick)
        tp, fp, side = af.cams(old, W)
        hid = new.get("hidden", False)
        sheet.paste(af.draw(tp, old, W, True).convert("RGB"), (0, y + 20))
        sheet.paste(af.draw(tp, new, W, not hid).convert("RGB"), (W, y + 20))
        sheet.paste(af.draw(side, new, W, not hid).convert("RGB"), (2 * W, y + 20))
        phase = "pass %d" % (min(8, int(tick // af.FLY)) + 1) if tick < 27 else ("between" if tick < 31 else "final strike (shown again)")
        d.text((6, y + 4), "tick %.1f  %s" % (tick, phase), fill=(150, 0, 0))
    sheet.save(out)
    frames = []
    for fi in range(af.timeline() * af.FPT):
        tick = fi / af.FPT
        s = hidden_state(tick)
        tp, fp, side = af.cams(s, W)
        f = Image.new("RGB", (W * 2, W + 20), (255, 255, 255))
        fd = ImageDraw.Draw(f)
        for i, (cam, lab) in enumerate(((tp, "your third person"), (side, "side view"))):
            f.paste(af.draw(cam, s, W, not s.get("hidden", False)).convert("RGB"), (i * W, 20))
            fd.text((i * W + 4, 4), lab, fill=(0, 0, 0))
        fd.text((W * 2 - 90, 4), "tick %4.1f" % tick, fill=(150, 0, 0))
        frames.append(f.convert("P", palette=Image.ADAPTIVE, colors=128))
    dur = [25] * len(frames); dur[-1] = 1200
    gif = out.replace(".png", ".gif")
    frames[0].save(gif, save_all=True, append_images=frames[1:], duration=dur, loop=0)
    print(out, gif)


if __name__ == "__main__":
    main()
