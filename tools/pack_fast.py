# -*- coding: utf-8 -*-
"""wxr 2026-12-04：只做 electron-builder --dir，压缩级别已降为 store。"""
import os, subprocess, datetime
BASE = r"D:\wxr-tools\decompiler-cn"
WEB = os.path.join(BASE, "web")
NPM = r"C:\Program Files\nodejs\npm.cmd"
out = []
env = os.environ.copy()
edist = os.path.join(WEB, "node_modules", "electron", "dist")
if os.path.isdir(edist): env["CC_ELECTRON_DIST"] = edist

out.append("start " + datetime.datetime.now().strftime("%H:%M:%S"))
p = subprocess.run([NPM, "exec", "electron-builder", "--", "--dir", "--config", "electron-builder.config.json"],
                   cwd=WEB, env=env, capture_output=True)
o = (p.stdout or b"").decode("utf-8", "replace")
e = (p.stderr or b"").decode("utf-8", "replace")
out.append("rc=" + str(p.returncode))
out.append(o[-3000:])
if e.strip(): out.append("[err] " + e.strip()[-3000:])
exe = os.path.join(WEB, "release", "win-unpacked", "ClaudeChan.exe")
out.append("EXE=" + str(os.path.isfile(exe)))
if os.path.isfile(exe):
    s = os.stat(exe)
    out.append("%d bytes %s" % (s.st_size, datetime.datetime.fromtimestamp(s.st_mtime).strftime("%H:%M:%S")))
out.append("end " + datetime.datetime.now().strftime("%H:%M:%S"))
open(os.path.join(BASE, "_pack_fast.txt"), "w", encoding="utf-8").write("\n".join(out))
print("rc=" + str(p.returncode))
