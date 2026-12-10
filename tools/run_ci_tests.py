# -*- coding: utf-8 -*-
"""
tools/run_ci_tests.py —— v3.8.0 wxr：在本地按 CI（GitHub Actions）的完全相同方式跑核心测试

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

背景：
    v3.8.0 首次跑 CI 时 core tests 门禁失败，日志实锤：
        javac: file not found: _test/NavIndex370Test.java
    根因是 .gitignore 把整个 _test/ 目录排除在仓库外。
    这个脚本按 release.yml 里的顺序与参数逐条跑，输出汇总到 _ci_tests.txt，
    本地就能复现 CI 的判定。

用法：
    python tools/run_ci_tests.py
"""
import os
import subprocess
import sys

# wxr 2026-12-10：路径不再写死。CI（Linux）与本地（Windows）跑的是同一个脚本，
# 否则「本地全绿、CI 全红」这类问题只能等推上去才发现。
BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def _tool(name):
    """优先用 JAVA_HOME，其次退回 PATH；Windows 补 .exe。"""
    home = os.environ.get("JAVA_HOME")
    if home:
        p = os.path.join(home, "bin", name)
        for cand in (p, p + ".exe"):
            if os.path.isfile(cand):
                return cand
    return name + (".exe" if os.name == "nt" else "")


JAVA = _tool("java")
JAVAC = _tool("javac")
# 类路径分隔符 Windows 是 ; 而 Linux/macOS 是 :，写死分号会让 CI 直接找不到类
CP = os.pathsep.join(["build", "build/_test"])
OUT = os.path.join(BASE, "_ci_tests.txt")

# 与 release.yml 的 "Run core tests (gate)" 完全一致
TESTS = [
    ("HistoryStoreTest", None),
    ("cn.wxr.decompiler.core.FormatDetectTest", None),
    ("cn.wxr.decompiler.core.I18nTest", None),
    ("cn.wxr.decompiler.ui.SyntaxSniffTest", None),
    ("cn.wxr.decompiler.core.EngineOptionsTest", None),
    ("HexTextTest", None),
    ("NavIndex370Test", None),
    ("UpdateChecker370Test", None),
    ("ApiServer380Test", "lib/cfr-bcv.jar"),
    ("AiService380Test", None),
    ("ConfigPath380Test", None),
    ("cn.wxr.decompiler.core.SecurityAuditTest", None),
    ("cn.wxr.decompiler.core.http.WorkspaceTest", None),
    # v3.17.2：6 个高风险核心类的冒烟测试
    ("cn.wxr.decompiler.core.MediaTypesTest", None),
    ("cn.wxr.decompiler.core.MappingFileTest", None),
    ("cn.wxr.decompiler.core.AxmlDecoderTest", None),
    ("cn.wxr.decompiler.core.ArscDecoderTest", None),
    ("cn.wxr.decompiler.core.ApkInfoTest", None),
    ("cn.wxr.decompiler.core.GradleExporterTest", None),
    # v3.18.0：包内条目原地回写（并入既有 ArchiveBrowserTest）
    ("cn.wxr.decompiler.core.ArchiveBrowserTest", None),
    # v3.20.0：包内单 class 直接反编译（jar / war / apk 通用）
    ("cn.wxr.decompiler.core.http.ArchiveDecompileTest", "lib/cfr-bcv.jar"),
]

TEST_SOURCES = [
    "_test/HistoryStoreTest.java",
    "_test/FormatDetectTest.java",
    "_test/I18nTest.java",
    "_test/cn/wxr/decompiler/ui/SyntaxSniffTest.java",
    "_test/cn/wxr/decompiler/core/EngineOptionsTest.java",
    "_test/HexTextTest.java",
    "_test/NavIndex370Test.java",
    "_test/UpdateChecker370Test.java",
    "_test/ApiServer380Test.java",
    "_test/AiService380Test.java",
    "_test/ConfigPath380Test.java",
    "_test/cn/wxr/decompiler/core/SecurityAuditTest.java",
    "_test/cn/wxr/decompiler/core/http/WorkspaceTest.java",
    # v3.17.2
    "_test/cn/wxr/decompiler/core/AxmlFixture.java",
    "_test/cn/wxr/decompiler/core/MediaTypesTest.java",
    "_test/cn/wxr/decompiler/core/MappingFileTest.java",
    "_test/cn/wxr/decompiler/core/AxmlDecoderTest.java",
    "_test/cn/wxr/decompiler/core/ArscDecoderTest.java",
    "_test/cn/wxr/decompiler/core/ApkInfoTest.java",
    "_test/cn/wxr/decompiler/core/GradleExporterTest.java",
    # v3.18.0
    "_test/ArchiveBrowserTest.java",
    # v3.20.0
    "_test/cn/wxr/decompiler/core/http/ArchiveDecompileTest.java",
]

lines = []
failed = []


def log(s):
    lines.append(s)
    print(s)


def run(args, desc):
    p = subprocess.run(args, cwd=BASE, capture_output=True)
    out = (p.stdout or b"").decode("utf-8", "replace")
    err = (p.stderr or b"").decode("utf-8", "replace")
    log("===== %s =====" % desc)
    if out.strip():
        log(out.rstrip())
    if err.strip():
        log("[stderr] " + err.rstrip())
    log("exit=%d" % p.returncode)
    log("")
    return p.returncode


def main():
    env = dict(os.environ)
    if os.environ.get("JAVA_HOME"):
        env["PATH"] = os.path.join(os.environ["JAVA_HOME"], "bin") + os.pathsep + env.get("PATH", "")

    # 0) wxr 2026-12-04：先重新编译后端源码。
    #    之前的版本只编译测试源码，改了 src/ 后跑的还是旧 build/ 里的 class，
    #    导致源码修复「看起来没生效」——这是本次排查踩的最大坑。
    rc = run([JAVAC, "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8", "-g", "-nowarn",
              "-cp", "lib/rsyntaxtextarea.jar", "-d", "build", "@build/sources.txt"],
             "javac backend sources")
    if rc != 0:
        log("!! 后端源码编译失败，后续测试无意义")
        failed.append("javac-backend")
        _dump()
        return 1

    # 1) 编译测试源文件（CI 失败点就在这一步）
    os.makedirs(os.path.join(BASE, "build", "_test"), exist_ok=True)
    rc = run([JAVAC, "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8", "-nowarn",
              "-cp", "build", "-d", "build/_test"] + TEST_SOURCES,
             "javac test sources")
    if rc != 0:
        log("!! 测试源码编译失败 —— 与 CI 同一失败点")
        failed.append("javac")
        _dump()
        return 1

    # 2) 逐个跑测试
    for cls, arg in TESTS:
        # 与 selfcheck 保持一致：固定小初始堆，避免在内存吃紧的机器上
        # 因 "Could not reserve enough space for object heap" 假失败
        cmd = [JAVA, "-Xms32m", "-Xmx768m", "-Dfile.encoding=UTF-8",
               "-cp", CP, cls]
        if arg:
            cmd.append(arg)
        p = subprocess.run(cmd, cwd=BASE, capture_output=True, env=env)
        out = (p.stdout or b"").decode("utf-8", "replace")
        err = (p.stderr or b"").decode("utf-8", "replace")
        log("===== %s =====" % cls)
        if out.strip():
            log(out.rstrip())
        if err.strip():
            log("[stderr] " + err.rstrip())
        log("exit=%d" % p.returncode)
        log("")
        if p.returncode != 0:
            failed.append(cls)

    log("=== 汇总: %d 个测试, 失败 %d 个 ===" % (len(TESTS), len(failed)))
    if failed:
        log("FAILED: " + ", ".join(failed))
    else:
        log("core tests passed")
    _dump()
    return 1 if failed else 0


def _dump():
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))


if __name__ == "__main__":
    sys.exit(main())
