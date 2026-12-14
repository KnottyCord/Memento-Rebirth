# Draws the Memento Rebirth logo: a picture frame with a sunrise (rebirth) inside.
# usage: python tools/make_logo.py   (needs Pillow; writes the app's logo.png)
from PIL import Image, ImageDraw
import math, os

S = 4          # draw 4x bigger, then shrink: smooth edges
N = 512 * S
GOLD, SUN, SKY_TOP, SKY_LOW = (214, 170, 92), (255, 196, 92), (38, 52, 92), (232, 122, 84)

img = Image.new('RGBA', (N, N), (0, 0, 0, 0))
d = ImageDraw.Draw(img)

# Sky gradient inside the frame
m, r = 40 * S, 56 * S                      # frame margin and corner radius
inner = (m + 26 * S, m + 26 * S, N - m - 26 * S, N - m - 26 * S)
sky = Image.new('RGBA', (N, N))
sd = ImageDraw.Draw(sky)
for y in range(N):
    t = min(1, max(0, (y - inner[1]) / (inner[3] - inner[1])))
    sd.line([(0, y), (N, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip(SKY_TOP, SKY_LOW)) + (255,))
mask = Image.new('L', (N, N), 0)
ImageDraw.Draw(mask).rounded_rectangle(inner, radius=r - 20 * S, fill=255)
img.paste(sky, (0, 0), mask)

# Rising sun on the horizon, with rays
cx, hy = N // 2, round(inner[1] + (inner[3] - inner[1]) * 0.68)
sun = 104 * S
for i in range(1, 8):          # skip the two flat rays on the horizon
    a = math.radians(180 + 22.5 * i)
    x1, y1 = cx + math.cos(a) * (sun + 26 * S), hy + math.sin(a) * (sun + 26 * S)
    x2, y2 = cx + math.cos(a) * (sun + 78 * S), hy + math.sin(a) * (sun + 78 * S)
    d.line([(x1, y1), (x2, y2)], fill=SUN, width=16 * S)
d.pieslice((cx - sun, hy - sun, cx + sun, hy + sun), 180, 360, fill=SUN)
d.rectangle((inner[0], hy, inner[2], inner[3]), fill=(24, 30, 52))   # ground below the horizon
d.line([(inner[0], hy), (inner[2], hy)], fill=GOLD, width=8 * S)
img.paste(Image.new('RGBA', (N, N), (0, 0, 0, 0)), (0, 0), Image.eval(mask, lambda v: 255 - v))

# The frame itself
d.rounded_rectangle((m, m, N - m, N - m), radius=r, outline=GOLD, width=26 * S)

out = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'res', 'drawable-nodpi', 'logo.png')
os.makedirs(os.path.dirname(out), exist_ok=True)
img.resize((512, 512), Image.LANCZOS).save(out)
print('wrote', os.path.normpath(out))
