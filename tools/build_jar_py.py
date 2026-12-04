# -*- coding: utf-8 -*-
"""wxr：Python 版 build.bat —— 编译 src 并打包单文件 ClaudeChan.jar（绕开 bat 百分号转义问题）"""
import os, subprocess, shutil, zipfile

BASE = r"D:\wxr-tools\decompiler-cn"
JAVAC = r"D:\jdk8\jdk8u512-b09\bin\javac.exe"
JAR = r"D:\jdk8\jdk8u512-b09\bin\jar.exe"
SRC = os.path.join(BASE, "src")
OUT = os.path.join(BASE, "build")
DIST = os.path.join(BASE, "dist")
RSTA = os.path.join(BASE, "lib", "rsyntaxtextarea.jar")

if os.path.isdir(OUT):
    shutil.rmtree(OUT)
os.makedirs(OUT)

sources = []
for root, _, files in os.walk(SRC):
    for f in files:
        if f.endswith(".java"):
            sources.append(os.path.join(root, f))
argfile = os.path.join(OUT, "sources.txt")
with open(argfile, "w", encoding="utf-8") as fh:
    fh.write("\n".join('"%s"' % p.replace("\\", "/") for p in sources))

c = subprocess.run([JAVAC, "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8",
                    "-g", "-nowarn", "-cp", RSTA, "-d", OUT, "@" + argfile],
                   capture_output=True, cwd=BASE)
o = (c.stdout + c.stderr).decode("gbk", "replace")
print("javac exit", c.returncode, "errors", o.count("error:"))
if c.returncode != 0:
    print(o[-3000:]); raise SystemExit(1)

# 合并 rsyntaxtextarea
with zipfile.ZipFile(RSTA) as z:
    z.extractall(OUT)

# 资源
resdir = os.path.join(OUT, "res", "i18n")
os.makedirs(resdir, exist_ok=True)
for f in os.listdir(os.path.join(BASE, "res", "i18n")):
    if f.endswith(".properties"):
        shutil.copy(os.path.join(BASE, "res", "i18n", f), resdir)
icons = os.path.join(BASE, "icons")
if os.path.isdir(icons):
    for f in os.listdir(icons):
        if f.endswith(".png"):
            shutil.copy(os.path.join(icons, f), os.path.join(OUT, "res"))

os.makedirs(DIST, exist_ok=True)
jarout = os.path.join(DIST, "ClaudeChan.jar")
if os.path.exists(jarout):
    os.remove(jarout)
c = subprocess.run([JAR, "cfe", jarout, "cn.wxr.decompiler.Main", "-C", OUT, "."],
                   capture_output=True, cwd=BASE)
print("jar exit", c.returncode)
if c.returncode != 0:
    print((c.stdout + c.stderr).decode("gbk", "replace")[-2000:]); raise SystemExit(1)

for lib in ("cfr-bcv.jar", "dex2jar-bcv.jar"):
    src = os.path.join(BASE, "lib", lib)
    if os.path.exists(src):
        shutil.copy(src, os.path.join(DIST, "lib", lib))
print("BUILD OK", jarout, os.path.getsize(jarout))
