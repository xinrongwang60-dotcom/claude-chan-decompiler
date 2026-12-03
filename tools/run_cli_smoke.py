# -*- coding: utf-8 -*-
# wxr 2026-12-04: CLI --tools 与 --version 冒烟
import subprocess

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-jar",
                    BASE + r"\dist\ClaudeChan.jar", "--version"], capture_output=True, timeout=60)
v = (r.stdout + r.stderr).decode("utf-8", "replace").strip()
r2 = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-jar",
                     BASE + r"\dist\ClaudeChan.jar", "--tools"], capture_output=True, timeout=60)
t = (r2.stdout + r2.stderr).decode("utf-8", "replace")
open(BASE + r"\build\_cli_smoke.txt", "w", encoding="utf-8").write(
    "--version EXIT %d\n%s\n\n--tools EXIT %d\n%s" % (r.returncode, v, r2.returncode, t[:1800]))
print("done")
