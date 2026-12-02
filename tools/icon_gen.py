# -*- coding: utf-8 -*-
"""生成 Claude 大小姐（二次元）图标：珊瑚橙发色 + 星星发饰，多尺寸 PNG + ICO。"""
import math
import os
from PIL import Image, ImageDraw, ImageFont

S = 1024
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'icons')
os.makedirs(OUT, exist_ok=True)

CREAM = (255, 243, 234)
CORAL = (232, 160, 140)
HAIR = (217, 119, 87)       # Claude 珊瑚橙
HAIR_DARK = (184, 92, 62)
HAIR_LIGHT = (232, 148, 120)
SKIN = (255, 231, 214)
IRIS = (196, 92, 62)
IRIS_DARK = (140, 58, 38)
BLUSH = (255, 138, 150)
MOUTH = (200, 84, 96)
WHITE = (255, 255, 255)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def gradient(size):
    img = Image.new('RGB', (size, size), CREAM)
    d = ImageDraw.Draw(img)
    for y in range(size):
        d.line([(0, y), (size, y)], fill=lerp(CREAM, CORAL, y / size))
    return img


def rounded_mask(size, radius):
    m = Image.new('L', (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    return m


def star(d, cx, cy, r, fill, points=8):
    pts = []
    for i in range(points * 2):
        ang = math.pi / points * i - math.pi / 2
        rr = r if i % 2 == 0 else r * 0.34
        pts.append((cx + math.cos(ang) * rr, cy + math.sin(ang) * rr))
    d.polygon(pts, fill=fill)


def build():
    img = gradient(S)
    d = ImageDraw.Draw(img, 'RGBA')

    # 背景星屑
    star(d, 160, 200, 46, (255, 255, 255, 210))
    star(d, 860, 240, 34, (255, 255, 255, 180))
    star(d, 890, 810, 40, (255, 236, 226, 160))
    for (x, y, r) in [(150, 720, 14), (250, 850, 9), (800, 620, 10)]:
        d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 255, 255, 120))

    # 双马尾（后层）
    d.ellipse([40, 300, 330, 780], fill=HAIR_DARK)
    d.ellipse([694, 300, 984, 780], fill=HAIR_DARK)
    d.ellipse([90, 380, 300, 720], fill=HAIR)
    d.ellipse([724, 380, 934, 720], fill=HAIR)
    d.polygon([(150, 690), (240, 860), (320, 700)], fill=HAIR)
    d.polygon([(704, 700), (784, 860), (874, 690)], fill=HAIR)

    # 后发与脸
    d.ellipse([232, 150, 792, 830], fill=HAIR)
    d.ellipse([292, 250, 732, 790], fill=SKIN)

    # 刘海
    d.pieslice([232, 130, 792, 640], 180, 360, fill=HAIR)
    d.polygon([(330, 300), (430, 470), (300, 470)], fill=HAIR)
    d.polygon([(694, 300), (594, 470), (724, 470)], fill=HAIR)
    d.polygon([(500, 150), (560, 60), (590, 170)], fill=HAIR)

    # 腮红
    d.ellipse([330, 590, 430, 660], fill=(255, 138, 150, 110))
    d.ellipse([594, 590, 694, 660], fill=(255, 138, 150, 110))

    # 眼睛
    for cx in (412, 612):
        d.ellipse([cx - 78, 470, cx + 78, 640], fill=WHITE)
        d.ellipse([cx - 62, 495, cx + 62, 632], fill=IRIS)
        d.ellipse([cx - 62, 555, cx + 62, 632], fill=IRIS_DARK)
        d.ellipse([cx - 40, 505, cx - 4, 555], fill=WHITE)
        d.ellipse([cx + 18, 570, cx + 40, 596], fill=(255, 255, 255, 220))
        d.arc([cx - 80, 462, cx + 80, 560], 200, 340, fill=(120, 48, 32), width=10)

    # 眉毛
    d.arc([350, 420, 470, 480], 200, 340, fill=(150, 70, 50), width=8)
    d.arc([554, 420, 674, 480], 200, 340, fill=(150, 70, 50), width=8)

    # 小猫嘴
    d.arc([470, 640, 552, 700], 20, 160, fill=MOUTH, width=10)
    d.arc([470, 660, 552, 720], 20, 160, fill=MOUTH, width=10)

    # 星星发饰（Claude 星芒）
    star(d, 760, 370, 66, (255, 214, 102, 255))
    star(d, 760, 370, 40, WHITE)

    # 领口徽章
    d.rounded_rectangle([420, 790, 604, 880], radius=46, fill=(255, 255, 255, 235))
    star(d, 512, 835, 26, IRIS)

    img = img.convert('RGBA')
    img.putalpha(rounded_mask(S, 220))
    return img


master = build()
master.save(os.path.join(OUT, 'claude_chan_master.png'))
master.save(os.path.join(OUT, 'icon_master.png'))

for s in (256, 128, 64, 48, 32, 16):
    master.resize((s, s), Image.LANCZOS).save(os.path.join(OUT, 'claude_chan_%d.png' % s))
    master.resize((s, s), Image.LANCZOS).save(os.path.join(OUT, 'icon_%d.png' % s))

master.resize((256, 256), Image.LANCZOS).save(
    os.path.join(OUT, 'claude.ico'),
    sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
    bitmap_format='bmp',
)
print('icons written to', os.path.abspath(OUT))
