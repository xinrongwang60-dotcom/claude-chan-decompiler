# -*- coding: utf-8 -*-
# wxr 2026-12-04: 单跑 FormatDetectTest（注意 cwd 必须是项目根，测试用相对路径 _test\\fmt）
import subprocess, os

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
CP = BASE + r"\dist\ClaudeChan.jar" + ";" + BASE + r"\build\_t33"
r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-cp", CP,
                    "cn.wxr.decompiler.core.FormatDetectTest"],
                   capture_output=True, timeout=180, cwd=BASE)
o = (r.stdout + r.stderr).decode("utf-8", "replace")
open(BASE + r"\build\_fmt_test.txt", "w", encoding="utf-8").write("EXIT %d\n%s" % (r.returncode, o))
print("done", r.returncode)
