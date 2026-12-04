# -*- coding: utf-8 -*-
# wxr 2026-12-04：编译并单跑 NavIndex370Test（v3.7.0 代码导航核心逻辑）
import subprocess, os
BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
CP = BASE + r"\dist\ClaudeChan.jar;" + BASE + r"\build\_t370c"
D = BASE + r"\build\_t370c"
if not os.path.isdir(D):
    os.makedirs(D)
c = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", BASE + r"\dist\ClaudeChan.jar", "-d", D,
                    BASE + r"\_test\NavIndex370Test.java"], capture_output=True)
o = (c.stdout + c.stderr).decode("gbk", "replace")
if c.returncode != 0:
    open(BASE + r"\build\_nav370_core.txt", "w", encoding="utf-8").write("COMPILE FAIL\n" + o[:4000])
    print("compile fail\n" + o[-2000:]); raise SystemExit(1)
r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-cp", CP, "NavIndex370Test"],
                   capture_output=True, timeout=180, cwd=BASE)
o2 = (r.stdout + r.stderr).decode("utf-8", "replace")
open(BASE + r"\build\_nav370_core.txt", "w", encoding="utf-8").write("EXIT %d\n%s" % (r.returncode, o2))
print("done", r.returncode)
print(o2[-2500:] if o2 else "")
