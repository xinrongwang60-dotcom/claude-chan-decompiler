#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ClaudeChan MCP Server（零依赖，纯 Python 标准库）

把反编译工坊（ClaudeChan / decompiler-cn）的 CLI 能力暴露为 MCP 工具，
供 Claude Code / WorkBuddy / Cursor / Cline 等主流 Agent 通过 MCP 协议调用。

协议：MCP stdio 传输 —— 每行一个 JSON-RPC 2.0 消息（UTF-8）。
支持方法：initialize、notifications/initialized、ping、tools/list、tools/call。

环境变量：
  CLAUDECHAN_JAVA  指定 java.exe 完整路径（优先级最高）
  CLAUDECHAN_JAR   指定 ClaudeChan.jar 完整路径（优先级最高）
"""

import json
import os
import subprocess
import sys

# ---------------------------------------------------------------- 常量

# wxr 2026-12-06：协议升到 2025-06-18（兼容旧客户端：initialize 时按客户端请求版本回协商）
PROTOCOL_VERSION = "2025-06-18"
SUPPORTED_PROTOCOLS = ("2025-06-18", "2025-03-26", "2024-11-05")
SERVER_NAME = "claudechan-decompiler"
SERVER_VERSION = "3.19.1"

# 输出上限（字符），防止撑爆 Agent 上下文
MAX_OUTPUT = 48000
# 单次 CLI 调用超时（秒）
CLI_TIMEOUT = 600

# 本地文件工具（read_file / list_files）安全开关：
# 默认关闭，需显式 CLAUDECHAN_ALLOW_FS=1 开启；
# 可选 CLAUDECHAN_FS_ROOTS（os.pathsep 分隔）把访问限制在指定根目录内。
ALLOW_FS = os.environ.get("CLAUDECHAN_ALLOW_FS", "") == "1"
FS_ROOTS = [os.path.realpath(p) for p in os.environ.get("CLAUDECHAN_FS_ROOTS", "").split(os.pathsep) if p.strip()]

# ---------------------------------------------------------------- 路径探测


def find_java():
    """探测 java.exe：环境变量 → JAVA_HOME → 注册表 → PATH → 常见目录"""
    # 1. 显式环境变量
    p = os.environ.get("CLAUDECHAN_JAVA")
    if p and os.path.isfile(p):
        return p
    # 2. JAVA_HOME
    jh = os.environ.get("JAVA_HOME")
    if jh:
        p = os.path.join(jh, "bin", "java.exe")
        if os.path.isfile(p):
            return p
    # 3. 注册表（Windows）
    if sys.platform == "win32":
        try:
            import winreg
            for root in (winreg.HKEY_LOCAL_MACHINE, winreg.HKEY_CURRENT_USER):
                for sub in (r"SOFTWARE\JavaSoft\JDK", r"SOFTWARE\JavaSoft\Java Runtime Environment"):
                    try:
                        k = winreg.OpenKey(root, sub)
                    except OSError:
                        continue
                    try:
                        i = 0
                        while True:
                            try:
                                ver = winreg.EnumKey(k, i)
                                i += 1
                            except OSError:
                                break
                            try:
                                k2 = winreg.OpenKey(k, ver)
                                home, _ = winreg.QueryValueEx(k2, "JavaHome")
                                p = os.path.join(home, "bin", "java.exe")
                                if os.path.isfile(p):
                                    return p
                            except OSError:
                                continue
                    finally:
                        winreg.CloseKey(k)
        except Exception:
            pass
    # 4. PATH
    pathenv = os.environ.get("PATH", "")
    for d in pathenv.split(os.pathsep):
        if not d:
            continue
        p = os.path.join(d, "java.exe")
        if os.path.isfile(p):
            return p
    # 5. 本机常见目录兜底
    for cand in (
        r"D:\jdk8\jdk8u512-b09\bin\java.exe",
        r"C:\Program Files\Java\jre8\bin\java.exe",
        r"C:\Program Files\Java\jdk-17\bin\java.exe",
        r"C:\Program Files\Eclipse Adoptium\jre-21\bin\java.exe",
    ):
        if os.path.isfile(cand):
            return cand
    return None


def find_jar():
    """定位 ClaudeChan.jar：环境变量 → 相对仓库路径 → 常见位置"""
    p = os.environ.get("CLAUDECHAN_JAR")
    if p and os.path.isfile(p):
        return p
    here = os.path.dirname(os.path.abspath(__file__))
    # tools/mcp/ → 仓库根 dist/
    cand = os.path.normpath(os.path.join(here, "..", "..", "dist", "ClaudeChan.jar"))
    if os.path.isfile(cand):
        return cand
    cand = r"D:\wxr-tools\decompiler-cn\dist\ClaudeChan.jar"
    if os.path.isfile(cand):
        return cand
    return None


# ---------------------------------------------------------------- CLI 执行


def _decode(b):
    """CLI 输出解码：UTF-8 优先，GBK 兜底"""
    for enc in ("utf-8", "gbk"):
        try:
            return b.decode(enc)
        except UnicodeDecodeError:
            continue
    return b.decode("utf-8", "replace")


def run_cli(args, timeout=CLI_TIMEOUT):
    """执行 ClaudeChan.jar CLI，返回 (ok, output)"""
    java = find_java()
    jar = find_jar()
    if not java:
        return False, "未找到 java.exe。请设置环境变量 CLAUDECHAN_JAVA 指向 java.exe 完整路径。"
    if not jar:
        return False, "未找到 ClaudeChan.jar。请设置环境变量 CLAUDECHAN_JAR 指向 jar 完整路径。"
    cmd = [java, "-Dfile.encoding=UTF-8", "-Duser.language=zh", "-jar", jar] + args
    try:
        r = subprocess.run(cmd, capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return False, "CLI 超时（%d 秒）。可改用 --decompile 先全量反编译，再直接查产物。" % timeout
    out = _decode(r.stdout)
    err = _decode(r.stderr)
    text = (out + ("\n" + err if err.strip() else "")).strip()
    ok = r.returncode == 0
    return ok, text if text else "(无输出)"


def cap(text, limit=MAX_OUTPUT):
    """截断超长输出"""
    if len(text) <= limit:
        return text
    return text[:limit] + "\n\n[输出已截断：原文 %d 字符，只显示前 %d。可用 --limit / --filter 缩小范围]" % (
        len(text), limit)


# ---------------------------------------------------------------- 工具实现


def _archive_spec(path, chain=None, entry=None):
    """拼出 CLI 认的定位串：`包!内层.jar!条目`。"""
    parts = [path]
    for c in (chain or []):
        if c:
            parts.append(str(c))
    if entry:
        parts.append(str(entry))
    return "!".join(parts)


def t_archive_list(a):
    args = ["--archive-list", _archive_spec(a["path"], a.get("chain"))]
    if a.get("filter"):
        args += ["--filter", a["filter"]]
    args += ["--limit", str(int(a.get("limit", 200)))]
    ok, out = run_cli(args)
    return ok, cap(out)


def t_archive_read(a):
    ok, out = run_cli(["--archive-read", _archive_spec(a["path"], a.get("chain"), a["entry"])])
    return ok, cap(out)


def t_archive_write(a):
    """原地回写包内文本条目。CLI 侧带 tmp + 原子替换，失败不会留下半个包。"""
    args = ["--archive-write", _archive_spec(a["path"], a.get("chain"), a["entry"])]
    if a.get("content_file"):
        args += ["--content-file", a["content_file"]]
    else:
        args += ["--content", a.get("text", "")]
    if a.get("encoding"):
        args += ["--encoding", a["encoding"]]
    ok, out = run_cli(args)
    return ok, cap(out)


def t_archive_export(a):
    args = ["--archive-export", _archive_spec(a["path"], a.get("chain"), a["entry"])]
    if a.get("dest"):
        args += ["-o", a["dest"]]
    ok, out = run_cli(args)
    return ok, cap(out)


def t_archive_formats(a=None):
    ok, out = run_cli(["--archive-formats"])
    return ok, cap(out)


def t_list_entries(a):
    path = a["jar_path"]
    args = ["--list", path]
    if a.get("filter"):
        args += ["--filter", a["filter"]]
    args += ["--limit", str(int(a.get("limit", 300)))]
    ok, out = run_cli(args)
    return ok, cap(out)


def t_decompile(a):
    path = a["jar_path"]
    out_dir = a.get("out_dir") or (path + "-src")
    args = ["--decompile", path, "-o", out_dir]
    if a.get("engine"):
        args += ["--engine", a["engine"]]
    ok, out = run_cli(args)
    return ok, cap(out)


def t_read_class_source(a):
    path = a["jar_path"]
    args = ["--source", path, a["class_name"]]
    if a.get("engine"):
        args += ["--engine", a["engine"]]
    args += ["--limit", str(int(a.get("limit", 400)))]
    ok, out = run_cli(args)
    return ok, cap(out)


def t_search_code(a):
    path = a["jar_path"]
    args = ["--search", path, a["keyword"]]
    if a.get("regex"):
        args.append("--regex")
    if a.get("case_sensitive"):
        args.append("--case")
    if a.get("type"):
        args += ["--type", str(int(a["type"]))]
    args += ["--limit", str(int(a.get("limit", 50)))]
    ok, out = run_cli(args)
    return ok, cap(out)


def t_export_gradle_project(a):
    path = a["jar_path"]
    out_dir = a.get("out_dir") or (path + "-gradle")
    args = ["--gradle", path, "-o", out_dir]
    if a.get("engine"):
        args += ["--engine", a["engine"]]
    ok, out = run_cli(args)
    return ok, cap(out)


# ---- v3.0.0 AI 专用任务工具（按任务拆分，结构化输出） ----


def _ai_tool(args):
    ok, out = run_cli(args, timeout=180)
    return ok, cap(out)


def t_explain_class(a):
    """类解读：声明/注解/字段/方法/外部调用/字符串常量 + 反编译源码"""
    args = ["--explain", a["jar_path"], a["class_name"]]
    return _ai_tool(args)


def t_find_entries(a):
    """入口分析：main / Spring Bean / Servlet / Android 组件 / SPI"""
    return _ai_tool(["--entries", a["jar_path"]])


def t_api_usage(a):
    """API 用法：某类/方法在包内被哪些类调用（字节码级）"""
    args = ["--usage", a["jar_path"], a["pattern"], "--limit", str(int(a.get("limit", 20)))]
    return _ai_tool(args)


def t_string_refs(a):
    """字符串引用：关键字出现在哪些类的字符串常量里"""
    args = ["--strings", a["jar_path"], a["keyword"], "--limit", str(int(a.get("limit", 20)))]
    return _ai_tool(args)


def t_security_hints(a):
    """安全线索：硬编码 URL/口令字面量/加密 API/反射/动态加载/命令执行"""
    return _ai_tool(["--hints", a["jar_path"]])


def t_audit(a):
    """一键安全审计：14 类规则 + 证据（脱敏）+ 评分 + 修复建议"""
    cmd = ["--audit", a["jar_path"]]
    if (a.get("format") or "md") == "md":
        cmd.append("--md")
    return _ai_tool(cmd)


def t_bytecode_view(a):
    """字节码视图（javap -p -c，需要 JDK 环境）"""
    return _ai_tool(["--bytecode", a["jar_path"], a["class_name"]])


def t_apk_info(a):
    """包结构概览：条目统计 + 依赖报告头部"""
    path = a["jar_path"]
    ok, out = run_cli(["--list", path, "--limit", "0"], timeout=120)
    if not ok:
        return False, cap(out)
    # --limit 0 时 list 只给统计行
    head = out.splitlines()[0] if out else ""
    ok2, deps = run_cli(["--deps", path, "-o", None or _temp_out(path, "deps.txt")], timeout=300)
    summary = head
    if ok2:
        try:
            with open(_temp_out(path, "deps.txt"), "r", encoding="utf-8") as f:
                lines = f.read().splitlines()
            # 只取前 60 行概览
            summary += "\n\n[依赖报告前 60 行]\n" + "\n".join(lines[:60])
        except Exception as e:
            summary += "\n[依赖报告读取失败: %s]" % e
    return True, cap(summary)


def _temp_out(path, name):
    d = os.path.join(os.environ.get("TEMP", "."), "claudechan-mcp")
    try:
        os.makedirs(d, exist_ok=True)
    except Exception:
        d = "."
    base = os.path.splitext(os.path.basename(path))[0]
    return os.path.join(d, "%s_%s" % (base, name))


def t_diff_versions(a):
    ok, out = run_cli(["--diff", a["file_a"], a["file_b"]], timeout=300)
    return ok, cap(out)


def t_deps_callgraph(a):
    args = ["--deps", a["jar_path"]]
    if a.get("entry"):
        args += ["--entry", a["entry"], "--depth", str(int(a.get("depth", 4)))]
    ok, out = run_cli(args, timeout=300)
    return ok, cap(out)


def _fs_guard(path):
    """本地文件访问闸门：默认关闭；开启后可再用 FS_ROOTS 限定范围。"""
    if not ALLOW_FS:
        return False, None, ("本地文件工具默认关闭；设置环境变量 CLAUDECHAN_ALLOW_FS=1 开启"
                             "（可选 CLAUDECHAN_FS_ROOTS 用 %s 分隔限定目录）" % os.pathsep)
    real = os.path.realpath(path)
    if FS_ROOTS and not any(real == r or real.startswith(r + os.sep) for r in FS_ROOTS):
        return False, None, "路径不在允许根目录内: %s" % path
    return True, real, None


def t_read_file(a):
    """读本地文本文件（默认最多 100KB，UTF-8/GBK 自动回退）。"""
    path = (a.get("path") or "").strip()
    if not path:
        return False, "缺少 path"
    ok, real, err = _fs_guard(path)
    if not ok:
        return False, err
    max_kb = max(1, min(int(a.get("maxKB") or 100), 1024))
    if not os.path.isfile(real):
        return False, "文件不存在: %s" % path
    size = os.path.getsize(real)
    with open(real, "rb") as f:
        raw = f.read(min(size, max_kb * 1024))
    for enc in ("utf-8", "gbk", "latin-1"):
        try:
            text = raw.decode(enc)
            break
        except UnicodeDecodeError:
            continue
    else:
        text = raw.decode("utf-8", "replace")
    note = "" if size <= max_kb * 1024 else "\n[已截断，共 %d 字节]" % size
    return True, text + note


def t_read_office(a):
    """抽 Office/ODF/EPUB 文档文本（docx/xlsx/pptx 等，只读）。"""
    path = (a.get("path") or "").strip()
    if not path:
        return False, "缺少 path"
    ok, real, err = _fs_guard(path)
    if not ok:
        return False, err
    if not os.path.isfile(real):
        return False, "文件不存在: %s" % path
    good, out = run_cli(["--office", real], timeout=300)
    return good, cap(out)


def t_read_text(a):
    """读本地文本（UTF-8/BOM/GBK 自动识别，比 read_file 更稳）。"""
    path = (a.get("path") or "").strip()
    if not path:
        return False, "缺少 path"
    ok, real, err = _fs_guard(path)
    if not ok:
        return False, err
    if not os.path.isfile(real):
        return False, "文件不存在: %s" % path
    good, out = run_cli(["--text", real], timeout=300)
    return good, cap(out)


def t_list_files(a):
    """列本地目录（最多 500 项）。"""
    path = (a.get("path") or "").strip()
    if not path:
        return False, "缺少 path"
    ok, real, err = _fs_guard(path)
    if not ok:
        return False, err
    if not os.path.isdir(real):
        return False, "目录不存在: %s" % path
    out = []
    for name in sorted(os.listdir(real))[:500]:
        full = os.path.join(real, name)
        out.append(("[D] " if os.path.isdir(full) else "[F] ") + name)
    return True, "\n".join(out) or "(空目录)"


def t_engine_status(a=None):
    java = find_java()
    jar = find_jar()
    info = {
        "java": java or "(未找到)",
        "jar": jar or "(未找到)",
        "jar_ok": bool(jar),
        "java_ok": bool(java),
    }
    if java and jar:
        ok, out = run_cli(["--version"], timeout=30)
        info["version_output"] = out.strip()
        info["cli_ok"] = ok
    return True, json.dumps(info, ensure_ascii=False, indent=2)


# ---------------------------------------------------------------- 工具定义

TOOLS = [
    {
        "name": "list_entries",
        "description": "列出 jar/zip/apk 包内条目（文件树）。AI 探路第一步：先看包里有什么。支持 --filter 子串过滤。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string", "description": "jar/war/zip/apk/dex/class 文件或目录的完整路径"},
                "filter": {"type": "string", "description": "路径子串过滤（不区分大小写），可选"},
                "limit": {"type": "integer", "description": "最多返回条数，默认 300", "default": 300},
            },
            "required": ["jar_path"],
        },
        "fn": t_list_entries,
    },
    {
        "name": "decompile",
        "description": "整包反编译：把 jar/apk/dex 等反编译为 .java 源码树，输出到指定目录。返回 DECOMPILE_OK 与统计。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string", "description": "输入文件（jar/war/ear/zip/apk/dex/class/目录）"},
                "out_dir": {"type": "string", "description": "输出目录，默认 <输入>-src"},
                "engine": {"type": "string", "enum": ["fernflower", "cfr", "jadx"], "description": "反编译引擎，默认自动"},
            },
            "required": ["jar_path"],
        },
        "fn": t_decompile,
    },
    {
        "name": "read_class_source",
        "description": "读取单个类的反编译源码（按需单类反编译，很快）。类名支持 com.foo.Bar、com/foo/Bar.class 或简单名 Bar。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "class_name": {"type": "string", "description": "类名：com.foo.Bar / com/foo/Bar.class / 简单名"},
                "engine": {"type": "string", "enum": ["fernflower", "cfr", "jadx"], "description": "可选"},
                "limit": {"type": "integer", "description": "最多输出行数，默认 400", "default": 400},
            },
            "required": ["jar_path", "class_name"],
        },
        "fn": t_read_class_source,
    },
    {
        "name": "search_code",
        "description": "反编译源码全文搜索（首次搜索会先全量反编译，可能较慢）。type: 1=类声明 2=方法 3=字段 4=字符串 5=注释。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "keyword": {"type": "string", "description": "关键字（或 --regex 时的正则）"},
                "regex": {"type": "boolean", "description": "按正则搜索"},
                "case_sensitive": {"type": "boolean", "description": "区分大小写（默认忽略）"},
                "type": {"type": "integer", "description": "0全部/1类/2方法/3字段/4字符串/5注释"},
                "limit": {"type": "integer", "description": "最多返回条数，默认 50", "default": 50},
            },
            "required": ["jar_path", "keyword"],
        },
        "fn": t_search_code,
    },
    {
        "name": "export_gradle_project",
        "description": "一键导出完整反编译 Gradle 工程（普通 Java / Android，自动推断依赖）。这是「发布 jar → 拿到可打开工程」的快捷方式。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "out_dir": {"type": "string", "description": "输出目录，默认 <输入>-gradle"},
                "engine": {"type": "string", "enum": ["fernflower", "cfr", "jadx"], "description": "可选"},
            },
            "required": ["jar_path"],
        },
        "fn": t_export_gradle_project,
    },
    {
        "name": "apk_info",
        "description": "包结构概览：条目统计 + 依赖报告摘要（类/包统计、外部依赖）。",
        "inputSchema": {
            "type": "object",
            "properties": {"jar_path": {"type": "string"}},
            "required": ["jar_path"],
        },
        "fn": t_apk_info,
    },
    {
        "name": "diff_versions",
        "description": "对比两个 jar/apk 版本差异：新增/删除类、方法/字段签名变化、字符串差异。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "file_a": {"type": "string", "description": "旧版本文件"},
                "file_b": {"type": "string", "description": "新版本文件"},
            },
            "required": ["file_a", "file_b"],
        },
        "fn": t_diff_versions,
    },
    {
        "name": "deps_callgraph",
        "description": "依赖分析：包依赖、类引用；传 entry（类#方法）时输出调用链树。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "entry": {"type": "string", "description": "入口，如 com.foo.Bar#main，可选"},
                "depth": {"type": "integer", "description": "调用链深度，默认 4", "default": 4},
            },
            "required": ["jar_path"],
        },
        "fn": t_deps_callgraph,
    },
    {
        "name": "engine_status",
        "description": "检查运行环境：java 路径、ClaudeChan.jar 路径、CLI 版本。接入排障第一步。",
        "inputSchema": {"type": "object", "properties": {}},
        "fn": t_engine_status,
    },
    {
        "name": "explain_class",
        "description": "AI 任务·类解读：一个类的声明/注解/字段/方法签名/外部 API 调用/字符串常量 + 反编译源码。想『帮我分析这个类』时用它，一次拿到全部上下文。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "class_name": {"type": "string", "description": "类名：com.foo.Bar / com/foo/Bar.class / 简单名"},
            },
            "required": ["jar_path", "class_name"],
        },
        "fn": t_explain_class,
    },
    {
        "name": "find_entries",
        "description": "AI 任务·入口分析：找 main 方法、Spring/DI Bean、Servlet、Android 组件（Activity/Service 等）和 META-INF/services SPI 注册。『这个包从哪里开始执行』用它。",
        "inputSchema": {
            "type": "object",
            "properties": {"jar_path": {"type": "string"}},
            "required": ["jar_path"],
        },
        "fn": t_find_entries,
    },
    {
        "name": "api_usage",
        "description": "AI 任务·API 用法：某类/方法在包内被哪些类调用（字节码级，无需反编译，快）。pattern 支持类路径片段（com/foo/Bar）或方法名。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "pattern": {"type": "string", "description": "类路径片段 com/foo/Bar 或方法名"},
                "limit": {"type": "integer", "description": "最多返回调用方类数，默认 20", "default": 20},
            },
            "required": ["jar_path", "pattern"],
        },
        "fn": t_api_usage,
    },
    {
        "name": "string_refs",
        "description": "AI 任务·字符串引用：关键字出现在哪些类的字符串常量里（定位 URL/配置/密钥样字面量）。比源码全文搜索更快（纯常量池扫描）。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "keyword": {"type": "string", "description": "关键字（不区分大小写，空串=列出全部）"},
                "limit": {"type": "integer", "description": "最多返回类数，默认 20", "default": 20},
            },
            "required": ["jar_path", "keyword"],
        },
        "fn": t_string_refs,
    },
    {
        "name": "security_hints",
        "description": "AI 任务·安全线索扫描：硬编码 http(s) URL、口令/密钥字面量、加密 API、反射（Class.forName/Method.invoke）、动态加载（ClassLoader/DexClassLoader）、命令执行（Runtime/ProcessBuilder）。『这个包有没有可疑行为』用它。",
        "inputSchema": {
            "type": "object",
            "properties": {"jar_path": {"type": "string"}},
            "required": ["jar_path"],
        },
        "fn": t_security_hints,
    },
    {
        "name": "audit",
        "description": "一键安全审计（推荐优先于 security_hints）：14 类规则（硬编码私钥/云密钥/JDBC 口令/命令执行/反序列化/动态加载/反射/弱加密/明文 HTTP/路径穿越/WebView/不安全存储/硬编码 IP/已知风险库）+ 每条证据（敏感值已脱敏）+ 修复建议 + 0~100 风险评分。『这个包安全吗』『做一次安全审计』用它。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "format": {"type": "string", "enum": ["md", "json"], "default": "md",
                           "description": "md=可读报告，json=结构化数据"},
            },
            "required": ["jar_path"],
        },
        "fn": t_audit,
    },
    {
        "name": "bytecode_view",
        "description": "AI 任务·字节码视图：javap -p -c 输出（需要 JDK 环境）。反编译结果有歧义时用它看真实指令。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "jar_path": {"type": "string"},
                "class_name": {"type": "string", "description": "类名：com.foo.Bar / com/foo/Bar.class"},
            },
            "required": ["jar_path", "class_name"],
        },
        "fn": t_bytecode_view,
    },
    {
        "name": "read_file",
        "title": "读取本地文本文件",
        "description": "读取本地文本文件（默认最多 100KB，UTF-8/GBK 自动回退）。用于看配置、脚本、清单等辅助文件。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "文件完整路径"},
                "maxKB": {"type": "integer", "description": "最多读取 KB，默认 100", "default": 100},
            },
            "required": ["path"],
        },
        "fn": t_read_file,
    },
    {
        "name": "read_office_document",
        "title": "读取办公文档文本",
        "description": "读取 docx/xlsx/pptx/odt/ods/odp/epub 的可读文本：Word 正文、Excel 表格（制表符分隔）、PPT 每页文字与备注。只读，不修改原文件。需开启 CLAUDECHAN_ALLOW_FS=1。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "办公文档完整路径"},
            },
            "required": ["path"],
        },
        "fn": t_read_office,
    },
    {
        "name": "read_text_file",
        "title": "稳健读取本地文本",
        "description": "读取本地文本，自动识别 UTF-8/BOM/GBK，超过 32MB 拒绝。需开启 CLAUDECHAN_ALLOW_FS=1。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "文本文件完整路径"},
            },
            "required": ["path"],
        },
        "fn": t_read_text,
    },
    {
        "name": "list_files",
        "title": "列出本地目录",
        "description": "列出本地目录内容（[D] 目录 / [F] 文件，最多 500 项）。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "目录完整路径"},
            },
            "required": ["path"],
        },
        "fn": t_list_files,
    },
    {
        "name": "archive_list",
        "title": "列归档内条目",
        "description": "列出归档内条目（jar/war/ear/apk/aab/aar/jmod/crx/nupkg/whl/tar 等 31 种）。"
                       "嵌套包用 chain 逐级下钻。回写前先用它确认条目路径。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "归档文件完整路径"},
                "chain": {"type": "array", "items": {"type": "string"},
                          "description": "嵌套包路径（可选），如 [\"inner.jar\"]"},
                "filter": {"type": "string", "description": "条目路径子串过滤，可选"},
                "limit": {"type": "integer", "description": "最多返回条数，默认 200", "default": 200},
            },
            "required": ["path"],
        },
        "fn": t_archive_list,
    },
    {
        "name": "archive_read",
        "title": "读归档内文本条目",
        "description": "读取归档内文本条目（自动识别 UTF-8 / BOM / GBK）。二进制条目请用 archive_export。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "归档文件完整路径"},
                "chain": {"type": "array", "items": {"type": "string"}, "description": "嵌套包路径（可选）"},
                "entry": {"type": "string", "description": "包内条目路径，如 conf/app.properties"},
            },
            "required": ["path", "entry"],
        },
        "fn": t_archive_read,
    },
    {
        "name": "archive_write",
        "title": "原地回写归档内文本条目",
        "description": "把文本写回包内指定条目（原地生效）。只重写目标条目，其余条目原样保留；"
                       "先写临时文件再原子替换，失败不会留下半个包。"
                       "二进制条目会被拒绝（class/图片请用 archive_export 导出后用外部工具改）。"
                       "注意：改动后该包的签名会失效，这是格式决定的。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "归档文件完整路径"},
                "chain": {"type": "array", "items": {"type": "string"}, "description": "嵌套包路径（可选，暂不支持回写）"},
                "entry": {"type": "string", "description": "包内条目路径，如 conf/app.properties"},
                "text": {"type": "string", "description": "要写入的完整文本（与 content_file 二选一）"},
                "content_file": {"type": "string", "description": "从本地文件读内容（与 text 二选一）"},
                "encoding": {"type": "string", "description": "写入编码，默认沿用原条目编码"},
            },
            "required": ["path", "entry"],
        },
        "fn": t_archive_write,
    },
    {
        "name": "archive_export",
        "title": "导出归档内条目到磁盘",
        "description": "把包内任意条目（含二进制）导出到磁盘，供外部工具编辑或备份。",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "归档文件完整路径"},
                "chain": {"type": "array", "items": {"type": "string"}, "description": "嵌套包路径（可选）"},
                "entry": {"type": "string", "description": "包内条目路径"},
                "dest": {"type": "string", "description": "导出目标路径，缺省为当前目录下的条目文件名"},
            },
            "required": ["path", "entry"],
        },
        "fn": t_archive_export,
    },
    {
        "name": "archive_formats",
        "title": "归档格式能力清单",
        "description": "列出可读归档格式（31 种）、tar 家族，以及明确不支持需要先转换的格式。"
                       "判断某个文件能不能直接打开时先查它。",
        "inputSchema": {"type": "object", "properties": {}},
        "fn": t_archive_formats,
    },
]


# ---------------------------------------------------------------- MCP 协议


def reply(msg_id, result):
    sys.stdout.write(json.dumps({"jsonrpc": "2.0", "id": msg_id, "result": result},
                                ensure_ascii=False) + "\n")
    sys.stdout.flush()


def reply_error(msg_id, code, message):
    sys.stdout.write(json.dumps({"jsonrpc": "2.0", "id": msg_id,
                                 "error": {"code": code, "message": message}},
                                ensure_ascii=False) + "\n")
    sys.stdout.flush()


def handle(method, params, msg_id):
    if method == "initialize":
        # 协商：客户端带协议版本且受支持就按它的回；否则回本服务最高版本
        want = params.get("protocolVersion") or ""
        proto = want if want in SUPPORTED_PROTOCOLS else PROTOCOL_VERSION
        reply(msg_id, {
            "protocolVersion": proto,
            "capabilities": {"tools": {"listChanged": False}},
            "serverInfo": {"name": SERVER_NAME, "version": SERVER_VERSION},
            "instructions": "反编译工坊 MCP：先用 engine_status 自检，再 list_entries 探路、"
                            "find_entries 找入口、explain_class 解读、api_usage/string_refs 追踪、"
                            "security_hints 扫风险、read_class_source 深读。",
        })
        return
    if method == "ping":
        reply(msg_id, {})
        return
    if method == "tools/list":
        out = []
        for t in TOOLS:
            item = {"name": t["name"], "description": t["description"],
                    "inputSchema": t["inputSchema"],
                    "annotations": {"readOnlyHint": t["name"] not in ("decompile", "export_gradle_project")}}
            if t.get("title"):
                item["title"] = t["title"]
            out.append(item)
        reply(msg_id, {"tools": out})
        return
    if method == "tools/call":
        name = params.get("name")
        args = params.get("arguments") or {}
        tool = next((t for t in TOOLS if t["name"] == name), None)
        if tool is None:
            reply_error(msg_id, -32602, "未知工具: %s" % name)
            return
        try:
            ok, out = tool["fn"](args)
            reply(msg_id, {
                "content": [{"type": "text", "text": out}],
                "isError": not ok,
            })
        except Exception as e:
            reply(msg_id, {
                "content": [{"type": "text", "text": "工具执行异常: %r" % e}],
                "isError": True,
            })
        return
    # 通知类：不回包
    reply_error(msg_id, -32601, "方法不支持: %s" % method)


def main():
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            msg = json.loads(line)
        except ValueError:
            continue
        method = msg.get("method", "")
        msg_id = msg.get("id")
        if msg_id is None:
            # 通知（notifications/initialized 等），无需回复
            continue
        handle(method, msg.get("params") or {}, msg_id)


if __name__ == "__main__":
    main()
