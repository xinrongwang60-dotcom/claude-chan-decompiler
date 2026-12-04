# -*- coding: utf-8 -*-
"""wxr 2026-12-04：重新构建 Vue 前端 + Electron 包（含先建窗口修复）。"""
import os, subprocess, datetime
BASE = r"D:\wxr-tools\decompiler-cn"
WEB = os.path.join(BASE, "web")
NPM = r"C:\Program Files\nodejs\npm.cmd"
out = []

def run(args, cwd=WEB, env=None):
    p = subprocess.run(args, cwd=cwd, capture_output=True, env=env)
    o = (p.stdout or b"").decode("utf-8", "replace")
    e = (p.stderr or b"").decode("utf-8", "replace")
    out.append("CMD " + " ".join(args) + " => " + str(p.returncode))
    if o.strip(): out.append(o.strip()[-2500:])
    if e.strip(): out.append("[err] " + e.strip()[-2500:])
    return p.returncode

env = os.environ.copy()
edist = os.path.join(WEB, "node_modules", "electron", "dist")
if os.path.isdir(edist): env["CC_ELECTRON_DIST"] = edist

# 1) 类型检查 + 构建
if run([NPM, "run", "build"], env=env) != 0:
    out.append("BUILD FAILED")
    open(os.path.join(BASE, "_vue_rebuild.txt"), "w", encoding="utf-8").write("\n".join(out))
    raise SystemExit(1)
# 2) electron-builder --dir
if run([NPM, "exec", "electron-builder", "--", "--dir", "--config", "electron-builder.config.ts"], env=env) != 0:
    out.append("PACK FAILED")
    open(os.path.join(BASE, "_vue_rebuild.txt"), "w", encoding="utf-8").write("\n".join(out))
    raise SystemExit(1)
exe = os.path.join(WEB, "release", "win-unpacked", "ClaudeChan.exe")
out.append("EXE exists=" + str(os.path.isfile(exe)))
if os.path.isfile(exe):
    s = os.stat(exe)
    out.append("EXE %d bytes %s" % (s.st_size, datetime.datetime.fromtimestamp(s.st_mtime).strftime("%Y-%m-%d %H:%M:%S")))
out.append("DONE " + datetime.datetime.now().strftime("%H:%M:%S"))
open(os.path.join(BASE, "_vue_rebuild.txt"), "w", encoding="utf-8").write("\n".join(out))
print("DONE")
