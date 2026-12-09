# ClaudeChan MCP Server 接入说明

反编译工坊（ClaudeChan）的 MCP 接入层：零依赖 Python stdio JSON-RPC Server，把
jar/apk/dex 反编译、源码读取、全文搜索、Gradle 工程导出等能力暴露给主流 AI Agent。

- Server 脚本：`tools/mcp/claude_chan_mcp.py`（纯标准库，无需 pip install）
- 底层 jar：`dist/ClaudeChan.jar`（v3.2.0+）
- 运行需要：Python 3.8+ 和 Java 8+（自动探测 java；找不到时设环境变量 `CLAUDECHAN_JAVA` 指向 java.exe）
- 可选环境变量：`CLAUDECHAN_JAR` 指定 jar 路径（默认自动定位）
- `read_file` / `list_files` 默认关闭：需设 `CLAUDECHAN_ALLOW_FS=1` 开启；可再设 `CLAUDECHAN_FS_ROOTS`（用系统路径分隔符分隔多个根目录）把访问限制在指定目录内
- **维护约定：本文件的工具清单随每个版本更新同步**（工具增删/参数变化必须反映在这里与配套 Skill）

## 暴露的 25 个工具（v3.19.0：MCP 协议 2025-06-18，兼容 2024-11-05 旧客户端）

| 工具 | 作用 |
|---|---|
| list_entries | 列出包内条目（文件树，可子串过滤）—— 探路第一步 |
| decompile | 整包反编译为 .java 源码树 |
| read_class_source | 单类按需反编译，直接返回源码（快） |
| search_code | 反编译源码全文搜索（支持正则、按类型过滤） |
| export_gradle_project | 一键导出可打开的 Gradle 工程 |
| apk_info | 包结构概览 + 依赖报告摘要 |
| diff_versions | 两个 jar/apk 版本差异对比 |
| deps_callgraph | 包依赖 / 类引用 / 入口调用链 |
| engine_status | java/jar 环境自检（排障第一步） |
| **explain_class** | AI 任务·类解读：声明/注解/字段/方法/外部调用/字符串常量 + 反编译源码 |
| **find_entries** | AI 任务·入口分析：main / Spring Bean / Servlet / Android 组件 / SPI |
| **api_usage** | AI 任务·API 用法：某类/方法被哪些类调用（字节码级，快） |
| **string_refs** | AI 任务·字符串引用：关键字在哪些类的常量池里（找 URL/配置/密钥） |
| **security_hints** | AI 任务·安全线索：硬编码 URL/口令/加密/反射/动态加载/命令执行 |
| **bytecode_view** | AI 任务·字节码视图：javap -p -c（需 JDK） |
| **read_file** | 读取本地文本文件（默认 ≤100KB，UTF-8/GBK 自动回退） |
| **list_files** | 列出本地目录（[D]/[F]，最多 500 项） |
| **archive_list** | 列归档内条目（jar/war/apk/aab/jmod/crx/nupkg/whl/tar 等 31 种，可下钻嵌套包） |
| **archive_read** | 读归档内文本条目（UTF-8/BOM/GBK 自动识别） |
| **archive_write** | **原地回写**归档内文本条目（只重写目标条目，tmp + 原子替换） |
| **archive_export** | 导出归档内任意条目（含二进制）到磁盘 |
| **archive_formats** | 归档格式能力清单（31 种可读 + 10 种需先转换） |

典型 AI 工作流（改包内配置）：`archive_list` 找条目 → `archive_read` 看原文 → `archive_write` 回写 → `archive_read` 复核。

典型 AI 工作流（读代码）：`engine_status` → `list_entries` 探路 → `find_entries` 找入口 → `explain_class` 逐类解读 → `api_usage`/`string_refs` 追踪调用与数据 → `security_hints` 扫可疑行为 → `read_class_source` 深读源码。

## 各家 Agent 接入配置

通用格式（json）：

```json
{
  "mcpServers": {
    "claudechan-decompiler": {
      "command": "python",
      "args": ["<本仓库绝对路径>/tools/mcp/claude_chan_mcp.py"]
    }
  }
}
```

把 `python` 换成实际 python 路径（如 Windows 上
`C:\\Users\\Administrator\\.workbuddy\\binaries\\python\\versions\\3.13.12\\python.exe`）。

### WorkBuddy

`~/.workbuddy/mcp.json` 中加入上面的节点，然后在「连接器管理」页右上角自定义连接器里点「信任」启用。

### Claude Code

`claude mcp add claudechan-decompiler -- python D:\wxr-tools\decompiler-cn\tools\mcp\claude_chan_mcp.py`
或编辑 `~/.claude.json` 的 `mcpServers` 加入上面的节点。

### Codex CLI (OpenAI)

`~/.codex/config.toml`（v3.4.0 新增说明）：

```toml
[mcp_servers.claudechan-decompiler]
command = "python"
args = ["D:/wxr-tools/decompiler-cn/tools/mcp/claude_chan_mcp.py"]
```

### Gemini CLI

`~/.gemini/settings.json` 的 `mcpServers` 加入上面的节点。

### Cursor

`~/.cursor/mcp.json`（全局）或项目 `.cursor/mcp.json` 加入上面的节点，重启 Cursor 后在 MCP 设置里确认已启用。

### Cline (VS Code)

Cline 设置 → MCP Servers → 编辑 `cline_mcp_settings.json`，加入上面的节点。

### 其他支持 MCP 的客户端（Windsurf / Trae 等）

同样把上面的 json 节点放进各自的 `mcp.json` 即可；stdio 传输，无端口、无鉴权。

## 不用 MCP 的替代方案：CLI 直调

所有能力都可直接命令行调用（适合脚本/无 MCP 的 Agent）：

```
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --list <jar> [--filter 子串] [--limit n]
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --source <jar> com.foo.Bar
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --search <jar> 关键字 [--regex] [--type 0-5] [--limit n]
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --decompile <jar> -o 输出目录
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --gradle <jar> -o 输出目录
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --diff 旧.jar 新.jar
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --deps <jar> [--entry 类#方法 --depth 4]
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --patch <jar> [--src com/foo/Bar.java] [-o out.jar]
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --hardening <apk>
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --bench <jar>
```

`--patch` = 热修补（改过的源码 javac 编译回 class 重打进 jar）；`--hardening` = 加固厂商识别；`--bench` = 三引擎质量对拍。

**v3.2.0 新增**：GUI 内嵌 AI 对话框（工具菜单 → AI 助手，配 OpenAI 兼容 API Key，AI 经工具桥直接操控本工具，权限分「仅本工具只读 / 完全权限」两档）；查找替换升级为 Notepad++ 风格五页签大对话框（Ctrl+F / Ctrl+H）。

配套 Skill：WorkBuddy `~/.workbuddy/skills/decompiler-chan/`、Claude Code `~/.claude/skills/decompiler-chan/`。

## 自测

```
python _test/mcp_selftest.py   # initialize / tools/list / tools/call 全链路
```

## 自检排障顺序

1. `engine_status` 看 java/jar 是否都找到
2. 手动跑 `java -jar dist/ClaudeChan.jar --version` 确认 CLI 可用
3. Agent 里看不到工具 → 检查 mcp.json 是否被目标客户端加载、是否需要重启客户端
