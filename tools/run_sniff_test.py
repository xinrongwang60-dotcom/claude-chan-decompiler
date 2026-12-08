# -*- coding: utf-8 -*-
# wxr 2026-12-04: 编译并单跑 SyntaxSniffTest（v3.4.1 语法识别/配置持久化）
# 2026-12-08 修复：编译输出目录 build/_t33 原先不创建，javac 直接报「找不到目录」。
import os
import subprocess

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JDK = r"D:\jdk8\jdk8u512-b09\bin"
OUT = os.path.join(BASE, "build", "_t33")
os.makedirs(OUT, exist_ok=True)
CP = BASE + r"\dist\ClaudeChan.jar" + ";" + BASE + r"\lib\rsyntaxtextarea.jar" + ";" + OUT

c = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", BASE + r"\dist\ClaudeChan.jar",
                    "-d", OUT,
                    os.path.join(BASE, "_test", "cn", "wxr", "decompiler", "ui", "SyntaxSniffTest.java")], capture_output=True)
o = (c.stdout + c.stderr).decode("gbk", "replace")
if c.returncode != 0:
    open(BASE + r"\build\_sniff_test.txt", "w", encoding="utf-8").write("COMPILE FAIL\n" + o[:3000])
    print("compile fail")
    raise SystemExit(1)

r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-cp", CP,
                    "cn.wxr.decompiler.ui.SyntaxSniffTest"],
                   capture_output=True, timeout=60, cwd=BASE)
o2 = (r.stdout + r.stderr).decode("utf-8", "replace")
open(BASE + r"\build\_sniff_test.txt", "w", encoding="utf-8").write(
    "EXIT %d\n%s" % (r.returncode, o2))
print("done", r.returncode)
