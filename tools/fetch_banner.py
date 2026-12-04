# -*- coding: utf-8 -*-
# wxr 2026-12-04: 下载 README 横幅原图并检查分辨率，为 Social preview 做准备
import urllib.request, io, os

OUT = r"D:\wxr-tools\decompiler-cn\build\_socialprep.txt"
URL = "https://github.com/user-attachments/assets/9aaa9569-9b41-4a16-91d5-69940d3a31d4"
DST = r"D:\wxr-tools\decompiler-cn\build\banner_orig.img"
lines = []
try:
    req = urllib.request.Request(URL, headers={"User-Agent": "Mozilla/5.0"})
    data = urllib.request.urlopen(req, timeout=60).read()
    open(DST, "wb").write(data)
    lines.append("downloaded %d bytes" % len(data))
    # 用系统 Python312 + PIL 查看尺寸在下一步；这里先看文件头判断格式
    lines.append("header: " + data[:16].hex())
except Exception as e:
    lines.append("FAIL %r" % e)
open(OUT, "w", encoding="utf-8").write("\n".join(lines))
print("done")
