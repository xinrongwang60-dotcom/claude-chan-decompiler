#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
selfcheck.py —— 一条命令跑完全部本地门禁

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-07（v3.9.0）

背景：改完代码要跑的检查散在七八个脚本里（tools/check_workflow.py、
tools/ci_paths_check.py、tools/run_cli_smoke.py、十来个 _test/*.java），
每次发版前靠人肉回忆顺序，漏一项就得等 CI 红。

这个脚本把它们串成一条固定流水线，本地跑一遍等价于 CI 的 core tests 门禁：

    1. workflow 语法门禁（重复键会让 GitHub 直接 422）
    2. CI 路径入库核对（文件没进 git，CI 上 javac 就 file not found）
    3. 编译 src → build
    4. 复制资源（i18n properties / 图标 / 收款码，缺了 I18nTest 会挂）
    5. 打包 dist/ClaudeChan.jar
    6. 编译并运行 _test 下的全部测试类
    7. CLI 冒烟 + 退出码语义矩阵（AI/脚本靠它判断成败）

用法：
    python tools/selfcheck.py              # 全跑
    python tools/selfcheck.py --skip-build # 复用已有 build（只跑测试）
    python tools/selfcheck.py --only cli   # 只跑某一组
"""

import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# ---------------------------------------------------------------- 源码聚合读取
# v3.17.2 / v3.18.0：App.vue 与 ApiRoutes.java 都已被拆分。
# 门禁的原意是「这项能力是否还在」，不是「必须写在某个具体文件里」——
# 拆完还死盯单文件，结果就是十几项全红，门禁退化成噪音。
# 这里给"已拆分入口"定义聚合组：读它时把同组源文件一并拼进来。
_SPLIT_GROUPS = {
    os.path.join("web", "src", "App.vue"):
        (os.path.join("web", "src", "composables"), ".ts"),
    os.path.join("src", "cn", "wxr", "decompiler", "core", "http", "ApiRoutes.java"):
        (os.path.join("src", "cn", "wxr", "decompiler", "core", "http"), ".java"),
}


def read_union(path):
    """读源码文件；对已拆分的入口文件，返回「入口 + 同组全部源文件」的拼接内容。"""
    with open(path, "r", encoding="utf-8") as fh:
        base = fh.read()
    rel = os.path.relpath(os.path.abspath(path), os.path.abspath(BASE))
    grp = _SPLIT_GROUPS.get(rel)
    if not grp:
        return base
    folder, ext = grp
    out = [base]
    full = os.path.join(BASE, folder)
    if os.path.isdir(full):
        for name in sorted(os.listdir(full)):
            if name.endswith(ext) and not name.endswith(".test.ts"):
                try:
                    with open(os.path.join(full, name), "r", encoding="utf-8") as fh2:
                        out.append(fh2.read())
                except Exception:
                    pass
    return "\n".join(out)


# 需要编译并运行的测试类：(源码相对路径, 主类名, 额外参数)
TESTS = [
    ("_test/HistoryStoreTest.java", "HistoryStoreTest", []),
    ("_test/VersionHistory312Test.java", "VersionHistory312Test", []),
    ("_test/BinaryDump313Test.java", "BinaryDump313Test", []),
    ("_test/FormatDetectTest.java", "cn.wxr.decompiler.core.FormatDetectTest", []),
    ("_test/I18nTest.java", "cn.wxr.decompiler.core.I18nTest", []),
    ("_test/cn/wxr/decompiler/ui/SyntaxSniffTest.java", "cn.wxr.decompiler.ui.SyntaxSniffTest", []),
    ("_test/cn/wxr/decompiler/core/EngineOptionsTest.java", "cn.wxr.decompiler.core.EngineOptionsTest", []),
    ("_test/cn/wxr/decompiler/core/ConfigWhitelistTest.java", "cn.wxr.decompiler.core.ConfigWhitelistTest", []),
    ("_test/HexTextTest.java", "HexTextTest", []),
    ("_test/NavIndex370Test.java", "NavIndex370Test", []),
    ("_test/UpdateChecker370Test.java", "UpdateChecker370Test", []),
    ("_test/AiService380Test.java", "AiService380Test", []),
    ("_test/ConfigPath380Test.java", "ConfigPath380Test", []),
    ("_test/ChildHeap390Test.java", "cn.wxr.decompiler.core.ChildHeap390Test", []),
    ("_test/OfficeTextTest.java", "cn.wxr.decompiler.core.OfficeTextTest", []),
    ("_test/OfficeFormulaTest.java", "cn.wxr.decompiler.core.OfficeFormulaTest", []),
    ("_test/OfficeMixedContentTest.java", "cn.wxr.decompiler.core.OfficeMixedContentTest", []),
    ("_test/ArchiveBrowserTest.java", "cn.wxr.decompiler.core.ArchiveBrowserTest", []),
    ("_test/ContentSniffTest.java", "cn.wxr.decompiler.core.ContentSniffTest", []),
    ("_test/cn/wxr/decompiler/ui/DevFileCompatTest.java", "cn.wxr.decompiler.ui.DevFileCompatTest", []),
    ("_test/OfficeStressTest.java", "cn.wxr.decompiler.core.OfficeStressTest", []),
    ("_test/cn/wxr/decompiler/ui/SyntaxStateTest.java", "cn.wxr.decompiler.ui.SyntaxStateTest", []),
    # 真实打开 lib/cfr-bcv.jar 的 HTTP 桥接端到端测试
    ("_test/ApiServer380Test.java", "ApiServer380Test", ["lib/cfr-bcv.jar"]),
    # v3.17.2：6 个高风险核心类（此前零测试）
    ("_test/cn/wxr/decompiler/core/MediaTypesTest.java", "cn.wxr.decompiler.core.MediaTypesTest", []),
    ("_test/cn/wxr/decompiler/core/MappingFileTest.java", "cn.wxr.decompiler.core.MappingFileTest", []),
    ("_test/cn/wxr/decompiler/core/AxmlDecoderTest.java", "cn.wxr.decompiler.core.AxmlDecoderTest", []),
    ("_test/cn/wxr/decompiler/core/ArscDecoderTest.java", "cn.wxr.decompiler.core.ArscDecoderTest", []),
    ("_test/cn/wxr/decompiler/core/ApkInfoTest.java", "cn.wxr.decompiler.core.ApkInfoTest", []),
    ("_test/cn/wxr/decompiler/core/GradleExporterTest.java", "cn.wxr.decompiler.core.GradleExporterTest", []),
]

# v3.17.2：测试共用的辅助类（只提供构造数据的工具方法，没有 main）
TEST_HELPERS = [
    "_test/cn/wxr/decompiler/core/AxmlFixture.java",
]

# CLI 退出码语义矩阵：(说明, 参数列表, 期望退出码)
# 约定：0 = 成功，非 0 = 失败。AI Agent 与脚本靠这个判断，不能乱。
# v3.17.2：显式给 JVM 一个小的初始堆。
# 默认初始堆是物理内存的 1/64，在"32G 内存但被其他服务占满"的机器上
# 会直接 "Could not reserve enough space for object heap"，自检整体假失败。
# 固定成小初始堆 + 有上限的最大堆，自检就不再依赖当时的剩余内存。
JVM_ARGS = ["-Xms32m", "-Xmx768m"]

CLI_CASES = [
    ("--version 正常", ["--version"], 0),
    ("--tools 正常", ["--tools"], 0),
    ("--help 正常", ["--help"], 0),
    ("输入文件不存在", ["--list", "__NOPE__.jar"], 2),
    ("参数缺失（--search 少关键字）", ["--search", "__NOPE__.jar"], 2),
    ("--source 找不到类", ["--source", "lib/cfr-bcv.jar", "com.foo.NoSuchClass"], 2),
    ("--office 输入不存在", ["--office", "__NOPE__.docx"], 2),
    ("--text 输入不存在", ["--text", "__NOPE__.txt"], 2),
    # v3.19.0：包内条目读写（CLI 是 MCP / AI 工具的共同底座）
    ("--archive-formats 正常", ["--archive-formats"], 0),
    ("--archive-list 输入不存在", ["--archive-list", "__NOPE__.jar"], 2),
    ("--archive-read 输入不存在", ["--archive-read", "__NOPE__.jar!a.txt"], 2),
]

# v3.10.3 wxr：开发/配置文件后缀必须在五端一致，否则用户会遇到
# “文件对话框选不到 / 打不开 / 高亮不对”。新增后缀时必须同步五处。
DEVFILE_EXTS = (
    "txt text log ini conf cfg properties yml yaml toml env editorconfig gitignore "
    "gitattributes dockerignore npmrc gitmodules babelrc eslintrc prettierrc "
    "json jsonc json5 xml xsl xsd dtd wsdl tld tag fxml mxml pom svg "
    "html htm xhtml jsp vue svelte hbs handlebars "
    "css less scss sass js jsx mjs cjs mts cts ts tsx "
    "java kt kts scala groovy gradle py pyw pyi ipynb "
    "rb rake php phtml pl pm lua go rs swift c h cpp hpp cc cxx cs vb vbs "
    "sql mysql pgsql sh bash zsh fish bat cmd ps1 psm1 awk sed "
    "md markdown mdx rst tex csv tsv diff patch srt "
    "asm s v sv vhdl proto thrift tcl lisp clj cljs cljc edn d idl "
    "tf tfvars hcl graphql gql ex exs erl hrl hs lhs fs fsx fsproj jl sol "
    "coffee ftl vm liquid pug twig nix m mm f f90 for sty el scm as nsi "
    "bbcode pas dpr dfm zig nim make mk mf dockerfile cmake"
).split()


class Ctx(object):
    def __init__(self):
        self.results = []          # (分组, 名称, 是否通过, 备注)
        self.jdk = self._find_jdk()

    def _find_jdk(self):
        for env in ("CLAUDECHAN_JDK", "JAVA8_HOME"):
            p = os.environ.get(env)
            if p and os.path.isfile(os.path.join(p, "bin", "javac.exe" if os.name == "nt" else "javac")):
                return p
        for p in (r"D:\jdk8\jdk8u512-b09", r"D:\jdk8", os.environ.get("JAVA_HOME", "")):
            if p and os.path.isfile(os.path.join(p, "bin", "javac.exe" if os.name == "nt" else "javac")):
                return p
        return None

    def exe(self, name):
        suffix = ".exe" if os.name == "nt" else ""
        return os.path.join(self.jdk, "bin", name + suffix)

    def record(self, group, name, ok, note=""):
        self.results.append((group, name, ok, note))
        mark = "PASS" if ok else "FAIL"
        line = "  [%s] %-46s %s" % (mark, name, note)
        print(line.rstrip())
        return ok

    def summary(self):
        total = len(self.results)
        failed = [r for r in self.results if not r[2]]
        print("")
        print("=" * 78)
        if not failed:
            print("全部通过：%d 项" % total)
            print("=" * 78)
            return 0
        print("失败 %d / 共 %d 项：" % (len(failed), total))
        for g, n, _, note in failed:
            print("  - [%s] %s  %s" % (g, n, note))
        print("=" * 78)
        return 1


def run(cmd, cwd=None, timeout=1800, env=None):
    """跑子进程，返回 (退出码, 合并输出)。输出按 utf-8 优先、gbk 兜底解码。"""
    e = dict(os.environ)
    e["PYTHONIOENCODING"] = "utf-8"
    if env:
        e.update(env)
    try:
        p = subprocess.Popen(cmd, cwd=cwd or BASE, stdout=subprocess.PIPE,
                             stderr=subprocess.STDOUT, env=e)
        out, _ = p.communicate(timeout=timeout)
        code = p.returncode
    except subprocess.TimeoutExpired:
        p.kill()
        out, _ = p.communicate()
        return 124, (out or b"").decode("utf-8", "replace") + "\n[超时]"
    for enc in ("utf-8", "gbk"):
        try:
            return code, out.decode(enc)
        except Exception:
            continue
    return code, out.decode("utf-8", "replace")


def check_devfile_maps(ctx):
    """开发文件五端映射一致性：fileKind / langOf / TextFile / Electron / Swing。"""
    files = {
        "fileKind": os.path.join(BASE, "web", "src", "utils", "fileKind.ts"),
        "langOf": os.path.join(BASE, "web", "src", "components", "CodeEditor.vue"),
        "TextFile": os.path.join(BASE, "src", "cn", "wxr", "decompiler", "core", "TextFile.java"),
        "Electron": os.path.join(BASE, "web", "electron", "main.cjs"),
        "Syntax": os.path.join(BASE, "src", "cn", "wxr", "decompiler", "ui", "Syntax.java"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "开发文件映射一致性", False, "读取 %s 失败: %s" % (key, e))
            return

    # Java 源码里的 TEXT_EXTS 跨行用 + 拼接，先归一化成一段再查
    text_file_src = re.sub(r'"\s*\+\s*"', "", texts["TextFile"])

    missing = {}
    for ext in DEVFILE_EXTS:
        bad = []
        if ext in ("yml", "yaml"):
            in_kind = "ya?ml" in texts["fileKind"]
        else:
            in_kind = re.search(r"(?:\||\()(?:" + re.escape(ext) + r")\||\)", texts["fileKind"]) is not None
        if not in_kind:
            bad.append("fileKind")
        if re.search(r"\b" + re.escape(ext) + r"\s*:", texts["langOf"]) is None:
            bad.append("langOf")
        if ("|" + ext + "|") not in text_file_src:
            bad.append("TextFile")
        if ("'" + ext + "'") not in texts["Electron"]:
            bad.append("Electron")
        if ('EXT.put("' + ext + '"') not in texts["Syntax"]:
            bad.append("Syntax")
        if bad:
            missing[ext] = bad

    if missing:
        sample = "; ".join("%s→%s" % (k, ",".join(v)) for k, v in list(missing.items())[:12])
        ctx.record("门禁", "开发文件映射一致性", False, sample)
    else:
        ctx.record("门禁", "开发文件映射一致性", True, "%d 个后缀五端一致" % len(DEVFILE_EXTS))


def check_yaml_lint(ctx):
    """YAML 缩进识别与语法诊断回归（v3.10.4）。没有 node 时跳过，不影响 CI core。"""
    node = shutil.which("node")
    if not node:
        ctx.record("门禁", "YAML 语法诊断", True, "未找到 node，跳过")
        return
    script = os.path.join(BASE, "tools", "check_yaml_lint.js")
    code, out = run([node, script], cwd=BASE, timeout=120)
    note = ""
    if code != 0:
        note = " | ".join([l for l in out.strip().splitlines() if l.strip()][-3:])[:160]
    ctx.record("门禁", "YAML 语法诊断", code == 0, note)


def check_binary_guard_and_decompile(ctx):
    """v3.11.1：二进制误开乱码兜底 + 一键全量反编译入口必须齐全。"""
    files = {
        "routes": os.path.join(BASE, "src", "cn", "wxr", "decompiler", "core", "http", "ApiRoutes.java"),
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "store": os.path.join(BASE, "web", "src", "stores", "app.ts"),
        "client": os.path.join(BASE, "web", "src", "api", "client.ts"),
        "test": os.path.join(BASE, "_test", "ApiServer380Test.java"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
        "en": os.path.join(BASE, "web", "src", "locales", "en.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "二进制兜底与一键反编译", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "routes": ["/api/project/decompile", "ContentSniff.sniff(f)", "r.put(\"blocked\", true)",
                   "ensureFullDecompiled"],
        "app": ["preSniff", "sk === 'pdf'", "sk === 'archive'", "decompileAll"],
        "store": ["r.binary || (r as any).blocked", "sniffKind === 'pdf'", "sniffKind === 'archive'"],
        "client": ["decompileProject", "/api/project/decompile"],
        "test": ["一键全量反编译接口可用", "PDF 二进制阻止按文本读取"],
        "zh": ["decompileAll:", "decompileRefresh:"],
        "en": ["decompileAll:", "decompileRefresh:"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "二进制兜底与一键反编译", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_print_center(ctx):
    """v3.11.0：打印中心必须在菜单、桥接、内容生成与主进程四端齐全。"""
    files = {
        "main": os.path.join(BASE, "web", "electron", "main.cjs"),
        "preload": os.path.join(BASE, "web", "electron", "preload.cjs"),
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "dialog": os.path.join(BASE, "web", "src", "components", "PrintDialog.vue"),
        "content": os.path.join(BASE, "web", "src", "utils", "printContent.ts"),
        "print": os.path.join(BASE, "web", "electron", "print.cjs"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
        "en": os.path.join(BASE, "web", "src", "locales", "en.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "打印中心", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "main": ["initPrinting(() => mainWindow)"],
        "preload": ["printPrinters:", "printRender:", "printDo:", "printUrl:",
                    "printSavePdf:", "printSaveUrl:"],
        "app": ["showPrint", "PrintDialog v-model", "print: () => openPrint()", "openPrint()"],
        "dialog": ["buildPrintPayload", "pageRanges", "marginTop", "printSavePdf"],
        "content": ["buildPrintPayload", "wordHtml", "excelHtml", "pptHtml",
                    "mode: 'pdf'", "cc-print-grid"],
        "print": ["cc-print-printers", "cc-print-render", "cc-print-do",
                  "cc-print-url", "getPrintersAsync", "printToPDF"],
        "zh": ["print: '打印 / 打印预览'"],
        "en": ["print: 'Print / Print Preview'"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "打印中心", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_print_runtime(ctx):
    """v3.11.0：用假 Electron 驱动真实 print.cjs，验证打印配置与 IPC。"""
    node = shutil.which("node")
    if not node:
        ctx.record("门禁", "打印运行时回归", True, "未找到 node，跳过")
        return
    script = os.path.join(BASE, "tools", "check_print_runtime.cjs")
    code, out = run([node, script], cwd=BASE, timeout=120)
    note = ""
    if code != 0:
        note = " | ".join([l for l in out.strip().splitlines() if l.strip()][-3:])[:160]
    ctx.record("门禁", "打印运行时回归", code == 0, note)


def check_startup_files_runtime(ctx):
    """v3.12.1：假 Electron 驱动 startup-files.cjs，验证图标拖放启动打开链路。"""
    node = shutil.which("node")
    if not node:
        ctx.record("门禁", "图标拖放启动回归", True, "未找到 node，跳过")
        return
    script = os.path.join(BASE, "tools", "check_startup_files_runtime.cjs")
    code, out = run([node, script], cwd=BASE, timeout=120)
    note = ""
    if code != 0:
        note = " | ".join([l for l in out.strip().splitlines() if l.strip()][-3:])[:160]
    ctx.record("门禁", "图标拖放启动回归", code == 0, note)


def check_auto_update_runtime(ctx):
    """v3.10.8：用假 Electron 驱动真实 updater.cjs，验证检查/下载/安装链路。"""
    node = shutil.which("node")
    if not node:
        ctx.record("门禁", "自动更新运行时回归", True, "未找到 node，跳过")
        return
    script = os.path.join(BASE, "tools", "check_auto_update_runtime.cjs")
    code, out = run([node, script], cwd=BASE, timeout=120)
    note = ""
    if code != 0:
        note = " | ".join([l for l in out.strip().splitlines() if l.strip()][-3:])[:160]
    ctx.record("门禁", "自动更新运行时回归", code == 0, note)


def check_file_path_actions(ctx):
    """v3.10.5：打开文件的完整路径复制与系统定位必须五端齐全。"""
    files = {
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "main": os.path.join(BASE, "web", "electron", "main.cjs"),
        "preload": os.path.join(BASE, "web", "electron", "preload.cjs"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
        "en": os.path.join(BASE, "web", "src", "locales", "en.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "文件路径操作", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "app": ["copyPath: () => copyActivePath()", "openLocation: () => revealActiveFile()", "function copyPathOf", "function revealPathOf"],
        "main": ["ipcMain.handle('cc-copy-text'", "ipcMain.handle('cc-reveal-file'", "clipboard.writeText", "shell.showItemInFolder"],
        "preload": ["copyText: (text)", "showItemInFolder: (filePath)"],
        "zh": ["copyFullPath:", "openLocation:"],
        "en": ["copyFullPath:", "openLocation:"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "文件路径操作", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_frontend_ux(ctx):
    """v3.10.6：打开/关闭提示与状态栏路径必须齐全，避免优化被回退。"""
    files = {
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
        "en": os.path.join(BASE, "web", "src", "locales", "en.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "前端体验提示", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "app": ["openingName", "closeTabsWithFeedback", "notifyOpened", "statusPath", "store.openMedia(path)"],
        "zh": ["opening:", "opened:", "openedReused:", "closed:", "closedMany:", "closeDirtyDetail:", "recentCleared:"],
        "en": ["opening:", "opened:", "openedReused:", "closed:", "closedMany:", "closeDirtyDetail:", "recentCleared:"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "前端体验提示", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_auto_update(ctx):
    """v3.10.8：安装包自动更新链路必须完整，防止只装依赖不接线。"""
    files = {
        "main": os.path.join(BASE, "web", "electron", "main.cjs"),
        "updater": os.path.join(BASE, "web", "electron", "updater.cjs"),
        "preload": os.path.join(BASE, "web", "electron", "preload.cjs"),
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "builder": os.path.join(BASE, "web", "electron-builder.config.ts"),
        "workflow": os.path.join(BASE, ".github", "workflows", "release.yml"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
        "en": os.path.join(BASE, "web", "src", "locales", "en.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "安装包自动更新", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "main": ["require('./updater.cjs')", "initAutoUpdater()", "stopAutoUpdater()"],
        "updater": ["electron-updater", "setFeedURL", "autoDownload = true",
                    "autoInstallOnAppQuit = true", "cc-update-check", "cc-update-install"],
        "preload": ["getUpdateState", "checkUpdates", "installUpdate", "onUpdateEvent"],
        "app": ["checkUpdate: () => checkUpdates(true)", "initUpdateBridge", "updateCardVisible",
                "installUpdate", "openUpdateRelease"],
        "builder": ["publish: [", "provider: 'github'", "repo: 'claude-chan-decompiler'"],
        "workflow": ["web/release/latest*.yml", "web/release/*.blockmap"],
        "zh": ["checkUpdate:", "updateFound:", "updateReady:", "updateInstall:", "updateDirty:"],
        "en": ["checkUpdate:", "updateFound:", "updateReady:", "updateInstall:", "updateDirty:"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "安装包自动更新", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_version_history(ctx):
    """v3.12.0：文件版本管理链路必须完整——后端 HistoryStore + HTTP + 前端面板 + 文案。"""
    files = {
        "store": os.path.join(BASE, "src", "cn", "wxr", "decompiler", "core", "HistoryStore.java"),
        "api": os.path.join(BASE, "src", "cn", "wxr", "decompiler", "core", "http", "ApiRoutes.java"),
        "client": os.path.join(BASE, "web", "src", "api", "client.ts"),
        "panel": os.path.join(BASE, "web", "src", "components", "HistoryPanel.vue"),
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
        "en": os.path.join(BASE, "web", "src", "locales", "en.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "版本管理", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "store": ["ensureOrigin", "commitSession", "identify", "originVault", "sealOrigin", '"session"'],
        "api": ["/api/history/open", "/api/history/versions", "/api/history/session",
                "/api/history/restore", "/api/history/content", "HistoryStore.ensureOrigin",
                "HistoryStore.beforeWrite"],
        "client": ["historyOpen", "historyVersions", "historySession", "historyRestore", "historyContent"],
        "panel": ["HistoryVersion", "immutable", "restore", "preview", "historyGroups"],
        "app": ["backupOriginOnOpen", "historySession", ":path=\"historyPath\""],
        "zh": ["版本历史", "不可变原版", "还原", "预览"],
        "en": ["Version History", "Immutable original", "Restore", "Preview"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "版本管理", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_icon_drop_open(ctx):
    """v3.12.1：拖文件到软件图标打开的链路必须完整（主进程→preload→前端）。"""
    files = {
        "module": os.path.join(BASE, "web", "electron", "startup-files.cjs"),
        "main": os.path.join(BASE, "web", "electron", "main.cjs"),
        "preload": os.path.join(BASE, "web", "electron", "preload.cjs"),
        "app": os.path.join(BASE, "web", "src", "App.vue"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "图标拖放启动", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "module": ["requestSingleInstanceLock", "second-instance", "open-file",
                   "extractOpenPaths", "cc-consume-open-files"],
        "main": ["initStartupFiles", "startupFiles.gotLock", "app.quit()"],
        "preload": ["consumeOpenFiles", "onOpenFilesAvailable", "cc-open-files-available"],
        "app": ["drainStartupFiles", "onOpenFilesAvailable", "handleOpen(p)"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "图标拖放启动", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_binary_viewer(ctx):
    """v3.13.0：原生二进制十六进制查看 + 文件夹树按类型打开 + 逐级浏览优化链路必须完整。"""
    files = {
        "core": os.path.join(BASE, "src", "cn", "wxr", "decompiler", "core", "BinaryDump.java"),
        "api": os.path.join(BASE, "src", "cn", "wxr", "decompiler", "core", "http", "ApiRoutes.java"),
        "client": os.path.join(BASE, "web", "src", "api", "client.ts"),
        "viewer": os.path.join(BASE, "web", "src", "components", "BinaryViewer.vue"),
        "kind": os.path.join(BASE, "web", "src", "utils", "fileKind.ts"),
        "content": os.path.join(BASE, "web", "src", "components", "ContentViewer.vue"),
        "store": os.path.join(BASE, "web", "src", "stores", "app.ts"),
        "tree": os.path.join(BASE, "web", "src", "components", "FileTree.vue"),
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "二进制查看与逐级浏览", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "core": ["MAX_PAGE_BYTES", "header(", "dump(", "strings(", "Format.PE_DLL", "Format.ELF"],
        "api": ["/api/binary/info", "/api/binary/dump", "/api/binary/strings", 'c.q("rel"'],
        "client": ["binaryInfo", "binaryDump", "binaryStrings", "sniffRel"],
        "viewer": ["HexRow", "loadPage", "loadStrings", "cc-bin-ascii"],
        "kind": ["'binary'", "BINARY_EXT_RE"],
        "content": ["BinaryViewer", "kind === 'binary'"],
        "store": ["openBinary", "sniffRel", "realPath", "sourcePath: realPath"],
        "tree": ["applyExpanded", "expandAll", "collapseAll", "revealActive", "BIG_TREE"],
        "app": ["kind === 'binary'", "Array.from(e.dataTransfer?.files", "for (const p of paths)"],
        "zh": ["展开全部", "折叠全部", "定位当前"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "二进制查看与逐级浏览", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_external_change(ctx):
    """v3.13.1：外部改动检测 + 拖图标启动目录修复链路必须完整。"""
    files = {
        "api": os.path.join(BASE, "src", "cn", "wxr", "decompiler", "core", "http", "ApiRoutes.java"),
        "client": os.path.join(BASE, "web", "src", "api", "client.ts"),
        "store": os.path.join(BASE, "web", "src", "stores", "app.ts"),
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "main": os.path.join(BASE, "web", "electron", "main.cjs"),
        "startup": os.path.join(BASE, "web", "electron", "startup-files.cjs"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "外部改动检测与拖放修复", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "api": ['/api/file/stat', '"mtime"'],
        "client": ["statFile", "interface FileStat"],
        "store": ["attachDiskStat", "checkDiskChanged", "reloadFromDisk", "refreshDiskStat", "diskMtime"],
        "app": ["checkExternalChange", "startExternalCheck", "externalChangedTitle", "onWindowFocus"],
        "main": ["pendingOpen.size > 0", "setTimeout(notifyOpenFiles"],
        "startup": ["allowDirs", "st.isDirectory()"],
        "zh": ["文件已在外部更改", "重新加载"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "外部改动检测与拖放修复", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_toast_ui(ctx):
    """v3.14.0：美观通知 UI 必须完整接入——组件+composable+挂载+关键操作替换。"""
    files = {
        "composable": os.path.join(BASE, "web", "src", "composables", "toast.ts"),
        "host": os.path.join(BASE, "web", "src", "components", "ToastHost.vue"),
        "app": os.path.join(BASE, "web", "src", "App.vue"),
        "store": os.path.join(BASE, "web", "src", "stores", "app.ts"),
        "binary": os.path.join(BASE, "web", "src", "components", "BinaryViewer.vue"),
        "zh": os.path.join(BASE, "web", "src", "locales", "zh.ts"),
        "en": os.path.join(BASE, "web", "src", "locales", "en.ts"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "美观通知UI", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "composable": ["export const toast", "ToastType", "MAX", "subscribe", "ToastAction", "action?: ToastAction"],
        "host": ["TransitionGroup", "toast-progress", "@animationend", "toast-pop", "toast-shrink",
                 "toast-ripple", "spawnRipple", "runAction", "toast-card:hover", ":active", "toast-check"],
        "app": ["ToastHost", "toast.success", "toast.info", "toast.warning", "toast.error",
                "notifyOpened", "notifyClosed", "onDragOver", "onDropFiles", "showItemInFolder(fullPath)"],
        "store": ["cc-reload-binary"],
        "binary": ["cc-reload-binary", "onReloadBinary"],
        "zh": ["打开成功", "已复制路径", "关闭文件", "点击复制", "关闭通知", "反编译完成"],
        "en": ["Opened successfully", "Path copied", "Close file", "Click to copy", "Dismiss", "Decompile complete"],
    }
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    ctx.record("门禁", "美观通知UI", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:6]))


def check_archive_left_tree(ctx):
    """v3.15.0：压缩包目录树必须在左侧 FileTree 显示，中间只做预览，选中态共享。"""
    files = {
        "store": os.path.join(BASE, "web", "src", "stores", "app.ts"),
        "tree": os.path.join(BASE, "web", "src", "components", "FileTree.vue"),
        "viewer": os.path.join(BASE, "web", "src", "components", "ArchiveViewer.vue"),
    }
    texts = {}
    for key, path in files.items():
        try:
            with open(path, "r", encoding="utf-8") as fh:
                texts[key] = read_union(path)
        except Exception as e:
            ctx.record("门禁", "压缩包左侧树", False, "读取 %s 失败: %s" % (key, e))
            return
    checks = {
        "store": ["selectArchiveEntry", "selected?: string"],
        "tree": ["isArchive", "arc.value?.entries", "selectArchiveEntry", "dirPaths", "onNodeClick"],
        "viewer": ["store.selectArchiveEntry", "selectedPath, (p)", "cc-archive-preview", "点击左侧目录树"],
    }
    # 中间不该再重复渲染内部目录树
    forbidden = {"viewer": ["cc-archive-tree-title", "const nodes = computed", "function choose(", "function toggle("]}
    missing = []
    for key, needles in checks.items():
        for needle in needles:
            if needle not in texts[key]:
                missing.append("%s:%s" % (key, needle))
    for key, needles in forbidden.items():
        for needle in needles:
            if needle in texts[key]:
                missing.append("%s(残留):%s" % (key, needle))
    ctx.record("门禁", "压缩包左侧树", not missing,
               "" if not missing else "缺少/残留 " + ", ".join(missing[:6]))


def check_open_source_health(ctx):
    """v3.16.0：开源与工程卫生——LICENSE/CONTRIBUTING、前端测试与 lint、包体瘦身、示例工程。"""
    missing = []

    # 1) 开源基础文件
    lic = os.path.join(BASE, "LICENSE")
    if not os.path.isfile(lic):
        missing.append("缺少 LICENSE")
    else:
        with open(lic, "r", encoding="utf-8") as fh:
            if "MIT License" not in fh.read():
                missing.append("LICENSE 非 MIT")
    if not os.path.isfile(os.path.join(BASE, "CONTRIBUTING.md")):
        missing.append("缺少 CONTRIBUTING.md")

    # 2) 前端测试与 lint/格式化配置 + 脚本
    # v3.17.2：补 Prettier，并把 store / api 单测纳入门禁（此前只有 fileKind 一个测试文件）
    for rel in (
        "web/vitest.config.ts",
        "web/eslint.config.js",
        "web/prettier.config.mjs",
        "web/.prettierignore",
        "web/src/utils/fileKind.test.ts",
        "web/src/stores/app.test.ts",
        "web/src/api/client.test.ts",
        "web/src/locales/locales.test.ts",
    ):
        if not os.path.isfile(os.path.join(BASE, rel)):
            missing.append("缺少 " + rel)
    pkg_path = os.path.join(BASE, "web", "package.json")
    try:
        import json as _json
        with open(pkg_path, "r", encoding="utf-8") as fh:
            pkg = _json.load(fh)
        scripts = pkg.get("scripts", {})
        for s in ("test", "lint", "typecheck", "format", "format:check"):
            if s not in scripts:
                missing.append("package.json 缺脚本 " + s)
        dev = pkg.get("devDependencies", {})
        for d in ("vitest", "eslint", "prettier"):
            if d not in dev:
                missing.append("缺 devDependency " + d)
    except Exception as e:
        missing.append("读 package.json 失败: %s" % e)

    # 3) 包体瘦身配置
    eb = os.path.join(BASE, "web", "electron-builder.config.ts")
    try:
        with open(eb, "r", encoding="utf-8") as fh:
            ebt = fh.read()
        if "compression" not in ebt or "'normal'" not in ebt:
            missing.append("electron-builder 未用 normal 压缩")
        if "electronLanguages" not in ebt:
            missing.append("未裁剪 electronLanguages")
        if "demo/demo.jar" not in ebt:
            missing.append("示例工程未打进 extraResources")
    except Exception as e:
        missing.append("读 electron-builder.config.ts 失败: %s" % e)

    # 4) 示例工程与「一键加载示例」链路
    if not os.path.isfile(os.path.join(BASE, "demo", "demo.jar")):
        missing.append("缺少 demo/demo.jar")
    for rel, needles in (
        ("web/electron/main.cjs", ["cc-demo-file"]),
        ("web/electron/preload.cjs", ["getDemoFile"]),
        ("web/src/App.vue", ["openDemo", "ccElectron?.getDemoFile"]),
        ("web/src/locales/zh.ts", ["demoButton"]),
        ("web/src/locales/en.ts", ["demoButton"]),
    ):
        p = os.path.join(BASE, rel)
        try:
            t = read_union(p)
            for n in needles:
                if n not in t:
                    missing.append("%s 缺 %s" % (rel, n))
        except Exception as e:
            missing.append("读 %s 失败: %s" % (rel, e))

    # 5) CI 桌面包 job 必须显式 --publish never（避免缺 GH_TOKEN 时 failure）
    wf = os.path.join(BASE, ".github", "workflows", "release.yml")
    try:
        with open(wf, "r", encoding="utf-8") as fh:
            wft = fh.read()
        if "--publish never" not in wft:
            missing.append("CI 未加 --publish never")
        if "CC_COMPRESSION" not in wft:
            missing.append("CI 未设 CC_COMPRESSION")
    except Exception as e:
        missing.append("读 release.yml 失败: %s" % e)

    ctx.record("门禁", "开源卫生与包体瘦身", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:8]))


def check_audit_workspace_ide(ctx):
    """v3.17.0：一键安全审计、多工程工作区、IDE 插件的四端一致性门禁。"""
    missing = []

    def need(rel, needles):
        p = os.path.join(BASE, rel)
        try:
            t = read_union(p)
            for n in needles:
                if n not in t:
                    missing.append("%s 缺 %s" % (rel, n))
        except Exception as e:
            missing.append("读 %s 失败: %s" % (rel, e))

    # 1) 审计引擎：14 类规则 id 必须都在（少一条就是功能退化）
    need("src/cn/wxr/decompiler/core/SecurityAudit.java", [
        "SECRET_PRIVATE_KEY", "SECRET_CLOUD_KEY", "SECRET_JDBC", "SECRET_ASSIGN",
        "EXEC_COMMAND", "DESER_OBJECT", "DYN_LOAD", "WEBVIEW_JS",
        "CRYPTO_WEAK", "NET_HTTP", "PATH_TRAVERSAL", "REFLECT",
        "NET_IP", "STORAGE_PUBLIC",
        "toMarkdown", "toMap", "mask(",
    ])

    # 2) 四端接线：API / CLI / AI 工具桥 / MCP
    need("src/cn/wxr/decompiler/core/http/ApiRoutes.java", ['"/api/audit/run"', '"/api/audit/save"'])
    need("src/cn/wxr/decompiler/core/Cli.java", ['"--audit"', '"--fail-on"', '"--md"'])
    need("src/cn/wxr/decompiler/core/AiBridge.java", ['"audit"'])
    need("tools/mcp/claude_chan_mcp.py", ['"name": "audit"', "def t_audit"])

    # 3) 多工程工作区
    need("src/cn/wxr/decompiler/core/http/ApiRoutes.java", [
        "/api/workspace/list", "/api/workspace/tree",
        "/api/workspace/activate", "/api/workspace/close",
        "class OpenItem", "addOpen", "closeOpen",
    ])
    need("web/src/api/client.ts", ["workspaceList", "workspaceActivate", "workspaceClose"])
    need("web/src/stores/app.ts", ["loadWorkspace", "activateRoot", "closeRoot"])
    need("web/src/components/FileTree.vue", ["isRoot", "rootId", "multi"])

    # 4) 前端审计面板与入口
    need("web/src/components/SecurityAudit.vue", ["defineModel", "auditRun", "exportReport"])
    need("web/src/App.vue", ["SecurityAudit", "openAudit"])

    # 5) IDE 插件
    need("plugins/vscode/package.json", ["claudechan.audit", "claudechan.decompile"])
    need("plugins/vscode/src/extension.ts", ["--audit", "acquireVsCodeApi", "claudechan.auditCurrent"])
    need("plugins/jetbrains/src/main/resources/META-INF/plugin.xml", ["ClaudeChan.Audit", "ClaudeChan.Decompile"])
    need("plugins/jetbrains/src/main/kotlin/com/wxr/claudechan/AuditDialog.kt", ["renderHtml", "renderMarkdown"])
    need("plugins/jetbrains/external-tools/ClaudeChan-tools.xml", ["--audit"])

    # 6) 回归测试必须存在（改了引擎却没测试，等于裸奔）
    for rel in ("_test/cn/wxr/decompiler/core/SecurityAuditTest.java",
                "_test/cn/wxr/decompiler/core/http/WorkspaceTest.java",
                "_test/fixtures/audit-demo.jar"):
        if not os.path.exists(os.path.join(BASE, rel)):
            missing.append("缺少 " + rel)

    ctx.record("门禁", "审计/工作区/IDE 四端一致", not missing,
               "" if not missing else "缺少 " + ", ".join(missing[:8]))


def check_stdout_purity(ctx):
    """v3.17.2：stdout 是 CLI 的输出契约，库代码不许往里打日志。

    背景：`--audit` 输出 JSON、`--tools` 输出工具清单、`--apk-info` 输出摘要，
    AI Agent 与 CI 直接解析 stdout。库代码里任何一句 System.out.println 调试
    都会让 JSON 解析失败，而且这种 bug 只在特定分支触发，人工很难发现。

    规则：只有两个入口文件可以写 stdout —— Cli.java（命令输出）与 Main.java
    （GUI 入口的 --probe/--apk-info 等探针命令）。其余一律走 core/Log（写 stderr）。
    """
    allowed = {
        os.path.join("src", "cn", "wxr", "decompiler", "core", "Cli.java"),
        os.path.join("src", "cn", "wxr", "decompiler", "Main.java"),
        # Log.probe 是唯一被允许在 DEBUG 级别写 stdout 的地方
        os.path.join("src", "cn", "wxr", "decompiler", "core", "Log.java"),
    }
    offenders = []
    for root, _dirs, files in os.walk(os.path.join(BASE, "src")):
        for f in files:
            if not f.endswith(".java"):
                continue
            full = os.path.join(root, f)
            rel = os.path.relpath(full, BASE)
            if rel in allowed:
                continue
            try:
                with open(full, "r", encoding="utf-8") as fh:
                    for i, line in enumerate(fh, 1):
                        if "System.out." in line:
                            offenders.append("%s:%d" % (rel.replace("\\", "/"), i))
                            break
            except Exception:
                pass
    ctx.record("门禁", "stdout 纯净（库代码不写 stdout）", not offenders,
               "" if not offenders else "违规: " + ", ".join(offenders[:6]))


def step_gates(ctx):
    print("\n-- 1/5 静态门禁 --")
    for script, name in ((r"tools\check_workflow.py" if os.name == "nt" else "tools/check_workflow.py",
                          "workflow 语法门禁"),
                         (r"tools\ci_paths_check.py" if os.name == "nt" else "tools/ci_paths_check.py",
                          "CI 路径入库核对")):
        code, out = run([sys.executable, os.path.join(BASE, script)])
        note = ""
        if code != 0:
            tail = [l for l in out.strip().splitlines() if l.strip()][-3:]
            note = " | ".join(tail)[:160]
        ctx.record("门禁", name, code == 0, note)

    check_devfile_maps(ctx)
    check_yaml_lint(ctx)
    check_file_path_actions(ctx)
    check_frontend_ux(ctx)
    check_auto_update(ctx)
    check_auto_update_runtime(ctx)
    check_print_center(ctx)
    check_print_runtime(ctx)
    check_binary_guard_and_decompile(ctx)
    check_version_history(ctx)
    check_icon_drop_open(ctx)
    check_binary_viewer(ctx)
    check_external_change(ctx)
    check_toast_ui(ctx)
    check_archive_left_tree(ctx)
    check_open_source_health(ctx)
    check_audit_workspace_ide(ctx)
    check_stdout_purity(ctx)
    check_startup_files_runtime(ctx)

    # wxr 2026-12-08：用户明确要求“每次更新同步桌面包，旧包不要残留”。
    # 本地有 web/release 时必须核对它确实比 web/dist 与 dist/ClaudeChan.jar 新；
    # CI 上通常不产桌面包，目录不存在就跳过，不影响 core 门禁。
    check_desktop_freshness(ctx)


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


def check_desktop_freshness(ctx):
    """桌面包陈旧门禁：防止只改了 web/dist / jar，却把旧 app.asar 交付给用户。"""
    release = os.path.join(BASE, "web", "release")
    if not os.path.isdir(release):
        ctx.record("门禁", "桌面包陈旧检查", True, "未生成 web/release，跳过")
        return

    required = {
        "app.asar": os.path.join(release, "win-unpacked", "resources", "app.asar"),
        "app.jar": os.path.join(release, "win-unpacked", "resources", "app", "ClaudeChan.jar"),
        "installer.exe": os.path.join(release, "ClaudeChan-latest.exe"),
        "installer.msi": os.path.join(release, "ClaudeChan-latest.msi"),
        # v3.10.8：没有 latest.yml，自动更新就发现不了新版。
        "latest.yml": os.path.join(release, "latest.yml"),
    }
    missing = [name for name, path in required.items() if not os.path.isfile(path)]
    if missing:
        ctx.record("门禁", "桌面包陈旧检查", False, "缺少: " + ", ".join(missing))
        return

    web_index = os.path.join(BASE, "web", "dist", "index.html")
    src_jar = os.path.join(BASE, "dist", "ClaudeChan.jar")
    if not os.path.isfile(web_index) or not os.path.isfile(src_jar):
        ctx.record("门禁", "桌面包陈旧检查", False, "缺少 web/dist/index.html 或 dist/ClaudeChan.jar")
        return

    asar_mt = os.path.getmtime(required["app.asar"])
    problems = []
    if asar_mt + 2 < os.path.getmtime(web_index):
        problems.append("app.asar 比 web/dist 旧")
    # 用内容哈希而不是 mtime：selfcheck 重建 jar 后 mtime 会变，
    # 但只要内容一致就不该误报桌面包陈旧。
    if jar_fingerprint(required["app.jar"]) != jar_fingerprint(src_jar):
        problems.append("app.jar 与 dist/ClaudeChan.jar 内容不一致")
    for name in ("installer.exe", "installer.msi"):
        if os.path.getmtime(required[name]) + 2 < asar_mt:
            problems.append(name + " 比 app.asar 旧")
    ctx.record("门禁", "桌面包陈旧检查", not problems,
               "" if not problems else "；".join(problems))


def step_build(ctx):
    print("\n-- 2/5 编译与打包 --")
    if not ctx.jdk:
        ctx.record("构建", "定位 JDK8", False, "找不到 javac，设 CLAUDECHAN_JDK 或 JAVA8_HOME")
        return False
    print("  JDK: " + ctx.jdk)

    build = os.path.join(BASE, "build")
    if os.path.isdir(build):
        shutil.rmtree(build, ignore_errors=True)
    os.makedirs(build)

    sources = []
    for root, _, files in os.walk(os.path.join(BASE, "src")):
        for f in files:
            if f.endswith(".java"):
                sources.append(os.path.join(root, f))
    listfile = os.path.join(build, "sources.txt")
    with open(listfile, "w", encoding="utf-8") as fh:
        fh.write("\n".join(sources))

    code, out = run([ctx.exe("javac"), "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8",
                     "-g", "-nowarn", "-cp", os.path.join(BASE, "lib", "rsyntaxtextarea.jar"),
                     "-d", build, "@" + listfile])
    if not ctx.record("构建", "编译 src（%d 个文件）" % len(sources), code == 0,
                      "" if code == 0 else out.strip().splitlines()[-1][:160]):
        return False

    # 资源必须进 build：I18nTest 读 classpath 下的 res/i18n/*.properties
    res_i18n = os.path.join(build, "res", "i18n")
    os.makedirs(res_i18n, exist_ok=True)
    src_i18n = os.path.join(BASE, "res", "i18n")
    n_props = 0
    if os.path.isdir(src_i18n):
        for f in os.listdir(src_i18n):
            if f.endswith(".properties"):
                shutil.copy(os.path.join(src_i18n, f), os.path.join(res_i18n, f))
                n_props += 1
    icons = os.path.join(BASE, "icons")
    if os.path.isdir(icons):
        # wxr 2026-12-10：只放行带尺寸后缀的图标，和 build_full.py 保持一致。
        # claude_chan_master.png（1.2MB 原图）没有任何代码引用，打进 jar 纯属浪费包体。
        _sizes = ("16", "32", "48", "64", "128", "256")
        for f in os.listdir(icons):
            if f.startswith("claude_chan_") and f.endswith(".png"):
                if f.rsplit(".", 1)[0].rsplit("_", 1)[-1] not in _sizes:
                    continue
                shutil.copy(os.path.join(icons, f), os.path.join(build, "res", f))
    donate = os.path.join(BASE, "res", "donate.png")
    if os.path.isfile(donate):
        shutil.copy(donate, os.path.join(build, "donate.png"))
    ctx.record("构建", "复制资源（i18n %d 份）" % n_props, n_props > 0,
               "" if n_props > 0 else "res/i18n 为空，I18nTest 会失败")

    # RSyntaxTextArea 合并进主 jar（免 Class-Path）
    code, out = run([ctx.exe("jar"), "xf", os.path.join(BASE, "lib", "rsyntaxtextarea.jar")], cwd=build)
    if code != 0:
        ctx.record("构建", "解包 rsyntaxtextarea", False, out.strip()[:160])
        return False

    dist = os.path.join(BASE, "dist")
    os.makedirs(dist, exist_ok=True)
    jar = os.path.join(dist, "ClaudeChan.jar")
    if os.path.isfile(jar):
        os.remove(jar)
    # wxr 2026-12-10：build/sources.txt 是 javac 的 @argfile，放在 jar 根目录里会被
    # `jar cfe -C build .` 一起打进去，污染 jar 内容。打包期间临时挪到系统临时目录，
    # 打完放回（run_ci_tests.py / ci_paths_check.py 还要读 build/sources.txt）。
    # 注意 stash 不能放在 build/ 里面，否则换个名字照样被打进 jar。
    stash = os.path.join(tempfile.gettempdir(), "cc_selfcheck_sources.txt")
    moved = False
    if os.path.isfile(listfile):
        shutil.move(listfile, stash)
        moved = True
    try:
        code, out = run([ctx.exe("jar"), "cfe", jar, "cn.wxr.decompiler.Main", "-C", build, "."])
    finally:
        if moved:
            shutil.move(stash, listfile)
    ok = code == 0 and os.path.isfile(jar)
    ctx.record("构建", "打包 dist/ClaudeChan.jar", ok,
               "%.1fMB" % (os.path.getsize(jar) / 1048576.0) if ok else out.strip()[:160])
    if not ok:
        return False

    # wxr 2026-12-10：jar 根目录只允许这 5 个顶层条目。曾经 sources.txt（javac @argfile）
    # 和 claude_chan_master.png（1.2MB 无引用原图）被误打进 jar，包体白胖 1.2MB，
    # 而且没人会发现——加一条门禁钉死。
    allowed = {"META-INF", "Name", "cn", "org", "res", "donate.png"}
    with zipfile.ZipFile(jar) as zf:
        tops = {n.split("/", 1)[0] for n in zf.namelist() if n and not n.endswith("/")}
    junk = sorted(tops - allowed)
    ctx.record("构建", "jar 根目录无杂物", not junk,
               "" if not junk else "多出: " + ", ".join(junk))
    return True


def step_tests(ctx):
    print("\n-- 3/5 单元与集成测试 --")
    build = os.path.join(BASE, "build")
    testout = os.path.join(build, "_test")
    os.makedirs(testout, exist_ok=True)

    srcs = [os.path.join(BASE, t[0]) for t in TESTS]
    srcs += [os.path.join(BASE, h) for h in TEST_HELPERS]
    missing = [s for s in srcs if not os.path.isfile(s)]
    if missing:
        ctx.record("测试", "测试源文件齐全", False, "缺失: " + ", ".join(os.path.basename(m) for m in missing))
        return
    code, out = run([ctx.exe("javac"), "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8",
                     "-nowarn", "-cp", build, "-d", testout] + srcs)
    if not ctx.record("测试", "编译 %d 个测试类" % len(srcs), code == 0,
                      "" if code == 0 else out.strip().splitlines()[-1][:160]):
        return

    sep = ";" if os.name == "nt" else ":"
    cp = build + sep + testout
    for _, main, extra in TESTS:
        code, out = run([ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8", "-cp", cp, main] + extra)
        note = ""
        if code != 0:
            tail = [l for l in out.strip().splitlines() if l.strip()][-2:]
            note = " | ".join(tail)[:160]
        ctx.record("测试", main, code == 0, note)


def step_cli(ctx):
    print("\n-- 4/5 CLI 冒烟与退出码语义 --")
    jar = os.path.join(BASE, "dist", "ClaudeChan.jar")
    if not os.path.isfile(jar):
        ctx.record("CLI", "dist/ClaudeChan.jar 存在", False, "先跑构建")
        return
    for name, args, want in CLI_CASES:
        real = [a.replace("__NOPE__", os.path.join(BASE, "build", "no_such_input")) for a in args]
        code, out = run([ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8", "-jar", jar] + real, timeout=300)
        ok = code == want
        note = "" if ok else "期望退出码 %d，实际 %d" % (want, code)
        ctx.record("CLI", name, ok, note)

    # v3.19.0：包内回写闭环。CLI 是 MCP 与 AI 工具的共同底座，
    # 这条链路坏了，三个入口会一起坏，所以钉在自检里。
    tmpdir = tempfile.mkdtemp(prefix="cc_arc_")
    try:
        pkg = os.path.join(tmpdir, "demo.jar")
        with zipfile.ZipFile(pkg, "w") as z:
            z.writestr("conf/app.properties", "k=1\n")
            z.writestr("a/B.class", b"\xca\xfe\xba\xbe")
        base_cmd = [ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8", "-jar", jar]
        code, out = run(base_cmd + ["--archive-write", pkg + "!conf/app.properties",
                                    "--content", "k=2\n"], timeout=180)
        ok = code == 0 and "ARCHIVE_WRITE_OK" in out
        ctx.record("CLI", "包内回写（写）", ok, "" if ok else out[:160])
        code, out = run(base_cmd + ["--archive-read", pkg + "!conf/app.properties"], timeout=180)
        ok = code == 0 and "k=2" in out and "k=1" not in out
        ctx.record("CLI", "包内回写（读回新内容）", ok, "" if ok else out[:160])
        with zipfile.ZipFile(pkg) as z:
            names = sorted(z.namelist())
            cls_ok = z.read("a/B.class") == b"\xca\xfe\xba\xbe"
        ok = names == ["a/B.class", "conf/app.properties"] and cls_ok
        ctx.record("CLI", "回写只动目标条目", ok, "条目=" + str(names))
        code, out = run(base_cmd + ["--archive-write", pkg + "!a/B.class",
                                    "--content", "x"], timeout=180)
        ctx.record("CLI", "二进制条目拒绝回写", code == 2, "退出码 %d" % code)
        code, out = run(base_cmd + ["--archive-export", pkg + "!a/B.class",
                                    "-o", os.path.join(tmpdir, "B.class")], timeout=180)
        ok = code == 0 and "ARCHIVE_EXPORT_OK" in out
        ctx.record("CLI", "包内条目导出", ok, "" if ok else out[:160])
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)


def step_integration(ctx):
    """端到端：中文/空格路径下的热修补。

    起因（v3.9.0 实测）：Recompiler 的 argfile 曾用绝对路径 + Charset.defaultCharset() 写，
    本进程被 -Dfile.encoding=UTF-8 启动时写成 UTF-8、javac 子进程按 GBK 读，
    含中文的工程路径一律「找不到文件」，热修补直接失败。这条用例把它钉住。
    """
    print("\n-- 5/5 端到端集成 --")
    jar = os.path.join(BASE, "dist", "ClaudeChan.jar")
    if not os.path.isfile(jar) or not ctx.jdk:
        ctx.record("集成", "前置条件（jar + JDK）", False, "先跑构建")
        return

    work = os.path.join(BASE, "build", "_integration")
    if os.path.isdir(work):
        shutil.rmtree(work, ignore_errors=True)
    # 目录名同时带中文与空格，最大化踩坑面
    proj = os.path.join(work, "中文 路径")
    src_dir = os.path.join(proj, "src")
    cls_dir = os.path.join(proj, "classes")
    os.makedirs(src_dir)
    os.makedirs(cls_dir)

    java_file = os.path.join(src_dir, "Hello.java")
    with open(java_file, "w", encoding="utf-8") as fh:
        fh.write("public class Hello {\n"
                 "    public static String greet() { return \"hi\"; }\n"
                 "    public static void main(String[] a) { System.out.println(greet()); }\n"
                 "}\n")
    code, out = run([ctx.exe("javac"), "-encoding", "UTF-8", "-d", cls_dir, java_file])
    if not ctx.record("集成", "编译测试用类", code == 0, "" if code == 0 else out.strip()[:160]):
        return

    src_jar = os.path.join(proj, "测试 包.jar")
    code, out = run([ctx.exe("jar"), "cfe", src_jar, "Hello", "-C", cls_dir, "."])
    if not ctx.record("集成", "打测试 jar（中文+空格路径）", code == 0, "" if code == 0 else out.strip()[:160]):
        return

    out_jar = os.path.join(proj, "补丁.jar")
    # 关键 1：把 java.io.tmpdir 也指到中文目录下。
    #   反编译缓存建在 tmpdir/decompilercn/... 里，热修补要编译的就是那里的 .java，
    #   于是 argfile 里的源码路径带中文 —— 这才是真正会踩字符集坑的场景。
    # 关键 2：CLAUDECHAN_JAVAC 固定成本机 JDK8 的 javac。
    #   不固定的话 findJavac() 可能命中 JDK18+（JEP 400 起默认 UTF-8 读 argfile），
    #   用例就永远绿、挡不住回归。实测：旧代码在这两个条件下必现
    #   「javac: 找不到文件: ...涓枃璺緞...」→ PATCH_FAIL compiled=0。
    tmp_cn = os.path.join(proj, "临时 目录")
    os.makedirs(tmp_cn, exist_ok=True)
    code, out = run([ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8",
                     "-Djava.io.tmpdir=" + tmp_cn,
                     "-jar", jar,
                     "--patch", src_jar, "--src", "Hello.java", "-o", out_jar],
                    timeout=600, env={"CLAUDECHAN_JAVAC": ctx.exe("javac")})
    ok = code == 0 and os.path.isfile(out_jar)
    note = ""
    if not ok:
        tail = [l for l in out.strip().splitlines() if l.strip()][-2:]
        note = " | ".join(tail)[:200]
    elif os.path.getsize(out_jar) <= 0:
        ok, note = False, "补丁 jar 为空"
    ctx.record("集成", "中文路径热修补 --patch", ok, note)

    # 反编译缓存复用：第一次会全量反编译，第二次必须直接复用（不再出现 Decompiling）
    code1, out1 = run([ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8", "-jar", jar,
                       "--search", src_jar, "greet"], timeout=600,
                      env={"CLAUDECHAN_JAVAC": ctx.exe("javac")})
    code2, out2 = run([ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8", "-jar", jar,
                       "--search", src_jar, "greet"], timeout=600,
                      env={"CLAUDECHAN_JAVAC": ctx.exe("javac")})
    first_cold = "Decompiling" in out1
    second_reused = ("Decompiling" not in out2) and ("复用已缓存" in out2)
    ctx.record("集成", "反编译缓存复用（第二次不再重编）",
               code1 == 0 and code2 == 0 and first_cold and second_reused,
               "" if second_reused else ("第一次未触发全量反编译" if not first_cold else "第二次仍在全量反编译"))

    # --refresh 必须能强制重编（用户手动丢弃缓存的唯一入口）
    code3, out3 = run([ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8", "-jar", jar,
                       "--search", src_jar, "greet", "--refresh"], timeout=600,
                      env={"CLAUDECHAN_JAVAC": ctx.exe("javac")})
    ctx.record("集成", "--refresh 强制重编", code3 == 0 and ("Decompiling" in out3),
               "" if code3 == 0 else "退出码 %d" % code3)

    # v3.9.0：Notepad++ 式打开文件——CLI 侧 Office 抽取与 GBK 文本读取
    import zipfile
    docx = os.path.join(proj, "测试 文档.docx")
    with zipfile.ZipFile(docx, "w", zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("word/document.xml",
                    "<w:document xmlns:w='urn:w'><w:body><w:p><w:r><w:t>OFFICE_TEXT_MARK 中文</w:t>"
                    "</w:r></w:p></w:body></w:document>")
    code4, out4 = run([ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8", "-jar", jar, "--office", docx],
                      timeout=300)
    ctx.record("集成", "Office 文档抽取 --office",
               code4 == 0 and "OFFICE_TEXT_MARK 中文" in out4,
               "" if code4 == 0 else "退出码 %d" % code4)

    gbk_txt = os.path.join(proj, "中文文本.txt")
    with open(gbk_txt, "wb") as fh:
        fh.write("TEXT_MARK 中文内容".encode("gbk"))
    code5, out5 = run([ctx.exe("java")] + JVM_ARGS + ["-Dfile.encoding=UTF-8", "-jar", jar, "--text", gbk_txt],
                      timeout=300)
    ctx.record("集成", "GBK 文本读取 --text", code5 == 0 and "TEXT_MARK 中文内容" in out5,
               "" if code5 == 0 else "退出码 %d" % code5)


def main():
    ap = argparse.ArgumentParser(description="一条命令跑完 ClaudeChan 本地门禁")
    ap.add_argument("--skip-build", action="store_true", help="复用已有 build/dist，只跑测试")
    ap.add_argument("--only", choices=["gates", "build", "tests", "cli", "integration"],
                    help="只跑某一组")
    a = ap.parse_args()

    ctx = Ctx()
    print("=" * 78)
    print("Claude 大小姐反编译工坊 · 本地自检")
    print("仓库: " + BASE)
    print("=" * 78)

    groups = a.only and [a.only] or ["gates", "build", "tests", "cli", "integration"]
    for g in groups:
        if g == "gates":
            step_gates(ctx)
        elif g == "build":
            if a.skip_build:
                ctx.record("构建", "跳过（--skip-build）", True)
            elif not step_build(ctx):
                break
        elif g == "tests":
            step_tests(ctx)
        elif g == "cli":
            step_cli(ctx)
        elif g == "integration":
            step_integration(ctx)
    return ctx.summary()


if __name__ == "__main__":
    sys.exit(main())
