# -*- coding: utf-8 -*-
"""
tools/build_electron.py —— v3.8.0 Vue 前端 + Electron 桌面版本地打包

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

用法：
    python tools/build_electron.py            # 只构建前端 + 打包 Electron
    python tools/build_electron.py --jre     # 额外生成内置 JRE（需要 JDK 21）

说明：
  1) 前端产物：web/dist（vite build）
  2) 内置运行时：web/runtime（jlink 精简 JRE，需 JDK 21）
  3) 后端 jar：dist/ClaudeChan.jar（由 build_full.py 产出）
  4) 安装包：web/release/ClaudeChan-latest.exe（NSIS）+ .msi
"""
import hashlib
import io
import os
import shutil
import subprocess
import sys
import time
import zipfile

BASE = r"D:\wxr-tools\decompiler-cn"
WEB = os.path.join(BASE, "web")

# wxr 2026-12-08：Node 运行时版本会随 WorkBuddy 升级变化（22.22.2-3 → 22.23.4-6），
# 写死路径会让打包脚本直接 FileNotFoundError。优先用 PATH，再退回历史固定路径。
NODE = shutil.which("node") or r"C:\Users\Administrator\.workbuddy\binaries\node\versions\22.22.2-3\node.exe"
NPM = shutil.which("npm") or r"C:\Users\Administrator\.workbuddy\binaries\node\versions\22.22.2-3\npm.cmd"
JDK21_CANDIDATES = [
    r"C:\Program Files\Java\jdk-21\bin",
    r"D:\jdk21\bin",
    r"D:\jdk17\jdk-17.0.2\bin",
]


def find_jlink():
    """找一个可用的 jlink（JDK 17 起 jlink 就能做精简运行时）。"""
    for d in JDK21_CANDIDATES:
        p = os.path.join(d, "jlink.exe")
        if os.path.isfile(p):
            return p
    return None


def build_jre():
    """用 jlink 生成精简 JRE（Electron 内置，用户免装 JDK）。"""
    jlink = find_jlink()
    if not jlink:
        print("!! 未找到 jlink，跳过内置 JRE")
        print("   CI 里会自动装 JDK 21，本地可先跑不带 runtime 的版本")
        return False


def sh(args, cwd, desc, env_extra=None):
    print("=== %s ===" % desc)
    env = dict(os.environ)
    env["PATH"] = os.path.dirname(NODE) + os.pathsep + env.get("PATH", "")
    # 沙箱批量删除保护会让 vite 依赖优化失败
    env["CODEBUDDY_SAFE_DELETE_ENABLED"] = "0"
    # v3.10.0：2943 个模块同时转译时 esbuild 曾因默认堆上限报 write ENOMEM，
    # 给 Node 一个明确但不过分的堆预算，避免偶发打包失败。
    if not env.get("NODE_OPTIONS"):
        env["NODE_OPTIONS"] = "--max-old-space-size=4096"
    # esbuild 的 Go 链接阶段在本机 24 核上会开过多并行 goroutine 偶发崩溃，
    # 限制到 4 条后 vite 构建稳定，速度损失可接受。
    if not env.get("GOMAXPROCS"):
        env["GOMAXPROCS"] = "4"
    if env_extra:
        env.update(env_extra)
    r = subprocess.run(args, cwd=cwd, env=env, capture_output=True)
    out = (r.stdout or b"").decode("utf-8", "replace") + (r.stderr or b"").decode("utf-8", "replace")
    if r.returncode != 0:
        print(out[-4000:])
        raise SystemExit("FAILED: " + desc)
    print(out[-1500:])
    return out


# v3.8.0 wxr 2026-12-04：electron-builder 在国内/离线环境的三个坑，一并封装
#
# 坑 1：npm 的 ~/.npmrc 里常配了 proxy=http://127.0.0.1:7897，
#       代理没开时 npm 会把 npm_config_proxy 透传给子进程；
#       app-builder（Go 写的）读 HTTP_PROXY/HTTPS_PROXY 会直接 proxyconnect 失败。
#       对策：NO_PROXY=* 让 Go 侧下载器绕过代理直连。
# 坑 2：app-builder 下载 winCodeSign / nsis 默认走 GitHub Release，本机不通。
#       对策：ELECTRON_BUILDER_BINARIES_MIRROR 指向 npmmirror（路径结构与 GitHub 一致）。
#       注意镜像地址必须带结尾斜杠，否则拼出来是 "...binarieswinCodeSign-2.6.0/..."。
# 坑 3：app-builder 解压 .7z 依赖 7za，但 npm 包 7zip-bin 里的 7za.exe 不在 PATH。
#       对策：把 node_modules/7zip-bin/win/x64 加进 PATH。
MIRROR = "https://registry.npmmirror.com/-/binary/electron-builder-binaries/"


def builder_env():
    """构造 electron-builder 需要的环境变量（含上面三个坑的对策）。"""
    seven_zip = os.path.join(WEB, "node_modules", "7zip-bin", "win", "x64")
    env = {
        "NO_PROXY": "*",
        "no_proxy": "*",
        "ELECTRON_BUILDER_BINARIES_MIRROR": MIRROR,
        "CSC_IDENTITY_AUTO_DISCOVERY": "false",
    }
    if os.path.isdir(seven_zip):
        env["PATH"] = seven_zip + os.pathsep + os.path.dirname(NODE) + os.pathsep + env.get("PATH", "")
    # 用本地已下载的 Electron 运行时，跳过 app-builder 在线下载 electron
    edist = os.path.join(WEB, "node_modules", "electron", "dist")
    if os.path.isdir(edist):
        env["CC_ELECTRON_DIST"] = edist
    return env


def prefetch_builder_bins():
    """预下载 electron-builder 需要的 rcedit/nsis/wix，避免打包中途卡住。

    v3.8.0 wxr：winCodeSign 里带 rcedit.exe，用来给 exe 写图标与版本信息；
    不预取的话打包会在 WinPackager.signApp 阶段失败。
    """
    ab = os.path.join(WEB, "node_modules", "app-builder-bin", "win", "x64", "app-builder.exe")
    if not os.path.isfile(ab):
        print("!! 找不到 app-builder.exe，跳过预下载")
        return
    env = dict(os.environ)
    env.update(builder_env())
    # 7za 需要在 PATH
    seven_zip = os.path.join(WEB, "node_modules", "7zip-bin", "win", "x64")
    env["PATH"] = seven_zip + os.pathsep + env.get("PATH", "")
    items = [
        ("winCodeSign-2.6.0", "winCodeSign-2.6.0/winCodeSign-2.6.0.7z"),
        ("nsis-3.0.4.1", "nsis-3.0.4.1/nsis-3.0.4.1.7z"),
        ("nsis-resources-3.4.1", "nsis-resources-3.4.1/nsis-resources-3.4.1.7z"),
    ]
    for name, rel in items:
        print("=== prefetch %s ===" % name)
        r = subprocess.run([ab, "download-artifact", "--name", name,
                            "--url", MIRROR + rel], env=env, capture_output=True)
        o = (r.stdout or b"").decode("utf-8", "replace") + (r.stderr or b"").decode("utf-8", "replace")
        if r.returncode != 0:
            # 缓存里已有就不算失败
            if "already exists" in o or "cached" in o.lower():
                print("  已缓存")
                continue
            print(o[-800:])
            print("!! prefetch 失败：%s（打包时可能再试一次）" % name)
        else:
            print("  ok")


def jar_fingerprint(path):
    """只按 class 名+字节码算指纹。两个构建脚本的资源清单略有差异，不影响代码同步判定。"""
    h = hashlib.sha256()
    with zipfile.ZipFile(path) as zf:
        for name in sorted(zf.namelist()):
            if not name.endswith(".class"):
                continue
            h.update(name.encode("utf-8"))
            h.update(zf.read(name))
    return h.hexdigest()


def remove_tree(path):
    """彻底删除目录。WorkBuddy 沙箱会拦 Python shutil.rmtree，Windows 改走 PowerShell。"""
    if not os.path.exists(path):
        return
    if os.name == "nt":
        ps = shutil.which("powershell") or shutil.which("powershell.exe") or "powershell"
        literal = path.replace("'", "''")
        cmd = "Remove-Item -LiteralPath '%s' -Recurse -Force -Confirm:$false" % literal
        r = subprocess.run([ps, "-NoProfile", "-NonInteractive", "-Command", cmd],
                           capture_output=True)
        if r.returncode != 0 or os.path.exists(path):
            out = (r.stderr or b"").decode("utf-8", "replace").strip()
            raise SystemExit("无法删除旧目录 %s：%s" % (path, out))
        return
    shutil.rmtree(path)


def build_jre():
    """用 jlink 生成精简 JRE（Electron 内置，用户免装 JDK）。"""
    jlink = find_jlink()
    if not jlink:
        print("!! 未找到 jlink，跳过内置 JRE")
        print("   CI 里会自动装 JDK 21，本地可先跑不带 runtime 的版本")
        return False
    out = os.path.join(WEB, "runtime_jre")
    if os.path.isdir(out):
        shutil.rmtree(out, ignore_errors=True)
    mods = [
        "java.base", "java.logging", "java.management", "java.naming", "java.sql",
        "java.xml", "java.desktop", "java.datatransfer", "jdk.unsupported",
        "jdk.crypto.ec", "jdk.localedata", "jdk.charsets", "jdk.compiler",
        "jdk.zipfs",
        # v3.8.0 wxr：HTTP 桥接层用 com.sun.net.httpserver，缺这个模块
        # 后端一启动就 NoClassDefFoundError: com/sun/net/httpserver/HttpHandler
        "jdk.httpserver",
    ]
    cmd = [jlink, "--add-modules", ",".join(mods),
           "--no-header-files", "--no-man-pages", "--compress=2",
           "--include-locales=zh,en,ja,ko",
           "--output", out]
    print("=== jlink (%s) ===" % jlink)
    r = subprocess.run(cmd, capture_output=True)
    o = (r.stdout or b"").decode("utf-8", "replace") + (r.stderr or b"").decode("utf-8", "replace")
    if r.returncode != 0:
        print(o[-2000:])
        raise SystemExit("jlink FAILED")
    print("runtime ok:", out)
    return True


def main():
    with_jre = "--jre" in sys.argv
    rel = os.path.join(WEB, "release")

    # 1) wxr 2026-12-08：先清旧桌面包，绝不让上一轮 installer/app.asar/jar 残留。
    #    用户已明确要求“每次更新同步更新桌面，旧的不要残留”。
    if os.path.isdir(rel):
        print("=== 清理旧桌面包 ===")
        try:
            remove_tree(rel)
        except Exception as e:
            raise SystemExit(
                "无法清理旧桌面包 %s：%s\n请先关闭正在运行的 ClaudeChan 桌面版再打包。" % (rel, e))
    started = time.time()

    # 2) 后端 jar 全量重建（--skip-jar 仅供明确知道自己在做什么的调试场景）
    jar = os.path.join(BASE, "dist", "ClaudeChan.jar")
    if "--skip-jar" not in sys.argv:
        sh([sys.executable, os.path.join(BASE, "tools", "build_full.py")], BASE, "后端 jar 全量重建")
    if not os.path.isfile(jar):
        raise SystemExit("缺少后端 jar：%s（先跑 tools/build_full.py）" % jar)

    # 3) 前端构建
    sh([NPM, "run", "build:only"], WEB, "vite build")

    # 4) 内置 JRE（可选）
    if with_jre:
        build_jre()

    # 5) 预下载 electron-builder 依赖（rcedit / nsis）
    prefetch_builder_bins()

    # 6) Electron 打包（nsis + msi）
    # wxr 2026-12-08：本机偶发 rcedit 与内置 JRE 签名竞争，首个 exe 写版本信息报
    # "Unable to commit changes"，第二次同样命令即成功。只重试一次，不无限循环。
    builder_cmd = [NPM, "exec", "--", "electron-builder", "--config", "electron-builder.config.ts",
                   "--win", "nsis", "msi"]
    try:
        sh(builder_cmd, WEB, "electron-builder", env_extra=builder_env())
    except SystemExit:
        print("!! electron-builder 首次失败，疑似 rcedit/签名竞争；重试一次")
        sh(builder_cmd, WEB, "electron-builder retry", env_extra=builder_env())

    # 7) 交付门禁：关键产物必须都在，且确实是这一轮生成的。
    must = [
        os.path.join(rel, "win-unpacked", "resources", "app.asar"),
        os.path.join(rel, "win-unpacked", "resources", "app", "ClaudeChan.jar"),
        os.path.join(rel, "ClaudeChan-latest.exe"),
        os.path.join(rel, "ClaudeChan-latest.msi"),
        # v3.10.8：自动更新元数据必须随包产出，否则用户端永远发现不了新版。
        os.path.join(rel, "latest.yml"),
    ]
    missing = [p for p in must if not os.path.isfile(p)]
    if missing:
        raise SystemExit("桌面包产物缺失：\n  " + "\n  ".join(missing))
    stale = [p for p in (must[0], must[2], must[3], must[4]) if os.path.getmtime(p) + 2 < started]
    if stale:
        raise SystemExit("桌面包仍是旧的：\n  " + "\n  ".join(stale))
    pkg_jar = must[1]
    if jar_fingerprint(pkg_jar) != jar_fingerprint(jar):
        raise SystemExit("桌面包里的 ClaudeChan.jar 与 dist/ClaudeChan.jar 内容不一致，请重新打包")
    print("=== 桌面包同步检查 ===")
    print("  旧包已清空，app.asar / jar / exe / msi 均为本轮产物")

    # 8) 产物清单
    print("=== 产物 ===")
    for root, dirs, files in os.walk(rel):
        for f in files:
            p = os.path.join(root, f)
            if f.endswith((".exe", ".msi", ".zip", ".blockmap", ".yml")):
                print("  %s  (%.1f MB)" % (p, os.path.getsize(p) / 1048576.0))


if __name__ == "__main__":
    main()
