"""Wind texture for the Gunbai Tornado's drawn funnel (TornadoClient): white, see-through, thin broken streaks running
across (u = round the funnel), soft at their ends; tileable both ways. Tinted in code."""
import math, random
from PIL import Image

N = 128
OUT = "res/assets/ninjatools/textures/entity/wind_streaks.png"
random.seed(11)
a = [[0.0] * N for _ in range(N)]
for _ in range(90):
    y0 = random.uniform(0, N)
    x0 = random.uniform(0, N)
    length = random.uniform(25, 80)
    thick = random.uniform(0.5, 1.6)
    peak = random.uniform(0.35, 1.0)
    for i in range(int(length)):
        t = i / length
        b = peak * math.sin(t * math.pi) ** 0.8
        x = int(x0 + i) % N
        yc = y0 + math.sin(t * 2.5) * 1.2
        for dy in range(-3, 4):
            y = int(math.floor(yc)) + dy
            d = abs(y + 0.5 - yc)
            a[y % N][x] += b * math.exp(-(d / thick) ** 2)
img = Image.new("RGBA", (N, N))
px = img.load()
for y in range(N):
    for x in range(N):
        v = min(1.0, a[y][x])
        px[x, y] = (255, 255, 255, int(255 * min(1.0, 0.1 + v * 0.9)) if v > 0.02 else int(255 * 0.06))
img.save(OUT)
print("wrote", OUT)
