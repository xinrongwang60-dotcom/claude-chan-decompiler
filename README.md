# Claude 大小姐反编译工坊 | ClaudeChan Decompiler

面向 Java / Android 的中文反编译桌面工具，Swing 界面，开箱即用。

**Keywords / 关键词**: Java decompiler, jar/apk/dex 反编译, Fernflower, CFR, jadx, bytecode viewer, reverse engineering, APK analyzer, Gradle export, hot-patch recompile, MCP tools for AI agents, i18n (zh/en/ja/ko), 中文反编译工具

![启动界面](docs/images/splash.png)

![桌面图标](docs/images/desktop-icon.png)

## 功能

- 支持格式：class / jar / war / ear / zip / apk / dex / 文件夹 / 任意普通文件
- 多格式识别（v2.9）：扩展名 + 文件头魔数双重判断，新增 gzip（.gz/.tgz）、tar、xapk / apks / aab / ipa / whl / nupkg 等归档；未知扩展名按 zip 魔数自动识别；7z / rar 友好提示
- 并行解包 + 打开即时反馈：拖入文件立即弹进度框，可随时取消（v2.9）
- 引擎多进程并行反编译（v2.9.3）：Fernflower / CFR 切批后多进程并行（CPU 核数-1，上限 8），超大 jar / 大包全量反编译接近核数倍提速；jadx 线程按核数自适应；取消一次终止全部工作进程
- 一键导出反编译工程（Ctrl+Shift+E）：完整反编译 + Gradle 工程骨架 + 依赖推断，IDEA / Android Studio 直接打开（v2.9，215MB fat jar 33 秒）
- 文本格式：java / xml / json / yml / properties / sql / js / css / html / md / bat / sh / log 等自动识别与语法高亮
- 源码/文本可直接编辑（v2.9.4 起 RSyntaxTextArea 内核）：40+ 语言分词高亮、代码折叠、括号匹配、极光主题分词配色；Ctrl+S 保存、另存为、撤销/重做、未保存标记与关闭提示
- 外部编辑器联动（v2.9.4）：右键/文件菜单用 Notepad++（或 VS Code/Sublime）打开当前文件并跳到光标行，大文件秒开
- 新建文件（Ctrl+N）：多种类型模板，Java 自动推断 package；jar/apk 写入解包缓存
- 当前文件查找替换条（Ctrl+F / Ctrl+H），F3 跳转、Ctrl+G 跳行；全局替换 Ctrl+Shift+H
- 二进制文件十六进制预览；中文文件名 / GBK / UTF-16 编码兼容
- Fernflower / CFR / jadx 三引擎反编译（jadx 可选），JDK8 可运行
- 全文搜索：正则、忽略大小写、模糊关键字、模糊文件名、按类型过滤
- 查找引用、大纲导航、按包/类导出源码
- 多语言界面（v3.0.0）：中文 / English / 日本語 / 한국어，工具菜单一键切换（热重建生效）；缺失条目自动回落中文，可手改 res/i18n 自定义文案
- AI 专用任务工具（v3.0.0）：explain_class 类解读 / find_entries 入口分析 / api_usage API 调用点 / string_refs 字符串引用 / security_hints 安全线索 / bytecode_view 字节码视图，MCP 15 个工具 + CLI 对应命令
- **内嵌 AI 助手对话框（v3.1.0）**：工具菜单 → AI 助手，配 OpenAI 兼容 API Key 即可在 GUI 对话，AI 经工具桥直接操控本工具（类解读/入口分析/搜索/安全线索/打补丁等）；权限两档：仅本工具只读（默认）/ 完全权限（写操作弹确认）
- **Notepad++ 风格查找替换大对话框（v3.1.0）**：Ctrl+F / Ctrl+H，五页签——查找 / 替换 / 文件查找 / 工程中查找 / 标记；普通/扩展/正则 + 全词/大小写/循环/反向；文件查找后台扫描可取消，「在文件中替换」保持原编码并自动备份进历史库；标记=行号槽红旗
- **打印当前文件（v3.1.0）**：Ctrl+P 系统打印对话框，页眉文件名、页脚页码
- **历史页单击预览（v3.1.0）**：左侧历史页单击版本只读预览，双击/右键弹出还原/删除处理
- 文件历史备份（v2.9.5）：首次打开自动备份原版、保存覆盖前自动备份旧内容、热修补自动记录产物；左侧「历史」树形页按源文件分组查看/预览/一键还原，同一路径的文件下次拖入即可查到之前的全部改动记录
- 备份自动清理（v2.9.5）：每组滚动窗口 + 全局 500MB 预算 + 30 天过期三层限额，后台线程执行，备份不越积越大
- 查找替换：预览 diff、自动快照、改动历史一键还原
- ProGuard / R8 mapping.txt 反混淆：混淆堆栈还原、代码区查询原始类/方法/字段名
- APK 信息：AndroidManifest 权限/组件、解码 XML、v1/v2/v3 签名证书、resources.arsc 摘要
- 双版本对比：新增/删除类、方法/字段签名、字符串常量差异，可导出报告
- 依赖与调用图：包依赖、类引用、入口方法调用链，支持导出 DOT
- 导出 Gradle 工程骨架：普通 Java / Android，按 import 推断常见依赖
- 书签与搜索历史（跨会话）、备注、搜索结果保存
- 命令行批处理：`ClaudeChanCLI.bat --decompile` / `--diff` / `--deps` / `--gradle` / `--list` / `--search` / `--source`
- 自绘菜单与下拉框，6 套主题（默认极光昼/夜），支持导入 IntelliJ IDEA 主题
- 单 exe 启动，支持拖拽打开；默认单实例，重复打开会在现有窗口载入

## 使用

- 双击 `ClaudeChan.exe` 启动
- 文件或文件夹直接拖进窗口
- 完整操作见 `dist/使用说明.md`

## AI / MCP 接入（v2.9.1）

本工具可被 Claude Code、WorkBuddy、Cursor、Cline 等主流 AI Agent 直接调用：

- **MCP Server**：`tools/mcp/claude_chan_mcp.py`，零依赖（纯 Python 标准库，stdio JSON-RPC），暴露 9 个工具：
  `list_entries`（列条目）/ `decompile`（整包反编译）/ `read_class_source`（单类源码）/ `search_code`（全文搜索）/ `export_gradle_project`（导出工程）/ `apk_info`（包概览）/ `diff_versions`（版本对比）/ `deps_callgraph`（调用链）/ `engine_status`（环境自检）
- **AI 友好 CLI**：`--list`（列条目）、`--search`（反编译源码全文搜索）、`--source`（单类源码直接输出），与原有 `--decompile` / `--gradle` / `--diff` / `--deps` 组成完整命令面
- **接入配置**（WorkBuddy / Claude Code / Cursor / Cline 通用 json 片段）见 **`tools/mcp/README.md`**
- **Skill**：WorkBuddy 与 Claude Code 均有配套 Skill（`~/.workbuddy/skills/decompiler-chan/`、`~/.claude/skills/decompiler-chan/`），AI 不走 MCP 也能命令行直调

MCP 接入示例（各家客户端通用）：

```json
{
  "mcpServers": {
    "claudechan-decompiler": {
      "command": "python",
      "args": ["/path/to/decompiler-cn/tools/mcp/claude_chan_mcp.py"]
    }
  }
}
```

本仓库仅包含源码。
