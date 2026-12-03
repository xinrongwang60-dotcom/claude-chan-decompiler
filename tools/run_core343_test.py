# -*- coding: utf-8 -*-
# wxr 2026-12-04: 本地跑核心测试套件（HistoryStore/FormatDetect/I18n）
import subprocess, os

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
tdir = os.path.join(BASE, "build", "_t343b")
os.makedirs(tdir, exist_ok=True)
tests = ["HistoryStoreTest.java", "FormatDetectTest.java", "I18nTest.java"]
srcs = [os.path.join(BASE, "_test", t) for t in tests]
c = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", os.path.join(BASE, "dist", "ClaudeChan.jar"), "-d", tdir] + srcs,
                   capture_output=True)
o = (c.stdout + c.stderr).decode("gbk", "replace")
res = []
if c.returncode != 0:
    res.append("COMPILE FAIL: " + o[:1500])
else:
    for t in tests:
        cls = t[:-5]
        # FormatDetectTest / I18nTest 声明了 package cn.wxr.decompiler.core，用 FQN 跑
        fqn = "cn.wxr.decompiler.core." + cls if cls in ("FormatDetectTest", "I18nTest") else cls
        r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8",
                            "-cp", os.path.join(BASE, "dist", "ClaudeChan.jar") + ";" + tdir, fqn],
                           capture_output=True, timeout=120, cwd=BASE)
        res.append(cls + " exit=%d" % r.returncode)
        res.append((r.stdout + r.stderr).decode("utf-8", "replace")[-500:])
open(os.path.join(BASE, "build", "_core343.txt"), "w", encoding="utf-8").write("\n".join(res))
print("done")
