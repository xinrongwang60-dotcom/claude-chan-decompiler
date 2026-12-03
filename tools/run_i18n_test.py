# -*- coding: utf-8 -*-
# wxr 2026-12-04: 单跑 I18nTest，输出写文件排查失败项
import subprocess

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
CP = BASE + r"\dist\ClaudeChan.jar" + ";" + BASE + r"\build\_t33"
r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-cp", CP, "cn.wxr.decompiler.core.I18nTest"],
                   capture_output=True, timeout=60)
o = (r.stdout + r.stderr).decode("utf-8", "replace")
open(BASE + r"\build\_i18n_test.txt", "w", encoding="utf-8").write("EXIT %d\n%s" % (r.returncode, o))
print("done", r.returncode)
