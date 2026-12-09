<img width="480" height="300" alt="image" src="https://github.com/user-attachments/assets/9aaa9569-9b41-4a16-91d5-69940d3a31d4" />

# Claude 大小姐反编译工坊 | ClaudeChan Decompiler

> 🟢 **当前版本 v3.18.2（2026-12-10）** — Vue 3 + Electron 唯一正式界面。修改前请先读 [STABLE.md](STABLE.md)：什么情况下才该动、改之前必须做什么。

![Version](https://img.shields.io/badge/version-3.18.2-blue) ![Platform](https://img.shields.io/badge/platform-Windows%20%7C%20Linux%20%7C%20macOS-lightgrey) ![Java](https://img.shields.io/badge/Java-8%2B-orange) ![Engines](https://img.shields.io/badge/engines-Fernflower%20%7C%20CFR%20%7C%20jadx-teal) ![Formats](https://img.shields.io/badge/formats-jar%20%7C%20apk%20%7C%20dex%20%7C%20zip%20%7C%20office%20%7C%20PDF-orange) ![AI/MCP](https://img.shields.io/badge/AI%2FMCP-20%20tools-purple) ![i18n](https://img.shields.io/badge/i18n-12%20languages-green) ![Bundled%20JRE](https://img.shields.io/badge/bundled%20JRE-included-brightgreen)

**中文优先的 Java / Android 反编译桌面工具 —— 能看、能改、能热修补，还能让 AI 直接操作。**

不只是"又一个反编译器"。和 jadx / jd-gui 的关键区别：

| 能力 | jadx / jd-gui | 本项目 |
|---|:---:|---|
| 反编译查看源码 | ✅ | ✅ 三引擎（Fernflower / CFR / jadx） |
| 直接改源码并写回 jar | ❌ | ✅ 编辑 + 热修补重编译 |
| 让 AI 助手 / Claude Code 操作 | ❌ | ✅ AI 面板 + MCP 15 工具 + CLI |
| 打开 Office / PDF / 压缩包 / 二进制 | ❌ | ✅ 249 种扩展名 |

## 快速开始（3 步）

1. **下载安装**：[EXE 安装包](https://github.com/xinrongwang60-dotcom/claude-chan-decompiler/releases/latest/download/ClaudeChan-latest.exe) 或 [MSI](https://github.com/xinrongwang60-dotcom/claude-chan-decompiler/releases/latest/download/ClaudeChan-latest.msi)，双击安装（内置 JRE，**无需装 Java**）
2. **拖入文件**：把 `jar / apk / zip` 拖进窗口
3. **看与改**：左侧选文件看源码；改完 `Ctrl+S` 保存，或一键热修补写回 jar

> 首次打开会显示内置示例工程，点一下就能跑通反编译。

## 一键安全审计（v3.17.0 引入，v3.17.1 已全界面国际化）

打开一个 jar / apk，按 `Ctrl+Shift+A`（或点工具栏盾牌），十几秒拿到一份可交付的报告。

**14 类规则**，每条都给证据与修复建议，最后汇总成 0~100 分：

| 类别 | 检查项 |
|---|---|
| 凭据泄露 | PEM 私钥块 · AWS / Google / GitHub 密钥 · JWT · JDBC 口令 · `password=` 赋值 |
| 危险调用 | 命令执行 · 原生反序列化 · 动态加载（DexClassLoader / URLClassLoader / defineClass） |
| 加密与传输 | DES / ECB / MD5 / SHA-1 · 明文 `http://` |
| 文件与组件 | 路径穿越 · WebView 暴露 JS 接口 · 不安全存储 · 硬编码内网 IP |
| 依赖风险 | fastjson 1.x · Log4j 1.x · Commons Collections · XStream · Shiro · SnakeYAML |

- **报告里所有密钥自动脱敏**（只留前 4 位与长度），转发出去也不会二次泄露。
- 可导出 Markdown，或一键复制成「AI 提示词」继续让模型深挖。
- CLI 同样支持，可直接卡 CI：`--audit app.jar --fail-on high`（命中即退出码 3）。

```bash
ClaudeChanCLI.bat --audit app.jar --md          # Markdown 报告
ClaudeChanCLI.bat --audit app.jar               # JSON（给脚本 / Agent 用）
ClaudeChanCLI.bat --audit app.jar --fail-on high # 有高危就失败，适合流水线
```

### 在 IDE 里用

| 编辑器 | 安装方式 |
|---|---|
| VS Code | 装 `plugins/vscode/claudechan-decompiler-3.17.0.vsix`，右键 jar → 一键安全审计 |
| IntelliJ / Android Studio | 构建 `plugins/jetbrains`（`./gradlew buildPlugin`），或直接导入 `external-tools/ClaudeChan-tools.xml` |

**Keywords / 关键词**: Java decompiler, jar/apk/dex 反编译, Fernflower, CFR, jadx, bytecode viewer, reverse engineering, APK analyzer, security audit, hardcoded secrets, Gradle export, hot-patch recompile, MCP tools for AI agents, Claude AI desktop, Electron GUI decompiler, VS Code extension, IntelliJ plugin, developer productivity tool, i18n (12 languages), 中文反编译工具, AI assistant, deobfuscation, office/PDF viewer, hex viewer

## English

**ClaudeChan Decompiler** is a Chinese-friendly desktop GUI that decompiles `jar / war / ear / zip / apk / dex / class` into readable Java source (Fernflower / CFR / jadx engines, multi-process parallel). Beyond viewing, it closes the whole workflow: **editable source with syntax highlighting, full-text & in-project search (Notepad++-style find/replace), one-click Gradle project export, hot-patch recompilation back into the jar, ProGuard/R8 mapping retrace, APK signature & manifest inspection, version diff, and automatic file history backups**. It ships a **CodeBuddy-style dockable AI panel** (OpenAI-compatible *and* Anthropic native protocols, presets for DeepSeek / Kimi / OpenAI / Claude / Gemini / Groq / Qwen / GLM / OpenRouter / Ollama, custom endpoints) plus an **MCP server (20 tools) and AI-friendly CLI**, so Claude Code / Codex CLI / Cursor / WorkBuddy / Cline / Gemini CLI can operate the tool directly. **v3.17.0 adds one-click security audit** (14 rule families: hardcoded secrets, command execution, deserialization, dynamic loading, weak crypto, plaintext HTTP, path traversal, WebView bridges, risky libraries — with masked evidence, remediation advice and a 0–100 score) plus **multi-archive workspace** and **VS Code / JetBrains integrations**. Runs on Java 8+; **Windows MSI installer with bundled JRE (no Java needed)**, single exe on Windows, cross-platform zip available. UI in **12 languages**: 简体中文 / 繁體中文 / English / 日本語 / 한국어 / Français / Deutsch / Español / Português / Italiano / Русский / Tiếng Việt.

If you find it useful, please give it a ⭐ — it helps others discover the project.

> 觉得有用的话，给个 ⭐ Star，让更多人看到这个项目。

## 功能

> 扩展名 + 文件头魔数双重识别，**覆盖 249 种扩展名**，无扩展名也能按内容嗅探打开。

### 📦 支持格式总览

| 类别 | 数量 | 代表格式 |
|---|---:|---|
| 📝 文本 / 代码 | 165 | java · py · js · ts · json · xml · yaml · md · sql · sh · css · html |
| 🖼️ 图片 / 音视频 | 28 | png · jpg · gif · webp · svg · mp3 · wav · mp4 · webm · mov · mkv |
| 📄 Office / 文档 | 23 | doc · docx · xls · xlsx · ppt · pptx · odt · ods · odp · epub |
| ⚙️ 原生二进制 | 22 | dll · exe · so · dylib · bin · class · db · sqlite · wasm |
| 🗜️ 压缩包 / 归档 | 31 | zip · jar · war · ear · apk · aab · aar · apks · xapk · jmod · crx · nupkg · whl · tar · tgz · gz |
| 🔬 反编译产物 | 6+ | jar · war · ear · apk · dex · class（三引擎 + 魔数嗅探） |

<details>
<summary><b>展开完整功能清单（53 项 · 6 大类）</b></summary>

### 🚀 反编译与分析核心

- 🚀 **三引擎反编译** — Fernflower / CFR / jadx 三大引擎，jadx 可选安装，JDK 8 即可运行
- ⚡ **多进程并行反编译**（v3.13.0）— Fernflower / CFR 按 CPU 核数多进程并行（上限 8），超大 jar 接近核数倍提速；jadx 线程自适应，取消一次终止全部工作进程
- ⏱ **即时解包反馈** — 拖入文件立即弹进度框，多线程解包 215MB fat jar 约 300ms，随时可取消
- 📦 **单类批量反编译**（v3.5.0）— 点一个类时同包一批一起反编译，一次 JVM 起、多类产出，后续点同包类秒开
- ⚙️ **引擎参数面板**（v3.5.0）— 预设（默认/极速/保真/混淆友好/自定义）+ 并行进程 1~16 可调 + 高级参数串，改参数自动失效缓存
- 📤 **一键导出反编译工程** — Ctrl+Shift+E 完整反编译 + Gradle 骨架 + 依赖推断，IDEA / Android Studio 直接打开（215MB fat jar 约 33 秒）
- 🏗 **Gradle 工程导出** — 普通 Java / Android，按 import 推断常见依赖
- 🎯 **代码导航** — Ctrl+点击 / F12 跳定义，Ctrl+Alt+H 查调用者，Ctrl+Alt+U 看继承层级，基于字节码无需反编译
- 🔍 **查找引用与导航** — 查找引用、大纲导航、按包 / 类导出源码
- 🗺 **ProGuard / R8 反混淆** — mapping.txt 导入后混淆堆栈一键还原，右键查原始类 / 方法 / 字段名
- ⚖️ **双版本对比** — 新增 / 删除类、方法字段签名、字符串常量差异，可导出报告
- 🕸 **依赖与调用图** — 包依赖、类引用、入口方法调用链，支持导出 DOT
- 📱 **APK 信息视图** — AndroidManifest 权限 / 组件、解码 XML、v1/v2/v3 签名证书、resources.arsc 摘要
- 💻 **命令行批处理** — `--decompile` / `--diff` / `--deps` / `--gradle` / `--list` / `--search` / `--source`，AI 友好输出

### 📄 格式识别与内容预览

- 🧩 **多格式识别** — 扩展名 + 文件头魔数双重判断，未知扩展名按 zip 魔数识别，7z / rar 给出友好提示
- 🔎 **无扩展名内容识别**（v3.10.2）— 先嗅探内容再决定打开方式，代码 / XML / JSON / YAML / SQL / Shell / Dockerfile 自动匹配高亮，压缩包内无后缀条目同样生效
- 🧰 **开发格式五端对齐**（v3.10.3）— 165 个开发 / 配置后缀在文件选择框、类型判定、语言映射、CLI 文本判定、Swing 高亮五处一致
- 🖌 **文本格式识别** — java / xml / json / yml / properties / sql / js / css / html / md / bat / sh / log 等自动识别并高亮
- 📝 **Notepad++ 式直接打开**（v3.9.0）— docx / xlsx / pptx / odt / ods / odp / epub 抽成可读文本（表格按 TSV、幻灯片按页）；UTF-8 / BOM / GBK 自动识别可编辑保存；60+ 语言高亮、Monaco 全 84 语言；CLI 与 MCP 同步可用
- 📊 **复杂表格与基础编辑**（v3.10.0）— Excel 公式 / 缓存值 / 合并单元格 / 隐藏 sheet 全识别，ODS 多工作表，公式栏可写回 XLSX 值或公式；视频黑色沉浸预览 + 全屏
- 🖼 **图文混排完整展示**（v3.10.7）— Word 同段多图 / 表格内图 / 文本框 VML / 页眉页脚图全保留按原文序展示；Excel 工作表插图、PPT 同页重复图、PDF 扫描件清晰度增强
- 📕 **PDF 与富内容预览**（v3.10.1）— pdf.js 按页渲染，翻页 / 缩放 / 适应窗口 / 文本提取，字体映射离线打包；Word / PPT 内嵌图片、图表缓存数据、OLE 附件可识别
- 🗜 **压缩包左侧目录树**（v3.15.0）— zip / jar / war / apk / tar / tar.gz 原层级逐级展开（含空目录），支持嵌套包、按类型预览文本 / 图片 / 音视频 / 办公文档，左侧树与预览选中态联动
- 🧱 **二进制乱码兜底**（v3.11.1）— PDF / class / dex / 压缩包按魔数分流，永不按文本吐乱码；工具菜单一键全量反编译整个 jar / war / apk / zip
- 🔢 **十六进制查看**（v3.13.0）— dll / exe / so / dylib 按页显示 offset / hex / ASCII 三列、可打印字符串与 PE / ELF / Mach-O 头信息，不再空白

### ✏️ 编辑 · 查找 · 文件操作

- ✏️ **源码直接编辑**（v2.9.4）— RSyntaxTextArea 内核，40+ 语言分词高亮 / 代码折叠 / 括号匹配 / 极光主题；Ctrl+S 保存、另存为、撤销重做、未保存标记
- 🔍 **Notepad++ 风格查找替换** — Ctrl+F / Ctrl+H 五页签大对话框（查找 / 替换 / 文件查找 / 工程中查找 / 标记）；普通 / 扩展 / 正则 + 全词 / 大小写 / 循环 / 反向；后台扫描可取消，替换保持原编码并自动备份
- 📖 **全文搜索** — 正则、忽略大小写、模糊关键字 / 文件名、按类型过滤
- 🆕 **新建文件** — Ctrl+N 多种类型模板，Java 自动推断 package，jar / apk 写入解包缓存
- 📍 **文件路径操作**（v3.10.5）— 菜单与标签右键可复制完整路径、在系统文件管理器定位选中；工程内自动拼根路径，压缩包内定位到外层包
- 🔗 **外部编辑器联动** — 右键用 Notepad++ / VS Code / Sublime 打开当前文件并跳到光标行，大文件秒开
- ✨ **打开 / 关闭体验**（v3.10.6）— 状态栏显示进度与类型、重复打开切换而非新开、关闭列出未保存文件、状态栏路径点击即可复制
- ⭐ **书签与搜索历史** — 跨会话书签 + 备注、搜索历史、搜索结果保存

### 🤖 AI 助手与 MCP

- 🤖 **AI 助手真接通**（v3.8.0）— LLM 调用下沉 core 层，Swing 与 Vue 共用；OpenAI 兼容 + Anthropic 官方双协议；AI 经工具桥调用分析能力并回喂；权限两档、API Key 只回传掩码
- 💬 **内嵌 AI 助手对话框**（v3.1.0）— Ctrl+Shift+I，DeepSeek / Moonshot / OpenAI / Ollama 均可；类解读 / 入口分析 / 全文搜索 / 安全线索 / 打补丁 / 导出工程；v3.4.3 可拖宽分栏 / 语音输入 / 权限档常驻
- 🧠 **AI 会话缓存与记忆**（v3.2.0）— 多会话本地缓存可切换 / 删除 / 续聊，超 35 万字符自动压缩摘要，一键测试连接，Key 本地混淆存储，对话可导出 Markdown
- 🛠 **AI 专用任务工具** — explain_class / find_entries / api_usage / string_refs / security_hints / bytecode_view 等，MCP 15 个工具 + CLI 对应命令，Claude Code / Cursor / WorkBuddy 等 Agent 直调

### 🕒 版本管理与数据安全

- 🕒 **文件版本管理**（v3.12.0）— 打开即备份原版、保存前留版、关闭落成「编辑版本」；原版封存到不可变保险库；左侧版本面板可预览 / 还原 / 清空；按内容指纹识别改名历史
- 🗂 **文件历史备份** — 首次打开备份原版、覆盖前备份旧内容、热修补记录产物；历史树按源文件分组，单击只读预览、双击 / 右键还原；查找替换带 diff 与自动快照
- 🧹 **备份自动清理**（v3.2.0）— 默认永不过期，同文件 30 秒连续保存节流只记最后一次；滚动窗口 + 全局 500MB 预算兜底；按设置清理 / 清空全部
- 💾 **未保存内容自动保存**（v3.2.0）— 关闭程序前与每 60 秒自动快照进历史库，崩溃 / 断电也能找回
- 🛡 **办公写回安全 + YAML**（v3.10.4）— XLSX 写回前备份、写后按 ZIP / XML / 工作表引用校验，不过不覆盖原文件；YAML 缩进宽度识别 / Tab 报错 / 重复 key / 冒号空格提醒
- 🔔 **外部改动检测**（v3.13.1）— 文件被外部修改自动提示重新加载，有未保存改动不覆盖；文件 / 文件夹 / office / 媒体 / PDF / 压缩包 / 二进制 / 文本各格式拖放都能打开

### 🖥 界面 · 体验 · 系统

- 🖥 **Vue 3 重写版**（v3.8.0 起唯一正式界面）— 后端逻辑一行未改，25+ HTTP 接口（随机端口 + token 校验、零依赖）；Vue 3 + Element Plus + Monaco，大文件自动切轻量视图；登录动画与桌面图标沿用原版；旧 Swing 界面已封存不再维护
- ⚙️ **Vue 设置中心**（v3.8.0）— 界面（字号 / 缩放 / 编辑器 / 主题 / 语言）、AI（地址 / 协议 / Key / 模型 / 权限）、关于三页签；语言即刻生效写回后端；引擎参数与历史面板同后端配置
- 🔄 **安装包自动更新**（v3.10.8）— 每 6 小时检查，自动后台下载显示进度，一键安装并重启，退出时也会自动安装；安装前确认未保存文件避免丢改动
- ✨ **美观动画通知**（v3.14.1）— 右上角通知卡：滑入 / 图标弹跳 / 打勾描边 / 自动消失进度条；悬停抬升发光、按压缩放、点击涟漪；打开成功卡可一键定位文件，亮暗主题自适应
- 🌐 **多语言界面**（v3.4.0）— 12 种语言一键热切换立即生效，西文缺失回落英文，可手改 res/i18n 自定义文案
- 🎨 **主题与 UI** — 6 套主题默认极光昼 / 夜，支持导入 IntelliJ IDEA 主题
- 🖨 **统一打印中心**（v3.11.0）— Ctrl+P WPS 式预览，系统打印机 / 份数 / 页码 / 纸张 / 方向 / 边距 / 缩放 / 彩色 / 双面 / 页眉页脚 / PDF 导出，覆盖全格式
- 📂 **图标拖放启动**（v3.12.1）— 文件拖到桌面 / 任务栏图标启动即自动打开，已运行交给同一实例处理，支持空格 / 中文路径
- 🪶 **单 exe 启动** — 支持拖拽打开，默认单实例，重复打开在现有窗口载入
- ☕ **支持开发者**（v3.3.0）— 帮助菜单直达关于页，邮箱点击复制、微信收款码点击看大图

</details>

## 下载安装

> 📌 **当前最新版本：v3.18.2**（2026-12-10）— 固定直链永远指向这一版；已安装的话启动后会自动检查并下载新版，一键安装即可生效



| 下载 | 直链 | 说明 |
|---|---|---|
| 🪟 **EXE 安装向导（v3.8.0 新界面）** | [ClaudeChan-latest.exe](https://github.com/xinrongwang60-dotcom/claude-chan-decompiler/releases/latest/download/ClaudeChan-latest.exe) | Vue 3 + Element Plus 新版界面，**内置精简 JRE**，零 Java 环境也能跑；安装向导可自选目录，桌面/开始菜单快捷方式 |
| 🪟 **MSI 安装包（新界面）** | [ClaudeChan-latest.msi](https://github.com/xinrongwang60-dotcom/claude-chan-decompiler/releases/latest/download/ClaudeChan-latest.msi) | Vue 3 新界面，Windows 安装程序，**内置精简 JRE + javac**，无需自装 Java、零依赖、功能完整（含热修补 / 十六进制协议转换 / 全局字号缩放），开始菜单/桌面快捷方式，免管理员权限。与上方 EXE 界面相同，仅安装格式不同 |
| 📦 **绿色版 zip** | [ClaudeChan-latest-cross.zip](https://github.com/xinrongwang60-dotcom/claude-chan-decompiler/releases/latest/download/ClaudeChan-latest-cross.zip) | 解压即用，Windows（需 Java 8+）/ Linux / macOS；含 12 项编码切换、HTML/XML 全 token 高亮 |
| 🗂 **历史全部版本** | [Releases 页](https://github.com/xinrongwang60-dotcom/claude-chan-decompiler/releases) | 每个版本的安装包 / 更新日志 |

## 使用

- **Windows 用户（推荐）**：点上方「EXE 安装向导」下载 `ClaudeChan-latest.exe` 双击按提示装——**Vue 3 新界面**，自带精简 JRE，**无需自己安装 Java**，可自选安装目录，桌面/开始菜单自动建快捷方式
- **偏好 MSI 格式**：下载 `ClaudeChan-latest.msi` 双击安装，与 EXE 同为 Vue 3 新界面，仅安装格式不同
- **绿色版**：下载 `ClaudeChan-latest-cross.zip` 解压后双击 `ClaudeChan.exe`（Windows 需自备 Java 8+）；Linux / macOS 用 `ClaudeChan.sh`
- 文件或文件夹直接拖进窗口
- 完整操作见 `dist/使用说明.md`
- **Swing 老界面**：已封存为 `archive/ClaudeChan-Swing-legacy-20261204.zip`，仅归档留念，不再维护、不再提供更新

## AI / MCP 接入（v3.4.0）

本工具可被 Claude Code、**Codex CLI**、WorkBuddy、Cursor、Cline、Windsurf、**Gemini CLI** 等主流 AI Agent 直接调用，一站式接入清单见仓库根 **`AI_TOOLS.md`**：

- **MCP Server**：`tools/mcp/claude_chan_mcp.py`，零依赖（纯 Python 标准库，stdio JSON-RPC），暴露 15 个按任务拆分的工具：
  `list_entries`（列条目）/ `decompile`（整包反编译）/ `read_class_source`（单类源码）/ `search_code`（全文搜索）/ `export_gradle_project`（导出工程）/ `apk_info`（包概览）/ `diff_versions`（版本对比）/ `deps_callgraph`（调用链）/ `engine_status`（环境自检）/ `explain_class`（类解读）/ `find_entries`（入口分析）/ `api_usage`（API 调用点）/ `string_refs`（字符串引用）/ `security_hints`（安全线索）/ `bytecode_view`（字节码视图）
- **AI 友好 CLI**：`--tools`（v3.4.0，输出能力目录）、`--list`、`--search`、`--source`，与原有 `--decompile` / `--gradle` / `--diff` / `--deps` / `--patch` / `--hardening` / `--bench` 组成完整命令面
- **GUI AI 面板**：OpenAI 兼容 + Anthropic 双协议，各家模型预设齐全，支持自定义接入
- **接入配置**（WorkBuddy / Claude Code / Codex CLI / Cursor / Cline / Gemini CLI 片段）见 **`AI_TOOLS.md`** 与 `tools/mcp/README.md`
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
