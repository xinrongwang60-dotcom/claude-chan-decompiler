# ClaudeChan AI 接入总说明 / AI Integration Guide

> 本文件是给 AI Agent 和 AI 用户看的**一站式接入清单**：反编译工坊（ClaudeChan / Claude 大小姐反编译工坊）
> 的全部 AI 可用能力、调用格式与各家 Agent 配置片段。**任何 AI 读完本文件即可直接操作本工具。**
>
> This file is the one-stop integration guide for AI agents: all AI-callable capabilities of the
> ClaudeChan Decompiler (MCP tools, CLI commands, GUI AI panel), with copy-paste configs for
> WorkBuddy / Claude Code / Codex CLI / Cursor / Cline / Windsurf / Gemini CLI.

- 仓库：https://github.com/xinrongwang60-dotcom/claude-chan-decompiler
- 运行环境：Windows / Linux / macOS，Java 8+（Fernflower 引擎需 Java 21+，MSI 安装包已内置）
- 版本：v3.4.0

---

## 1. 三种接入方式

| 方式 | 适合场景 | 位置 |
|---|---|---|
| **MCP Server** | Claude Code / Codex / Cursor / Cline / Windsurf / WorkBuddy 等支持 MCP 的 Agent | `tools/mcp/claude_chan_mcp.py`（零依赖，纯标准库） |
| **CLI 直调** | 脚本、无 MCP 的 Agent、批处理 | `java -jar dist/ClaudeChan.jar --<命令>`（`--help` / `--tools` 自带说明） |
| **GUI AI 面板** | 桌面用户在界面里直接对话（v3.4.0：主窗口右侧可停靠面板，可隐藏） | 主窗口菜单「AI 助手」或工具栏按钮；AI 经工具桥直接操控 GUI |

---

## 2. MCP 工具清单（20 个，v3.17.0 含一键安全审计）

调用入口：MCP `tools/call`；Server 零依赖（Python 3.8+ 纯标准库），底层 jar 自动定位
（可用环境变量 `CLAUDECHAN_JAR` / `CLAUDECHAN_JAVA` 覆盖）。

| 工具 | 作用 |
|---|---|
| list_entries | 列出包内条目（文件树，可子串过滤）—— 探路第一步 |
| decompile | 整包反编译为 .java 源码树 |
| read_class_source | 单类按需反编译，直接返回源码（快） |
| search_code | 反编译源码全文搜索（正则、按类型过滤） |
| export_gradle_project | 一键导出可打开的 Gradle 工程 |
| apk_info | 包结构概览 + 依赖报告摘要 |
| diff_versions | 两个 jar/apk 版本差异对比 |
| deps_callgraph | 包依赖 / 类引用 / 入口调用链 |
| engine_status | java/jar 环境自检（排障第一步） |
| explain_class | AI 任务·类解读：声明/注解/字段/方法/外部调用/字符串常量 + 源码 |
| find_entries | AI 任务·入口分析：main / Spring Bean / Servlet / Android 组件 / SPI |
| api_usage | AI 任务·API 用法：某类/方法被哪些类调用（字节码级，快） |
| string_refs | AI 任务·字符串引用：关键字在哪些类的常量池里（找 URL/配置/密钥） |
| security_hints | AI 任务·安全线索：硬编码 URL/口令/加密/反射/动态加载/命令执行 |
| audit | 一键安全审计（推荐优先于 security_hints）：14 类规则 + 证据（脱敏）+ 修复建议 + 0~100 评分；`format=md|json` |
| bytecode_view | AI 任务·字节码视图：javap -p -c（需 JDK） |
| read_file | 读取本地文本文件（需 `CLAUDECHAN_ALLOW_FS=1`） |
| list_files | 列出本地目录（需 `CLAUDECHAN_ALLOW_FS=1`） |
| read_office_document | 抽取 docx/xlsx/pptx/odt/ods/odp/epub 文本（只读） |
| read_text_file | 稳健读取文本：UTF-8/BOM/GBK 自动识别，32MB 上限 |

**推荐工作流**：`engine_status` → `list_entries` 探路 → `find_entries` 找入口 →
`explain_class` 逐类解读 → `api_usage` / `string_refs` 追调用与数据 → `audit` 出安全结论 →
`read_class_source` 深读源码。

---

## 3. CLI 命令清单

```bash
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --tools          # v3.4.0：输出 AI 可用能力目录
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --list <jar> [--filter 子串] [--limit n]
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --source <jar> com.foo.Bar
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --search <jar> 关键字 [--regex] [--type 0-5] [--limit n]
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --decompile <jar> -o 输出目录
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --gradle <jar> -o 输出目录
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --diff 旧.jar 新.jar
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --deps <jar> [--entry 类#方法 --depth 4]
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --patch <jar> [--src com/foo/Bar.java] [-o out.jar]
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --hardening <apk>   # 加固厂商识别
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --bench <jar>       # 三引擎质量对拍
java -Dfile.encoding=UTF-8 -jar dist/ClaudeChan.jar --audit <jar> [--md] [-o 报告] [--fail-on high]
                                                                        # 一键安全审计（v3.17.0）
                                                                        # 默认 JSON；--md 出 Markdown
                                                                        # --fail-on 命中即退出码 3（CI 用）
```

GUI 内 AI 工具桥（v3.17.0）共 18 个工具：在 MCP 分析类工具之外，还支持 `read_file` / `list_files` /
`read_office_document` / `read_text_file` 四类本地文件读取，配合面板对话使用；写操作仅完全权限档可用。

---

## 4. GUI AI 助手面板（v3.4.0）

- **形态**：主窗口右侧可停靠面板（CodeBuddy 插件式），点「AI 助手」打开、面板内「隐藏面板」收起，
  显隐状态重启后保留。
- **模型接入**：OpenAI 兼容协议 + Anthropic 官方协议双协议；内置 DeepSeek / Kimi / OpenAI(含
  gpt-5-codex) / Claude / Gemini / Groq / 通义千问 / 智谱 GLM / SiliconFlow / OpenRouter / Ollama
  预设端点与模型，支持手填自定义 baseUrl / model。
- **权限两档**：
  - `仅本工具（只读）`：AI 只能分析（清单/搜索/解读/字节码等）；
  - `完全权限`：额外允许 全量反编译 / 导出工程 / 打补丁 三个写操作，且每次写操作 GUI 弹窗确认。
- **调用协议**：AI 输出 `<tool>{"name":"工具名","args":{...}}</tool>` 一行一个；GUI 执行后以
  `TOOL_RESULT` 回喂。无需调用时正常回答即可。
- **会话**：本地缓存多会话、重启恢复、上下文超限自动压缩（350k）、导出 Markdown、测试连接、
  API Key 本地混淆存储。

---

## 5. 各家 Agent 配置片段

通用 MCP 节点（各家通用，把 `python` 换成实际解释器路径）：

```json
{
  "mcpServers": {
    "claudechan-decompiler": {
      "command": "python",
      "args": ["<仓库绝对路径>/tools/mcp/claude_chan_mcp.py"]
    }
  }
}
```

### WorkBuddy
`~/.workbuddy/mcp.json` 加入上述节点 → 「连接器管理」页右上角自定义连接器里点「信任」启用。

### Claude Code
```bash
claude mcp add claudechan-decompiler -- python <仓库绝对路径>/tools/mcp/claude_chan_mcp.py
```

### Codex CLI（OpenAI）
`~/.codex/config.toml`：

```toml
[mcp_servers.claudechan-decompiler]
command = "python"
args = ["D:/wxr-tools/decompiler-cn/tools/mcp/claude_chan_mcp.py"]
```

### Cursor
`~/.cursor/mcp.json`（全局）或项目 `.cursor/mcp.json` 加入上述节点，重启后在 MCP 设置确认启用。

### Cline (VS Code)
Cline 设置 → MCP Servers → 编辑 `cline_mcp_settings.json` 加入上述节点。

### Windsurf / Trae / 其他 MCP 客户端
把上述 json 节点放进各自的 `mcp.json`；stdio 传输，无端口、无鉴权。

### Gemini CLI
`~/.gemini/settings.json`：

```json
{
  "mcpServers": {
    "claudechan-decompiler": {
      "command": "python",
      "args": ["<仓库绝对路径>/tools/mcp/claude_chan_mcp.py"]
    }
  }
}
```

### 配套 Skill（免配置的用法说明包）
- WorkBuddy：`~/.workbuddy/skills/decompiler-chan/`
- Claude Code：`~/.claude/skills/decompiler-chan/`

---

## 6. 权限与安全模型

| 层 | 只读档（默认） | 完全权限档 |
|---|---|---|
| MCP | 全部 19 个工具可用（其中 export/decompile 即写盘，由 Agent 自行把关） | 同左 |
| GUI 工具桥 | 分析类工具可用；写操作不可用 | 写操作可用，但每次弹窗确认 |
| 配置 | 默认 | 设置中心 → AI 助手页，或 AI 面板顶部「权限」下拉 |

---

## 7. 自检与排障

1. MCP：`engine_status` 看 java/jar 是否找到；
2. CLI：`java -jar dist/ClaudeChan.jar --version`；
3. Agent 看不到工具：检查对应配置文件是否被加载、是否需重启客户端；
4. 更多细节与自测脚本：`tools/mcp/README.md`。
