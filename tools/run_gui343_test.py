# -*- coding: utf-8 -*-
# wxr 2026-12-04: 编译并单跑 Gui343SmokeTest（v3.4.3 AI 停靠分栏/边缘标识/输入区分栏/麦克风）
import subprocess

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
CP = BASE + r"\dist\ClaudeChan.jar" + ";" + BASE + r"\lib\rsyntaxtextarea.jar" + ";" + BASE + r"\build\_t343"

import os
if not os.path.isdir(BASE + r"\build\_t343"):
    os.makedirs(BASE + r"\build\_t343")

c = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", BASE + r"\dist\ClaudeChan.jar", "-d", BASE + r"\build\_t343",
                    BASE + r"\_test\Gui343SmokeTest.java"], capture_output=True)
o = (c.stdout + c.stderr).decode("gbk", "replace")
if c.returncode != 0:
    open(BASE + r"\build\_gui343_test.txt", "w", encoding="utf-8").write("COMPILE FAIL\n" + o[:3000])
    print("compile fail")
    raise SystemExit(1)

r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-cp", CP, "Gui343SmokeTest"],
                   capture_output=True, timeout=120, cwd=BASE)
o2 = (r.stdout + r.stderr).decode("utf-8", "replace")
open(BASE + r"\build\_gui343_test.txt", "w", encoding="utf-8").write(
    "EXIT %d\n%s" % (r.returncode, o2))
print("done", r.returncode)
