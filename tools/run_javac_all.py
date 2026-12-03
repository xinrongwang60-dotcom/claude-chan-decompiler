# -*- coding: utf-8 -*-
"""跑 javac 全量编译，错误写 UTF-8 日志（沿用 v2.9.5 会话的做法）"""
import io, os, subprocess, sys

BASE = r"D:\wxr-tools\decompiler-cn"
JAVAC = r"D:\jdk8\jdk8u512-b09\bin\javac.exe"

srcs = []
for root, dirs, files in os.walk(os.path.join(BASE, "src")):
    for f in files:
        if f.endswith(".java"):
            srcs.append(os.path.join(root, f))
argfile = os.path.join(BASE, "build", "srcs.txt")
io.open(argfile, "w", encoding="ascii").write("\n".join(s.replace("\\", "/") for s in srcs))

cmd = [JAVAC, "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8", "-nowarn",
       "-cp", os.path.join(BASE, "lib", "rsyntaxtextarea.jar"),
       "-d", os.path.join(BASE, "build", "cls"),
       "@" + argfile]
r = subprocess.run(cmd, capture_output=True)
out = r.stdout.decode("gbk", "replace") + r.stderr.decode("gbk", "replace")
io.open(os.path.join(BASE, "build", "clog_u8.txt"), "w", encoding="utf-8").write(
    "EXIT %d\n%s" % (r.returncode, out))
print("EXIT", r.returncode, "errors:", out.count("error:") if out else 0)
