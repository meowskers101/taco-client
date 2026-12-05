import math, random
from PIL import Image, ImageDraw, ImageFilter, ImageChops
SS = 4
N = 512 * SS
random.seed(7)
m = Image.new('L', (N, N), 0)
d = ImageDraw.Draw(m)
cx, cy = N // 2, int(N * 0.47)
R = int(N * 0.38)
# lettuce: scalloped dome of overlapping bumps along an arc above the opening
bumps = 13
for i in range(bumps):
    t = i / (bumps - 1)
    x = cx - R * 0.95 + t * R * 1.9
    h = math.sin(t * math.pi)                       # taller in the middle
    y = cy - R * 0.05 - h * R * 0.30
    rr = R * (0.15 + 0.06 * h) * (0.9 + 0.2 * random.random())
    d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=255)
d.rectangle([cx - R * 0.97, cy - R * 0.25, cx + R * 0.97, cy], fill=255)
# shell
d.pieslice([cx - R, cy - R, cx + R, cy + R], 0, 180, fill=255)

c = Image.new('L', (N, N), 0)
cd = ImageDraw.Draw(c)
w = int(R * 0.05)
# rim edge of the folded tortilla
cd.line([cx - R * 1.01, cy, cx + R * 1.01, cy], fill=255, width=w)
# inner fold crescent
cd.arc([cx - R * 0.80, cy - R * 0.80, cx + R * 0.80, cy + R * 0.80], 8, 172, fill=255, width=w)
# lettuce leaf veins: small arcs inside the bumps
for i in range(1, bumps - 1, 2):
    t = i / (bumps - 1)
    x = cx - R * 0.95 + t * R * 1.9
    h = math.sin(t * math.pi)
    y = cy - R * 0.05 - h * R * 0.30
    rr = R * 0.09
    cd.arc([x - rr, y - rr, x + rr, y + rr], 200, 340, fill=255, width=int(w * 0.6))
# tomato cubes in the filling
for fx in (-0.55, -0.12, 0.33, 0.70):
    bx = cx + fx * R
    by = cy - R * 0.13
    s = R * 0.055
    cd.rounded_rectangle([bx - s, by - s, bx + s, by + s], radius=s * 0.35, fill=255)
# a few toasted speckles on the shell, between fold and rim
for _ in range(9):
    a = math.radians(random.uniform(20, 160))
    r = R * random.uniform(0.86, 0.93)
    px, py = cx + math.cos(a) * r, cy + math.sin(a) * r
    s = R * 0.018
    cd.ellipse([px - s, py - s, px + s, py + s], fill=255)

alpha = ImageChops.subtract(m, c).rotate(-10, resample=Image.BICUBIC, center=(N // 2, N // 2))
alpha = alpha.resize((512, 512), Image.LANCZOS)
logo = Image.merge('RGBA', (Image.new('L', (512, 512), 255),) * 3 + (alpha,))
logo.save('jump_circle_logo.png')

G = 768
ga = Image.new('L', (G, G), 0)
ga.paste(alpha, (128, 128))
blur = ga.filter(ImageFilter.GaussianBlur(30)).point(lambda v: min(190, int(v * 1.15)))
ga = ImageChops.lighter(blur, ga.point(lambda v: int(v * 0.87)))
Image.merge('RGBA', (Image.new('L', (G, G), 255),) * 3 + (ga,)).save('jump_circle_logo_glow.png')
for f in ('jump_circle_logo', 'jump_circle_logo_glow'):
    im = Image.open(f + '.png')
    bg = Image.new('RGBA', im.size, (30, 30, 30, 255))
    bg.alpha_composite(im)
    bg.convert('RGB').save(f + '_view.png')
print(alpha.getbbox())
