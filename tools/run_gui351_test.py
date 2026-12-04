# -*- coding: utf-8 -*-
# wxr 2026-12-04: 编译并单跑 Gui351SmokeTest（v3.5.1 高亮分色/编码扩容）
# 前置：tools/build_full.py 已打出含新代码的 dist\ClaudeChan.jar
import subprocess

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
CP = BASE + r"\dist\ClaudeChan.jar" + ";" + BASE + r"\build\_t351"

import os
if not os.path.isdir(BASE + r"\build\_t351"):
    os.makedirs(BASE + r"\build\_t351")

c = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", BASE + r"\dist\ClaudeChan.jar", "-d", BASE + r"\build\_t351",
                    BASE + r"\_test\Gui351SmokeTest.java"], capture_output=True)
o = (c.stdout + c.stderr).decode("gbk", "replace")
if c.returncode != 0:
    open(BASE + r"\build\_gui351_test.txt", "w", encoding="utf-8").write("COMPILE FAIL\n" + o[:3000])
    print("compile fail")
    raise SystemExit(1)

r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-cp", CP, "Gui351SmokeTest"],
                   capture_output=True, timeout=120, cwd=BASE)
o2 = (r.stdout + r.stderr).decode("utf-8", "replace")
open(BASE + r"\build\_gui351_test.txt", "w", encoding="utf-8").write(
    "EXIT %d\n%s" % (r.returncode, o2))
print("done", r.returncode)
print(o2[-1500:] if o2 else "")
