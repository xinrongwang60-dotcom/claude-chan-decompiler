# -*- coding: utf-8 -*-
"""wxr 2026-12-04：重新打包 Electron 版（最新 Vue 前端 + 最新后端 jar + 内置 JRE）。"""
import os, subprocess, datetime
BASE = r"D:\wxr-tools\decompiler-cn"
WEB = os.path.join(BASE, "web")
out = []
log = []

def run(args, cwd=WEB, env=None):
    p = subprocess.run(args, cwd=cwd, capture_output=True, env=env)
    o = (p.stdout or b"").decode("utf-8", "replace")
    e = (p.stderr or b"").decode("utf-8", "replace")
    log.append("CMD " + " ".join(args) + " => " + str(p.returncode))
    if o.strip(): log.append(o.strip()[-4000:])
    if e.strip(): log.append("[err] " + e.strip()[-4000:])
    return p.returncode

env = os.environ.copy()
edist = os.path.join(WEB, "node_modules", "electron", "dist")
if os.path.isdir(edist):
    env["CC_ELECTRON_DIST"] = edist
    log.append("electronDist=" + edist)
else:
    log.append("electronDist NOT FOUND (builder will download)")

log.append("start=" + datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"))
NPM = r"C:\Program Files\nodejs\npm.cmd"
if not os.path.isfile(NPM):
    NPM = r"C:\Users\Administrator\.workbuddy\binaries\node\versions\22.22.2-3\npm.cmd"
log.append("npm=" + NPM)
rc = run([NPM, "run", "electron:build"], env=env)
log.append("BUILD_RC=" + str(rc))
log.append("end=" + datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"))

for name in ("ClaudeChan-latest.exe", "ClaudeChan-latest.msi"):
    p = os.path.join(WEB, "release", name)
    if os.path.isfile(p):
        s = os.stat(p)
        log.append("%s %d bytes %s" % (name, s.st_size, datetime.datetime.fromtimestamp(s.st_mtime).strftime("%Y-%m-%d %H:%M:%S")))
asar = os.path.join(WEB, "release", "win-unpacked", "resources", "app.asar")
if os.path.isfile(asar):
    s = os.stat(asar)
    log.append("app.asar %d bytes %s" % (s.st_size, datetime.datetime.fromtimestamp(s.st_mtime).strftime("%Y-%m-%d %H:%M:%S")))

open(os.path.join(BASE, "_electron_pack.txt"), "w", encoding="utf-8").write("\n".join(log))
print("BUILD_RC=" + str(rc))
