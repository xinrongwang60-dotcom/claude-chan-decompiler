# -*- coding: utf-8 -*-
"""全量构建 ClaudeChan.jar（复刻 build.bat，避开 cmd 兼容问题）"""
import io, os, shutil, subprocess, glob

BASE = r"D:\wxr-tools\decompiler-cn"
JAVAC = BASE + r"\..\..\.."  # unused
JDK = r"D:\jdk8\jdk8u512-b09\bin"
OUT = os.path.join(BASE, "build", "cls_full")  # wxr 2026-12-03: 只用独立子目录，避免整个 build 被锁/误删日志
DIST = os.path.join(BASE, "dist")

# 1) 清空输出目录（仅本脚本专用子目录）
if os.path.isdir(OUT):
    shutil.rmtree(OUT, ignore_errors=True)
os.makedirs(OUT, exist_ok=True)

# 2) 收源码（正斜杠防 @argfile 转义坑）
srcs = []
for root, dirs, files in os.walk(os.path.join(BASE, "src")):
    for f in files:
        if f.endswith(".java"):
            srcs.append(os.path.join(root, f).replace("\\", "/"))
argfile = os.path.join(OUT, "sources.txt")
io.open(argfile, "w", encoding="ascii").write("\n".join(srcs))

# 3) javac
r = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8",
                    "-g", "-nowarn", "-cp", BASE + r"\lib\rsyntaxtextarea.jar",
                    "-d", OUT, "@" + argfile], capture_output=True)
out = r.stdout.decode("gbk", "replace") + r.stderr.decode("gbk", "replace")
if r.returncode != 0:
    io.open(os.path.join(BASE, "build", "build_err.txt"), "w", encoding="utf-8").write(out)
    print("JAVAC FAIL")
    print(out[:3000])
    raise SystemExit(1)
print("javac ok,", len(srcs), "files")

# 4) RSTA 合并 + 资源
subprocess.run([JDK + r"\jar.exe", "xf", BASE + r"\lib\rsyntaxtextarea.jar"], cwd=OUT, check=True)
os.makedirs(os.path.join(OUT, "res", "i18n"), exist_ok=True)
for png in glob.glob(BASE + r"\icons\claude_chan_*.png"):
    n = os.path.basename(png)
    if n.rsplit(".", 1)[0].rsplit("_", 1)[-1] in ("16", "32", "48", "64", "128", "256"):
        shutil.copyfile(png, os.path.join(OUT, "res", n))
for pr in glob.glob(BASE + r"\res\i18n\*.properties"):
    shutil.copyfile(pr, os.path.join(OUT, "res", "i18n", os.path.basename(pr)))
# wxr 2026-12-04: v3.3.0 收款码打进 jar 根目录（SettingsDialog 以 /donate.png 读取）
if os.path.isfile(BASE + r"\res\donate.png"):
    shutil.copyfile(BASE + r"\res\donate.png", os.path.join(OUT, "donate.png"))

# 5) 打 jar（先删旧 jar 避免被占用/残留）
jar_path = os.path.join(DIST, "ClaudeChan.jar")
if os.path.exists(jar_path):
    try:
        os.remove(jar_path)
    except PermissionError:
        newp = os.path.join(DIST, "ClaudeChan.jar.new")
        jar_path = newp
subprocess.run([JDK + r"\jar.exe", "cfe", jar_path, "cn.wxr.decompiler.Main", "-C", OUT, "."],
               check=True)
print("JAR OK:", jar_path, os.path.getsize(jar_path), "bytes")
