<img width="480" height="300" alt="image" src="https://github.com/user-attachments/assets/9aaa9569-9b41-4a16-91d5-69940d3a31d4" />

# Claude 大小姐反编译工坊 | ClaudeChan Decompiler

> 🟢 **当前版本 v3.15.0（2026-12-09）** — Vue 3 + Electron 唯一正式界面；压缩包目录树移到左侧文件树面板逐级浏览，中间专注内容预览，不再"左侧空白"。修改前请先读 [STABLE.md](STABLE.md)：什么情况下才该动、改之前必须做什么。

![Version](https://img.shields.io/badge/version-3.15.0-blue) ![Platform](https://img.shields.io/badge/platform-Windows%20%7C%20Linux%20%7C%20macOS-lightgrey) ![Java](https://img.shields.io/badge/Java-8%2B-orange) ![Engines](https://img.shields.io/badge/engines-Fernflower%20%7C%20CFR%20%7C%20jadx-teal) ![Formats](https://img.shields.io/badge/formats-jar%20%7C%20apk%20%7C%20dex%20%7C%20zip%20%7C%20office%20%7C%20PDF-orange) ![AI/MCP](https://img.shields.io/badge/AI%2FMCP-15%20tools-purple) ![i18n](https://img.shields.io/badge/i18n-12%20languages-green) ![Bundled%20JRE](https://img.shields.io/badge/bundled%20JRE-included-brightgreen)

面向 Java / Android 的中文反编译桌面工具，Vue 3 新界面，开箱即用。（Swing 老界面已封存，不再维护）

**Keywords / 关键词**: Java decompiler, jar/apk/dex 反编译, Fernflower, CFR, jadx, bytecode viewer, reverse engineering, APK analyzer, Gradle export, hot-patch recompile, MCP tools for AI agents, Claude AI desktop, Electron GUI decompiler, developer productivity tool, i18n (12 languages), 中文反编译工具, AI assistant, deobfuscation, office/PDF viewer, hex viewer

## English

**ClaudeChan Decompiler** is a Chinese-friendly desktop GUI that decompiles `jar / war / ear / zip / apk / dex / class` into readable Java source (Fernflower / CFR / jadx engines, multi-process parallel). Beyond viewing, it closes the whole workflow: **editable source with syntax highlighting, full-text & in-project search (Notepad++-style find/replace), one-click Gradle project export, hot-patch recompilation back into the jar, ProGuard/R8 mapping retrace, APK signature & manifest inspection, version diff, and automatic file history backups**. It ships a **CodeBuddy-style dockable AI panel** (OpenAI-compatible *and* Anthropic native protocols, presets for DeepSeek / Kimi / OpenAI / Claude / Gemini / Groq / Qwen / GLM / OpenRouter / Ollama, custom endpoints) plus an **MCP server (15 tools) and AI-friendly CLI**, so Claude Code / Codex CLI / Cursor / WorkBuddy / Cline / Gemini CLI can operate the tool directly. Runs on Java 8+; **Windows MSI installer with bundled JRE (no Java needed)**, single exe on Windows, cross-platform zip available. UI in **12 languages**: 简体中文 / 繁體中文 / English / 日本語 / 한국어 / Français / Deutsch / Español / Português / Italiano / Русский / Tiếng Việt.

If you find it useful, please give it a ⭐ — it helps others discover the project.

> 觉得有用的话，给个 ⭐ Star，让更多人看到这个项目。

## 功能

- 🧩 **多格式识别**（扩展名 + 文件头魔数双重判断，class / jar / war / ear / zip / apk / dex / 文件夹乃至任意普通文件都能打开；gzip / tar / xapk / apks / aab / ipa / whl / nupkg 等归档自动归一，未知扩展名按 zip 魔数识别，7z / rar 友好提示）
- 📄 **Notepad++ 式直接打开**（v3.9.0）：docx/xlsx/pptx/odt/ods/odp/epub 抽成可读文本（表格按 TSV、幻灯片按页），普通文本 UTF-8/BOM/GBK 自动识别并可编辑保存；60+ 语言精确高亮，Vue 端注册 Monaco 全 84 种语言；CLI `--office` / `--text`、MCP `read_office_document` / `read_text_file` 同步可用
- 📊 **复杂表格与基础编辑**（v3.10.0）：Excel 公式（含 shared 公式）、缓存值、合并单元格、隐藏 sheet 全部识别；ODS 多工作表；公式栏可写回 XLSX 值或公式；视频黑色沉浸预览 + 全屏；Go/Python/Rust/TS 等开发文件精确高亮
- 🗜️ **压缩包左侧树**（v3.10.0）：zip/jar/war/apk/tar/tar.gz 按原层级逐级展开，支持嵌套包、按类型预览文本/图片/音视频/办公文档；7z/rar 给出明确提示，不做假兼容
- 📕 **PDF 与富内容预览**（v3.10.1）：PDF 用 pdf.js 按页渲染，支持翻页/缩放/适应窗口/文本提取，字体映射离线打包；Word/PPT 内嵌图片、图表缓存数据与 OLE 附件都能识别展示
- 🔎 **无扩展名内容识别**（v3.10.2）：没有格式的文件先嗅探内容再决定打开方式；代码、XML、JSON、YAML、SQL、Shell、Dockerfile 等按内容匹配 Monaco 高亮，压缩包内无后缀条目同样生效
- 🧰 **开发格式五端对齐**（v3.10.3）：165 个开发/配置后缀在文件选择框、类型判定、语言映射、CLI 文本判定、Swing 高亮五处一致；扩展名映射优先于内容嗅探，修复 `.scss` 被误判成 PowerShell 及 `.yml`/`.properties`/`.hbs`/`.tf` 选不到或打不开的问题
- 🛡️ **办公写回安全 + YAML 精细体验**（v3.10.4）：XLSX 写回前自动备份、写后按 ZIP/XML/工作表引用做结构校验，校验不过不覆盖原文件；界面可一键校验文件结构；YAML 自动识别缩进宽度、Tab 缩进报错、重复 key / 冒号空格 / 引号闭合提醒，缩进可视化并显示在状态条
- 📍 **文件路径操作**（v3.10.5）：文件菜单与标签右键菜单都能复制当前文件完整路径、在系统文件管理器中定位并选中文件；工程内文件自动拼接工程根路径，压缩包内文件定位到外层压缩包
- ✨ **打开/关闭体验优化**（v3.10.6）：打开时状态栏显示进度、成功后带文件类型提示；重复打开改为“已切换到该文件”；关闭确认列出具体未保存文件名，关闭后给出轻量反馈；状态栏直接显示当前文件完整路径，点击即可复制；修复 PDF 误走文本打开链路的问题
- 🖼️ **图文混排完整展示**（v3.10.7）：Word 同段多图、重复图片、表格内图片、文本框 / VML 图片、页眉页脚图片全部保留并按原文顺序展示；修复 OOXML 绝对路径关系拼错导致图片丢失；Excel 工作表插图与 media 兜底图片可查看；PPT 同页重复图片不再被去重；PDF 扫描件渲染清晰度与容错增强
- 🔄 **安装包自动更新**（v3.10.8）：启动后台识别最新版并自动下载，下载完成一键安装重启，更新完直接回到可用状态；帮助菜单可手动检查，退出时自动安装已下载更新
- 🖨️ **统一打印中心**（v3.11.0）：文件菜单 / Ctrl+P 打开 WPS 式打印预览；支持系统打印机、份数、页码范围、纸张/方向/边距、缩放、彩色/灰度、双面、页眉页脚与 PDF 导出；覆盖办公三件套、代码文本、PDF、图片、压缩包目录等格式
- 🧱 **二进制乱码兜底 + 一键全量反编译**（v3.11.1）：PDF / class / dex / 压缩包按魔数分流，永不按文本吐乱码；工具菜单一键反编译整个 jar / war / apk / zip，也支持强制清缓存重编
- 🕒 **文件版本管理**（v3.12.0）：打开即备份原版，保存前自动留版，修改到关闭落成「编辑版本」；原版封存到不可变保险库，任何清理/还原都不删除；左侧版本面板可预览、还原、清空；拖入改名或改过的文件按内容指纹自动识别历史
- 📂 **图标拖放启动**（v3.12.1）：把文件拖到桌面/任务栏软件图标上启动会自动打开该文件；已运行时再拖入交给同一实例处理，不再开第二个窗口；支持路径含空格/中文
- 🔍 **二进制十六进制查看 + 逐级浏览**（v3.13.0）：dll / exe / so / dylib 等原生二进制按页显示 offset/hex/ASCII 三列、可打印字符串与 PE/ELF/Mach-O 头信息，不再空白；文件夹树按需展开（大目录不卡死），支持展开全部/折叠全部/定位当前；窗口内一次拖入多个文件逐个打开；工程树文件自动关联版本历史
- 🔔 **外部改动检测 + 拖文件夹修复**（v3.13.1）：文件被其他程序修改后自动识别并提示重新加载；拖文件夹到软件图标启动不再空白（目录也会打开）；文件/文件夹、office/媒体/PDF/压缩包/二进制/文本各格式拖放都能打开
- ✨ **美观动画通知 + 点击感**（v3.14.1）：打开/关闭及各类改动反馈统一为右上角通知卡；滑入动画、类型图标弹跳、成功打勾描边、自动消失进度条；**悬停抬升发光、按压下沉、点击涟漪扩散、图标旋转**，打开成功卡可一键「定位文件」；路径点击复制，亮暗主题自适应
- 🌳 **压缩包左侧目录树**（v3.15.0）：打开 zip/jar 等压缩包后，目录树直接显示在左侧文件树面板（含空目录），逐级展开、点击条目中间预览文本/图片/音视频/办公文档/嵌套包；左侧树与预览选中态联动，不再出现「左侧空白、树挤在中间」
- ⚡ **并行解包与即时反馈**（拖入文件立即弹出进度框，多线程解包 215MB fat jar 约 300ms，随时可取消）
- 🚀 **多进程并行反编译**（Fernflower / CFR 切批后按 CPU 核数多进程并行、上限 8，超大 jar / 大包全量反编译接近核数倍提速；jadx 线程按核数自适应；取消一次终止全部工作进程）
- 📦 **一键导出反编译工程**（Ctrl+Shift+E，完整反编译 + Gradle 工程骨架 + 依赖推断，IDEA / Android Studio 直接打开，215MB fat jar 33 秒）
- ✏️ **源码直接编辑**（v2.9.4 起 RSyntaxTextArea 内核，40+ 语言分词高亮、代码折叠、括号匹配、极光主题分词配色；Ctrl+S 保存、另存为、撤销/重做、未保存标记与关闭确认）
- **代码导航（看懂速度）**：Ctrl+点击/F12 跳方法定义，Ctrl+Alt+H 查调用者，Ctrl+Alt+U 看继承层级；基于字节码解析，无需反编译即可给出调用与继承关系。
- 🖥 **Vue 3 重写版（v3.8.0 起为唯一正式界面）**：后端 Java 逻辑一行未改，全部能力经**本地 HTTP 桥接层**（25+ 个接口、随机端口 + token 校验、零第三方依赖）开放给前端；界面为 Vue 3 + Element Plus + Monaco Editor，菜单/对话框/表单观感由成熟组件库保证，大文件自动切轻量视图不卡顿，登录动画与桌面图标沿用原版。**旧版 Swing 界面已打包封存，不再维护、不再发布。**
- 🤖 **AI 助手真接通（v3.8.0）**：LLM 调用下沉到 core 层，Swing 与 Vue 共用同一份实现；OpenAI 兼容与 Anthropic 官方双协议；AI 可经工具桥调用本工具的分析能力（列清单/找入口/解读类/读源码/搜代码/查 API 调用/找字符串引用/看安全线索/看字节码），结果回喂后继续回答；权限两档（仅本工具只读 / 完全访问），API Key 只回传掩码不明文回显。
- ⚙️ **Vue 设置中心（v3.8.0）**：界面（字号/整体缩放/编辑器字号/主题/语言）、AI 助手（地址/协议/Key/模型/默认权限）、关于三页签；语言切换**立即生效**并写回后端配置；另有引擎参数面板与历史备份面板，与 Swing 侧同一套后端配置。
- 🔔 **安装包自动更新**（v3.10.8）：启动后延迟检查新版（每 6 小时复查），发现后自动后台下载并显示进度；下载完成一键「安装并重启」，退出时也会自动安装已下载更新；帮助菜单可手动检查，MSI 等场景提供发布页兜底；安装前会确认未保存文件，避免丢改动。
- 🖌 **文本格式识别**（java / xml / json / yml / properties / sql / js / css / html / md / bat / sh / log 等自动识别并语法高亮）
- 🔗 **外部编辑器联动**（右键 / 文件菜单用 Notepad++ / VS Code / Sublime 打开当前文件并跳到光标行，大文件秒开）
- 🔍 **Notepad++ 风格查找替换**（Ctrl+F / Ctrl+H 弹出五页签大对话框：查找 / 替换 / 文件查找 / 工程中查找 / 标记；普通 / 扩展 / 正则 + 全词 / 大小写 / 循环 / 反向；文件查找后台扫描可取消，「在文件中替换」保持原编码并自动备份进历史库；标记 = 行号槽旗标）
- ⚙️ **引擎参数面板**（v3.5.0，引擎设置双页签：预设（默认/极速/保真/混淆友好/自定义）+ 并行进程数 1~16 可调 + Fernflower/CFR 高级参数串；参数名从内核源码实测提取，改参数自动失效缓存重编）
- 🚀 **单类批量反编译**（v3.5.0，点一个类时同包一批一起反编译，一次 JVM 起、多类产出，后续点同包类秒开；批量大小可调/可关，直击"点开慢"的 JVM 冷启动根源）
- 🤖 **内嵌 AI 助手对话框**（v3.1.0，Ctrl+Shift+I，配 OpenAI 兼容 API Key 即可在 GUI 里对话——DeepSeek / Moonshot / OpenAI / Ollama 均可；AI 经工具桥直接操控本工具：类解读 / 入口分析 / 全文搜索 / 安全线索 / 打补丁 / 导出工程；权限两档——默认仅本工具只读，完全权限写操作弹确认；v3.4.3 面板升级：可拖宽分栏 / 隐藏后右边缘 AI 标识条一点即回 / 输入框可拉伸 / 🎤 麦克风语音输入（Win+H）/ 权限档常驻底部）
- 💬 **AI 会话缓存与记忆**（v3.2.0，多个会话本地缓存可切换 / 删除 / 重开继续聊；上下文超 35 万字符自动把早期对话压缩成摘要；一键测试连接；API Key 本地混淆存储；对话可导出 Markdown）
- 💾 **未保存内容自动保存**（v3.2.0，关闭程序前与每 60 秒定时把未保存的编辑内容自动快照进历史库，崩溃 / 断电也能找回）
- 🛠 **AI 专用任务工具**（explain_class 类解读 / find_entries 入口分析 / api_usage API 调用点 / string_refs 字符串引用 / security_hints 安全线索 / bytecode_view 字节码视图等，MCP 15 个工具 + CLI 对应命令，Claude Code / Cursor / WorkBuddy 等 Agent 直调）
- 🗂 **文件历史备份**（首次打开备份原版、保存覆盖前备份旧内容、热修补自动记录产物；左侧「历史」树形页按源文件分组，单击只读预览、双击 / 右键还原处理；查找替换带预览 diff 与自动快照，改动历史一键还原；同一文件下次拖入即可查到之前全部改动记录）
- 🧹 **备份自动清理**（v3.2.0 起默认永不过期，想清随时手动清；同文件 30 秒连续保存自动节流只记最后一次；每文件滚动窗口 + 全局 500MB 预算兜底不越积越大；历史页清理菜单支持按设置清理 / 清空全部 / 备份设置）
- 🌐 **多语言界面**（v3.4.0 扩展到 12 种：简体 / 繁體 / English / 日本語 / 한국어 / Français / Deutsch / Español / Português / Italiano / Русский / Tiếng Việt，工具菜单与设置中心一键热切换立即生效，v3.4.1 修复非中英日韩语言重启被重置的问题，西文缺失条目回落英文，可手改 res/i18n 自定义文案）
- ⚙️ **设置中心**（v3.3.0，v3.4.0 升级独立「设置」菜单头：设置中心 / AI 助手 / 备份设置 / 外部编辑器 / 语言切换集中管理，五页签聚合全部配置，保存即生效）
- ☕ **支持开发者**（v3.3.0，帮助菜单「支持开发者...」直达关于页：邮箱点击复制、微信收款码点击看大图——觉得好用请作者喝杯奶茶）
- 🖨 **打印当前文件**（Ctrl+P 系统打印对话框，页眉文件名、页脚页码）
- 🆕 **新建文件**（Ctrl+N 多种类型模板，Java 自动推断 package；jar/apk 写入解包缓存）
- 📝 **当前文件查找替换条**（Ctrl+F / Ctrl+H，F3 跳转、Ctrl+G 跳行，全局替换 Ctrl+Shift+H）
- 🔢 **十六进制预览与编码兼容**（二进制文件 hex 预览；中文文件名 / GBK / UTF-16 编码兼容）
- ⚙️ **三引擎反编译**（Fernflower / CFR / jadx，jadx 可选安装，JDK8 即可运行）
- 📖 **全文搜索**（正则、忽略大小写、模糊关键字、模糊文件名、按类型过滤）
- 🎯 **查找引用与导航**（查找引用、大纲导航、按包 / 类导出源码）
- 🗺 **ProGuard / R8 反混淆**（mapping.txt 导入后混淆堆栈一键还原，代码区右键查询原始类 / 方法 / 字段名）
- 📱 **APK 信息视图**（AndroidManifest 权限 / 组件、解码 XML、v1/v2/v3 签名证书、resources.arsc 摘要）
- ⚖️ **双版本对比**（新增 / 删除类、方法 / 字段签名、字符串常量差异，可导出报告）
- 🕸 **依赖与调用图**（包依赖、类引用、入口方法调用链，支持导出 DOT）
- 🏗 **Gradle 工程导出**（普通 Java / Android，按 import 推断常见依赖）
- ⭐ **书签与搜索历史**（跨会话书签 + 备注、搜索历史、搜索结果保存）
- 💻 **命令行批处理**（`ClaudeChanCLI.bat --decompile` / `--diff` / `--deps` / `--gradle` / `--list` / `--search` / `--source`，AI 友好输出）
- 🎨 **主题与 UI**（自绘菜单与下拉框，6 套主题默认极光昼 / 夜，支持导入 IntelliJ IDEA 主题）
- 🪶 **单 exe 启动**（支持拖拽打开；默认单实例，重复打开会在现有窗口载入）

## 下载安装

> 📌 **当前最新版本：v3.15.0**（2026-12-09）— 固定直链永远指向这一版；已安装的话启动后会自动检查并下载新版，一键安装即可生效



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
