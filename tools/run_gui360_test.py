# -*- coding: utf-8 -*-
# wxr 2026-12-04: 编译并单跑 Gui360SmokeTest（v3.6.0 全局字号/快捷键/树高亮）
import subprocess, os
BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
CP = BASE + r"\dist\ClaudeChan.jar;" + BASE + r"\build\_t360"
D = BASE + r"\build\_t360"
if not os.path.isdir(D):
    os.makedirs(D)
c = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", BASE + r"\dist\ClaudeChan.jar", "-d", D,
                    BASE + r"\_test\Gui360SmokeTest.java"], capture_output=True)
o = (c.stdout + c.stderr).decode("gbk", "replace")
if c.returncode != 0:
    open(BASE + r"\build\_gui360_test.txt", "w", encoding="utf-8").write("COMPILE FAIL\n" + o[:3000])
    print("compile fail"); raise SystemExit(1)
r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-cp", CP, "Gui360SmokeTest"],
                   capture_output=True, timeout=120, cwd=BASE)
o2 = (r.stdout + r.stderr).decode("utf-8", "replace")
open(BASE + r"\build\_gui360_test.txt", "w", encoding="utf-8").write("EXIT %d\n%s" % (r.returncode, o2))
print("done", r.returncode)
print(o2[-1600:] if o2 else "")
