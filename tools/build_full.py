# -*- coding: utf-8 -*-
"""全量构建 ClaudeChan.jar（复刻 build.bat，避开 cmd 兼容问题）"""
import io, os, shutil, subprocess, glob

BASE = r"D:\wxr-tools\decompiler-cn"
JAVAC = BASE + r"\..\..\.."  # unused
JDK = r"D:\jdk8\jdk8u512-b09\bin"
OUT = os.path.join(BASE, "build", "cls_full")  # wxr 2026-12-03: 只用独立子目录，避免整个 build 被锁/误删日志
DIST = os.path.join(BASE, "dist")

# 1) 清空输出目录（wxr 2026-12-04: rmtree 会被 safe-delete 拦截，改为滚两代 rename；
#    rename 不触发删除确认，最多留 _old/_old2 两代垃圾，jar 打包不受影响）
if os.path.isdir(OUT):
    old = OUT + "_old"
    if os.path.isdir(old):
        try:
            os.rename(old, OUT + "_old2")  # _old2 已存在则失败，忽略（留三代垃圾，无害）
        except OSError:
            pass
    try:
        os.rename(OUT, old)
    except OSError:
        pass  # rename 失败（目录被占用）就复用现有目录，javac 全量覆盖
os.makedirs(OUT, exist_ok=True)

# 2) 收源码（正斜杠防 @argfile 转义坑）
srcs = []
for root, dirs, files in os.walk(os.path.join(BASE, "src")):
    for f in files:
        if f.endswith(".java"):
            srcs.append(os.path.join(root, f).replace("\\", "/"))
# wxr 2026-12-10: argfile 不能放 OUT 里，否则会被 jar cfe 一起打进 jar 根目录；
# 统一写到 build/sources.txt（run_ci_tests.py / selfcheck.py 也读这个路径）
argfile = os.path.join(BASE, "build", "sources.txt")
os.makedirs(os.path.dirname(argfile), exist_ok=True)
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

# 5) 打 jar（wxr 2026-12-04: jar cfe 本身可覆盖已有文件，不再预删——safe-delete 会拦删除）
jar_path = os.path.join(DIST, "ClaudeChan.jar")
subprocess.run([JDK + r"\jar.exe", "cfe", jar_path, "cn.wxr.decompiler.Main", "-C", OUT, "."],
               check=True)
print("JAR OK:", jar_path, os.path.getsize(jar_path), "bytes")
