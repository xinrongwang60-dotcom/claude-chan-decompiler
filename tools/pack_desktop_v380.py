# -*- coding: utf-8 -*-
"""
pack_desktop_v380.py —— v3.8.0 wxr：重新打包 ClaudeChan.jar + 桌面 launch4j exe

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

背景：
    桌面快捷方式 ClaudeChan.lnk 指向 dist/ClaudeChan.exe。
    这个 exe 是 launch4j 引导器，jar 直接内嵌在 PE 尾部 —— 所以光重新编译
    src/ 或只更新 dist/ClaudeChan.jar，桌面点开的仍然是旧代码。
    必须走完「编译 → 打 jar → 嵌 exe」三步，桌面才会变。

    原来的 build.bat 是 GBK 编码，在 PowerShell 里直接调用会乱码，
    所以这里用 Python 直接调 JDK，绕开编码问题。

用法：
    python tools/pack_desktop_v380.py
"""
import os
import shutil
import subprocess

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
JAVAC = os.path.join(JDK, "javac.exe")
JAR = os.path.join(JDK, "jar.exe")
OUT = os.path.join(BASE, "build")
DIST = os.path.join(BASE, "dist")
PY312 = r"C:\Users\Administrator\AppData\Local\Programs\Python\Python312\python.exe"
STUB_CANDIDATES = [
    r"D:\jd-gui-windows-1.6.6-原版备份\jd-gui.exe",
    r"D:\jd-gui-windows-1.6.6\jd-gui.exe",
]

log = []


def run(args, cwd=BASE):
    p = subprocess.run(args, cwd=cwd, capture_output=True)
    out = (p.stdout or b"").decode("utf-8", "replace")
    err = (p.stderr or b"").decode("utf-8", "replace")
    log.append("CMD %s => %d" % (" ".join(args), p.returncode))
    if out.strip():
        log.append(out.strip()[:2000])
    if err.strip():
        log.append("[err] " + err.strip()[:2000])
    return p.returncode


def main():
    os.makedirs(OUT, exist_ok=True)
    os.makedirs(DIST, exist_ok=True)

    # 1) 全量重编后端源码
    srcs = []
    for root, _dirs, files in os.walk(os.path.join(BASE, "src")):
        for f in files:
            if f.endswith(".java"):
                srcs.append(os.path.relpath(os.path.join(root, f), BASE))
    with open(os.path.join(OUT, "sources.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(srcs) + "\n")
    log.append("sources=%d" % len(srcs))
    rc = run([JAVAC, "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8",
              "-g", "-nowarn", "-cp", os.path.join(BASE, "lib", "rsyntaxtextarea.jar"),
              "-d", OUT, "@build/sources.txt"])
    if rc != 0:
        log.append("!! 后端编译失败")
        return 1

    # 2) 把 RSyntaxTextArea 合并进 build（免 Class-Path，单文件分发）
    run([JAR, "xf", os.path.join(BASE, "lib", "rsyntaxtextarea.jar")], cwd=OUT)

    # 3) 资源进 jar
    res = os.path.join(OUT, "res")
    os.makedirs(os.path.join(res, "i18n"), exist_ok=True)
    for n in ("16", "32", "48", "64", "128", "256"):
        s = os.path.join(BASE, "icons", "claude_chan_%s.png" % n)
        if os.path.isfile(s):
            shutil.copy2(s, os.path.join(res, "claude_chan_%s.png" % n))
    i18n_src = os.path.join(BASE, "res", "i18n")
    if os.path.isdir(i18n_src):
        for f in os.listdir(i18n_src):
            if f.endswith(".properties"):
                shutil.copy2(os.path.join(i18n_src, f), os.path.join(res, "i18n", f))
    donate = os.path.join(BASE, "res", "donate.png")
    if os.path.isfile(donate):
        shutil.copy2(donate, os.path.join(OUT, "donate.png"))

    # 4) 打 jar
    jarpath = os.path.join(DIST, "ClaudeChan.jar")
    run([JAR, "cfe", jarpath, "cn.wxr.decompiler.Main", "-C", OUT, "."])
    log.append("JAR: %d bytes" % os.path.getsize(jarpath))

    # 5) 用 launch4j 引导器把新 jar 嵌进 exe
    stub = next((p for p in STUB_CANDIDATES if os.path.isfile(p)), None)
    if stub is None:
        log.append("!! 找不到 launch4j stub，exe 未更新")
        return 1
    exepath = os.path.join(DIST, "ClaudeChan.exe")
    rc = run([PY312, os.path.join(BASE, "tools", "build_exe.py"), stub, jarpath, exepath])
    if rc != 0 or not os.path.isfile(exepath):
        log.append("!! exe 打包失败")
        return 1
    log.append("EXE: %d bytes" % os.path.getsize(exepath))
    return 0


if __name__ == "__main__":
    code = main()
    log.append("RESULT=%d" % code)
    with open(os.path.join(BASE, "_desktop_pack.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(log))
    print("\n".join(log[-8:]))
    raise SystemExit(code)
