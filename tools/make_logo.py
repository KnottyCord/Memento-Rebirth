# Draws the Memento Rebirth logo: four photo-album corner mounts (how prints were kept) holding a
# sun on the water (rebirth), white and amber on a lagoon teal tile. Same shapes as the web mark
# (app/src/main/assets/ui/icon.svg), on its 64-unit grid.
# usage: python tools/make_logo.py   (needs Pillow; writes the app's logo.png)
from PIL import Image, ImageDraw
import math, os

TEAL, WHITE, SUN = (11, 122, 117), (255, 255, 255), (247, 178, 74)
OUT_PX, S = 512, 4                    # draw 4x bigger, then shrink: smooth edges
K = OUT_PX * S / 64                   # one grid unit in pixels


def px(x, y, scale=.7, off=9.6):      # the mark sits at 70% in the middle of the tile
    return ((off + x * scale) * K, (off + y * scale) * K)


def corner(cx, cy, sx, sy):
    """One mount: a right triangle whose outer corner is rounded (radius 5), legs 16 and 15."""
    pts = [(cx, cy + sy * 15)]
    for i in range(13):               # the rounded corner, quarter circle around (cx+5sx, cy+5sy)
        a = math.pi / 2 * i / 12
        pts.append((cx + sx * (5 - 5 * math.cos(a)), cy + sy * (5 - 5 * math.sin(a))))
    pts.append((cx + sx * 16, cy))
    return [px(x, y) for x, y in pts]


img = Image.new('RGBA', (OUT_PX * S,) * 2, (0, 0, 0, 0))
d = ImageDraw.Draw(img)
d.rounded_rectangle((0, 0, OUT_PX * S - 1, OUT_PX * S - 1), radius=14.5 * K, fill=TEAL)
for cx, cy, sx, sy in ((5, 12, 1, 1), (59, 12, -1, 1), (5, 52, 1, -1), (59, 52, -1, -1)):
    d.polygon(corner(cx, cy, sx, sy), fill=WHITE)
# Sun: half disc on the horizon at y=34, radius 10.5, then two reflection bars
(x0, y0), (x1, y1) = px(21.5, 23.5), px(42.5, 44.5)
d.pieslice((x0, y0, x1, y1), 180, 360, fill=SUN)
for x, y, w in ((24.5, 36.9, 15), (28.5, 40.9, 7)):
    (a, b), (c, e) = px(x, y), px(x + w, y + 2.2)
    d.rounded_rectangle((a, b, c, e), radius=(e - b) / 2, fill=SUN)

out = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'res', 'drawable-nodpi', 'logo.png')
os.makedirs(os.path.dirname(out), exist_ok=True)
img.resize((OUT_PX, OUT_PX), Image.LANCZOS).save(out)
print('wrote', os.path.normpath(out))
