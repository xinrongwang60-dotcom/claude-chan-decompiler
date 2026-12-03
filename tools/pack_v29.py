# -*- coding: utf-8 -*-
"""打 ClaudeChan-v2.9-win.zip（内容与 v2.8 包一致：exe/jar/CLI/config/lib/themes/说明/启动bat）"""
import os, zipfile

BASE = r"D:\wxr-tools\decompiler-cn"
DIST = os.path.join(BASE, "dist")
OUT = os.path.join(BASE, "_release", "ClaudeChan-v2.9-win.zip")

files = ["ClaudeChan.exe", "ClaudeChan.jar", "ClaudeChanCLI.bat",
         "config.properties", "使用说明.md", "启动.bat"]

if os.path.exists(OUT):
    os.remove(OUT)

zf = zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED)
zi = zipfile.ZipInfo("./")
zf.writestr(zi, b"")
for f in files:
    zf.write(os.path.join(DIST, f), "./" + f)
for lib in os.listdir(os.path.join(DIST, "lib")):
    zf.write(os.path.join(DIST, "lib", lib), "./lib/" + lib)
themes = os.path.join(DIST, "themes")
zi = zipfile.ZipInfo("./themes/")
zf.writestr(zi, b"")
if os.path.isdir(themes):
    for t in os.listdir(themes):
        zf.write(os.path.join(themes, t), "./themes/" + t)
zf.close()

import hashlib
data = open(OUT, "rb").read()
print("zip bytes=%d md5=%s" % (len(data), hashlib.md5(data).hexdigest()))
