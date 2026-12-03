# -*- coding: utf-8 -*-
# wxr 2026-12-04: 编译运行 EngineOptionsTest（v3.5.0 引擎参数）
import os
import subprocess

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
TDIR = os.path.join(BASE, "build", "_t350")
os.makedirs(TDIR, exist_ok=True)
JAR = os.path.join(BASE, "dist", "ClaudeChan.jar")
SRC = os.path.join(BASE, "_test", "cn", "wxr", "decompiler", "core", "EngineOptionsTest.java")
OUT = os.path.join(BASE, "build", "_engineopts350.txt")

c = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", JAR, "-d", TDIR, SRC], capture_output=True)
o = (c.stdout + c.stderr).decode("gbk", "replace")
if c.returncode != 0:
    open(OUT, "w", encoding="utf-8").write("COMPILE FAIL\n" + o[:3000])
    print("compile fail")
    raise SystemExit(1)

r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8",
                    "-cp", JAR + ";" + TDIR,
                    "cn.wxr.decompiler.core.EngineOptionsTest"],
                   capture_output=True, timeout=120, cwd=BASE)
o2 = (r.stdout + r.stderr).decode("utf-8", "replace")
open(OUT, "w", encoding="utf-8").write("EXIT %d\n%s" % (r.returncode, o2))
print("done", r.returncode)
