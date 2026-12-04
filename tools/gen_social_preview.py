# -*- coding: utf-8 -*-
# wxr 2026-12-04: 生成 GitHub Social Preview 1280x640（复刻启动横幅排版：渐变底+圆角头像卡+标题+副标题）
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import random

W, H = 1280, 640
ART = r"D:\wxr-tools\decompiler-cn\icons\claude_chan_art.jpg"
OUT = r"D:\wxr-tools\decompiler-cn\build\social_preview_1280x640.png"

# 1) 淡蓝紫渐变底（对齐现有横幅的浅紫蓝配色）
top = (238, 241, 252)
bot = (214, 222, 248)
img = Image.new("RGB", (W, H))
px = img.load()
for y in range(H):
    t = y / (H - 1)
    r = int(top[0] + (bot[0] - top[0]) * t)
    g = int(top[1] + (bot[1] - top[1]) * t)
    b = int(top[2] + (bot[2] - top[2]) * t)
    for x in range(W):
        px[x, y] = (r, g, b)

d = ImageDraw.Draw(img, "RGBA")

# 2) 星屑点缀（与横幅一致的 + 与圆点，低透明度）
random.seed(20261204)
for _ in range(70):
    x, y = random.randint(10, W - 10), random.randint(10, H - 10)
    s = random.choice([2, 2, 3, 4])
    c = random.choice([(255, 255, 255, 200), (178, 186, 240, 150), (255, 224, 178, 140)])
    if random.random() < 0.55:
        d.line([(x - s, y), (x + s, y)], fill=c, width=1)
        d.line([(x, y - s), (x, y + s)], fill=c, width=1)
    else:
        d.ellipse([x - s // 2, y - s // 2, x + s // 2, y + s // 2], fill=c)

# 3) 圆角头像卡（原画方形裁剪 + 白边 + 柔和投影）
S = 330
ax, ay = 110, (H - S) // 2 - 10
art = Image.open(ART).convert("RGB")
side = min(art.size)
art = art.crop(((art.width - side) // 2, (art.height - side) // 2,
                (art.width + side) // 2, (art.height + side) // 2)).resize((S, S), Image.LANCZOS)

shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
sd = ImageDraw.Draw(shadow)
sd.rounded_rectangle([ax - 6, ay + 14, ax + S + 6, ay + S + 20], radius=42, fill=(90, 100, 160, 70))
shadow = shadow.filter(ImageFilter.GaussianBlur(14))
img.paste(Image.alpha_composite(img.convert("RGBA"), shadow).convert("RGB"), (0, 0))
d = ImageDraw.Draw(img, "RGBA")

mask = Image.new("L", (S, S), 0)
md = ImageDraw.Draw(mask)
md.rounded_rectangle([0, 0, S, S], radius=38, fill=255)
img.paste(art, (ax, ay), mask)
d.rounded_rectangle([ax, ay, ax + S, ay + S], radius=38, outline=(255, 255, 255, 255), width=6)

# 4) 文案（微软雅黑粗体）
def font(size, bold=True):
    p = r"C:\Windows\Fonts\msyhbd.ttc" if bold else r"C:\Windows\Fonts\msyh.ttc"
    return ImageFont.truetype(p, size)

INK = (40, 42, 58)
ACC = (108, 118, 240)
MUT = (108, 114, 138)
tx = ax + S + 70
d.text((tx, 140), "Claude 大小姐", font=font(88), fill=INK)
d.text((tx, 248), "反编译工坊", font=font(88), fill=ACC)
d.text((tx, 388), "现代 Java / APK 反编译 · 精致版 v3.4.0", font=font(40, False), fill=MUT)
d.text((tx, 458), "Fernflower · CFR · jadx  |  AI 助手  |  12 语言", font=font(30, False), fill=MUT)

img.save(OUT, "PNG")
print("saved", OUT, img.size)
