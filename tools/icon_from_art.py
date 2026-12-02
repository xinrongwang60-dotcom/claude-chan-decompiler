# -*- coding: utf-8 -*-
"""从插画生成 Claude 大小姐图标：取右侧正方形（去掉左侧调色盘/星形涂鸦），
圆角、多尺寸 PNG + ICO。源图保存在 icons/claude_chan_art.jpg。

用法:
  python tools/icon_from_art.py [源图路径]
"""
import os
import shutil
import sys

from PIL import Image, ImageDraw

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
OUT = os.path.join(BASE, 'icons')
SRC = os.path.join(OUT, 'claude_chan_art.jpg')
RADIUS_RATIO = 0.20
MASTER = 1024


def build(path):
    src = Image.open(path).convert('RGB')
    w, h = src.size
    # 靠右裁剪：正方形边长取 min(高, 半宽)，右边缘对齐，左半区（调色盘/涂鸦）直接丢弃
    side = min(h, w // 2)
    box = (w - side, 0, w, side)
    im = src.crop(box).convert('RGBA')

    mask = Image.new('L', (side, side), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, side - 1, side - 1], radius=int(side * RADIUS_RATIO), fill=255)
    im.putalpha(mask)
    return im.resize((MASTER, MASTER), Image.LANCZOS)


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else SRC
    if not os.path.isfile(path):
        raise SystemExit('找不到源图: ' + path)
    os.makedirs(OUT, exist_ok=True)
    if os.path.abspath(path) != os.path.abspath(SRC):
        shutil.copyfile(path, SRC)
    master = build(SRC)

    master.save(os.path.join(OUT, 'claude_chan_master.png'))
    master.save(os.path.join(OUT, 'icon_master.png'))
    for s in (256, 128, 64, 48, 32, 16):
        im = master.resize((s, s), Image.LANCZOS)
        im.save(os.path.join(OUT, 'claude_chan_%d.png' % s))
        im.save(os.path.join(OUT, 'icon_%d.png' % s))
    ico = master.resize((256, 256), Image.LANCZOS)
    ico.save(os.path.join(OUT, 'claude.ico'),
             sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
             bitmap_format='bmp')
    shutil.copyfile(os.path.join(OUT, 'claude.ico'), os.path.join(OUT, 'app.ico'))
    print('icons written to', os.path.abspath(OUT))


if __name__ == '__main__':
    main()
