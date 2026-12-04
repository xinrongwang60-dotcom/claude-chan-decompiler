# -*- coding: utf-8 -*-
"""v3.7.0 更新检查 GUI 冒烟（结构验证，不联网不弹窗）"""
import os, subprocess

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
D = os.path.join(BASE, "build", "_tupdg")
os.makedirs(D, exist_ok=True)

c = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", os.path.join(BASE, "dist", "ClaudeChan.jar"),
                    "-d", D, os.path.join(BASE, "_test", "Update370SmokeTest.java")],
                   capture_output=True)
o = (c.stdout + c.stderr).decode("gbk", "replace")
if c.returncode != 0:
    print("COMPILE FAIL\n" + o[-2000:]); raise SystemExit(1)

r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8",
                    "-cp", os.path.join(BASE, "dist", "ClaudeChan.jar") + ";" + D,
                    "Update370SmokeTest"], capture_output=True, timeout=60, cwd=BASE)
o2 = (r.stdout + r.stderr).decode("utf-8", "replace")
print(o2[-3000:])
raise SystemExit(r.returncode)
