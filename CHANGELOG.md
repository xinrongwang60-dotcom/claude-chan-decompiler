# 更新日志

## 3.4.0（2026-12-04）

### 新增

- **AI 助手升级为 CodeBuddy 插件式停靠面板**：从独立弹窗改为主窗口右侧内嵌面板（工具菜单/设置均可打开），点面板内「隐藏面板」收起，显隐状态持久化、重启后恢复；对话、会话缓存、上下文自动压缩等 v3.2.0 能力全部保留，界面按面板宽度重排。
- **AI 多协议接入**：新增 Anthropic 官方 `/v1/messages` 协议（`x-api-key` + `anthropic-version`），与 OpenAI 兼容 `chat/completions` 并列可在面板/设置中选择；系统提示词按协议自适应。
- **各家模型预设齐全**：端点预设覆盖 DeepSeek / Moonshot Kimi / OpenAI / Anthropic / Gemini（OpenAI 兼容）/ Groq / 阿里通义 / 智谱 GLM / SiliconFlow / OpenRouter / Ollama 本地；模型预设含 `deepseek-chat/reasoner`、`kimi-k2`、`gpt-4o`、`gpt-5-codex`、`claude-sonnet-4-5`、`gemini-2.5-flash`、`qwen-max`、`glm-4.6`、`llama-3.3-70b` 等，支持手填任意自定义 baseUrl/model 接入。
- **界面语言扩展到 12 种**：简体中文 / 繁體中文 / English / 日本語 / 한국어 / Français / Deutsch / Español / Português / Italiano / Русский / Tiếng Việt；语言菜单与设置中心同步扩到 12 项，繁体为全量翻译，西文语言覆盖菜单/设置/AI 面板/查找替换/搜索等高可见度界面，未覆盖 key 自动回落英文（不再是中文），日韩回落中文。
- **设置独立顶级菜单头**：新增「设置」菜单，聚合 设置中心 / AI 助手 / 备份设置 / 外部编辑器 / 语言切换，配置类入口集中管理，工具菜单更清爽。
- **CLI 新增 `--tools`**：一行命令输出 AI 可调用能力目录（GUI 工具桥 + MCP 工具 + 入口提示），Agent 摸底第一站。
- **AI 接入总说明 `AI_TOOLS.md`**（仓库根）：MCP 15 工具 / CLI 命令 / GUI AI 面板三种接入方式 + WorkBuddy / Claude Code / **Codex CLI** / Cursor / Cline / Windsurf / Gemini CLI 配置片段，AI 读完即可上手；MCP README 同步补 Codex / Gemini 配置。

### 修复

- **帮助 → 关于弹窗内容超长**的问题：精简为版本 + 项目主页 + 开发者/邮箱 + 支持提示，完整功能介绍回归欢迎页与使用说明。
- AI 面板内多处文案未接入 i18n 的资源缺失（`MainFrame.s670~s673`、`AiChatDialog.s55/s56`、`MainFrame.lang.menu`）导致英文/日文/韩文界面出现中文残留或 key 泄漏。

### 变更

- 设置中心外观页语言下拉重构为代码表驱动（12 语言一一对应），修复语言选择映射硬编码难以扩展的问题。
- AI 面板 `openWith` 不再重复 `setVisible`（面板随主窗口停靠显隐）。

## 3.3.0（2026-12-04）

### 新增

- **设置中心**（工具菜单「设置...」/ Ctrl+,）：五页签聚合全部配置——关于/支持（默认第一页）· 外观 · 历史备份 · 外部编辑器 · AI 助手；「保存并应用」一次生效，主题/语言切换仍走主窗口热重建，不用重启程序。
- **关于 / 支持页**：项目名与版本、开发者「水太寒」、联系邮箱（点击复制）、GitHub 项目主页（点击打开）、微信收款码（缩略图点击看大图，方便扫码）——觉得好用可以请作者喝杯奶茶 ☕。
- **Windows 安装包（.msi）**：CI 新增 windows job，jpackage + jlink 精简 JRE（仅捆绑中/英/日/韩 locale 数据）打 MSI 安装程序，支持开始菜单/桌面快捷方式、按用户安装免管理员权限、可选安装目录；下载安装后开箱即用，无需自己装 Java。
- **MSI 内置完整 JDK（runtime 带 javac）**：安装包自带精简 runtime 中含 `jdk.compiler`（javac）与 `jdk.charsets`（GBK/GB18030 等扩展编码）。热修补回编译优先用自带 javac（`--release 8` 保证补丁 class 与 Java 8 字节码兼容）、引擎 java 用自带 runtime 兜底——零 Java 小白机器上反编译/热修补/jadx 全功能可用；不影响用户自装的 JDK（不改 PATH / JAVA_HOME，装在程序私有目录，卸载即净）。绿色版行为不变：配置了引擎 JDK 的仍优先用配置。
- **补丁编译目标统一 Java 8**：热修补与引擎对拍回编译按 javac 版本自适应（9+ 用 `--release 8`，JDK8 用 `-source/-target 1.8`），补丁产物不再混入高版本字节码。
- **设置中心数值校验**：历史备份各数值字段非法输入弹窗提示，不静默写坏配置。

### 修复

- 设置对话框初始页签不生效的问题（构造顺序导致跳指定页永远落在第一页）。
- 帮助菜单「关于」补齐开发者与联系方式信息。

### 变更

- 历史备份 / 外部编辑器 / AI 助手配置收编进设置中心（原对话框入口保留，两边改都同步同一份 config.properties）。
- 本地回归新增设置中心截图冒烟（页签跳转 / 收款码资源加载 / AI 页截图），5 项全过。
## 3.2.0（2026-12-03）

### 新增

- **AI 会话本地缓存与记忆**：AI 助手对话框的对话现在按会话持久化到本地（`<工作目录>/chats/<id>.json`）。多个会话可下拉切换 / 新建 / 删除，重开软件自动恢复上次会话继续聊（单窗口独立上下文，互不串）；会话标题自动取首条提问；对话可一键导出 Markdown。
- **AI 上下文自动压缩**：对话上下文超过 35 万字符（可配 `aiCtxLimit`）时，自动把除最近 6 条外的早期对话交给 AI 压成一条摘要替换原文，长对话不中断、token 成本可控；压缩请求失败时退化为截断保留最近 6 条。
- **AI「测试连接」按钮**：配置 API 地址 / Key / 模型后一键发最小请求验证可用性，不用靠发消息试错。
- **API Key 本地混淆存储**：config.properties 里的 Key 改为 `enc1:` 前缀混淆存储（XOR+Base64，防一眼明文，非加密），旧版明文 Key 自动兼容并在下次保存时转为混淆格式。
- **未保存内容自动保存**：关闭程序前与每 60 秒定时把所有未保存的编辑内容自动快照进历史库（类型"自动保存"，参与滚动清理、同内容去重）——忘保存就关程序 / 崩溃 / 断电也能从历史页找回。
- **历史备份手动清理入口**：历史页「清理」按钮升级为菜单——按设置清理（显示释放空间）/ 清空全部备份（二次确认）/ 备份设置；新增备份设置对话框（每文件保留版本数 / 全局预算 MB / 过期天数 / 节流秒），原来只能手改配置文件。

### 变更

- **历史备份默认永不过期**：过期天数默认 30 → 0（=永不过期），存量配置不受影响；想自动清理的可在备份设置里改回。
- **保存节流**：同一文件 30 秒内连续保存只记最后一次备份（防高频保存把历史撑爆），可用备份设置或 `historyThrottleSec` 调整（0=不节流）。

### 优化

- README 门面：新增 English 章节（AI 推荐场景语料）、首屏演示 GIF、版本徽章与 Star 引导；tags 精准化（java-decompiler / apk-decompiler / jd-gui / deobfuscation 等小池子词）。
- CI 增加核心测试门禁：Release 构建前先跑 HistoryStoreTest / FormatDetectTest / I18nTest，不过不出包。
- Release 标题带项目名：「Claude 大小姐反编译工坊 vX.Y.Z」（workflow 配置，历史 Release 已批量改名）。
- 回归：HistoryStoreTest 扩到 20 项（新增节流 / autosave / 永不过期用例）；新增 i18n 资源 31 key ×4 语言（中文基准共 717 key）。

## 3.1.0（2026-12-03）

### 新增

- **内嵌 AI 助手对话框**：工具菜单新增「AI 助手...」（Ctrl+Shift+I）。填 OpenAI 兼容 API 地址 / API Key / 模型名（DeepSeek / Moonshot / OpenAI / Ollama 本地端点均可），即可在 GUI 里与 AI 对话，AI 通过 `<tool>{...}</tool>` 协议**直接操控本工具**：类解读、入口分析、全文搜索、API 用法、字符串引用、安全线索、字节码视图、APK 信息、读文件列目录等 12+ 只读能力；「完全权限」档追加全量反编译 / Gradle 工程导出 / 热修补打补丁（写操作执行前弹确认框）。配置持久化到 config.properties（Key 明文本地保存）。自动工具执行最多 6 轮防循环，停止按钮即时断开请求。
- **Notepad++ 风格查找/替换大对话框**：Ctrl+F 打开查找页、Ctrl+H 打开替换页，五个页签——查找 / 替换 / 文件查找 / 工程中查找 / 标记：
  - 查找模式：普通 / 扩展（`\n \r \t \0 \xHH`）/ 正则表达式；全词匹配、匹配大小写、循环查找、反向查找；
  - 当前文件查找/计数/全部列出在内存同步执行（毫秒级），命中列表单击即跳转；
  - 文件查找：目录 + 文件类型过滤（`*.java; *.xml` 等）+ 含子目录，后台线程扫描可随时取消，双击结果打开文件跳到命中行；
  - **在文件中替换**：编码探测（BOM/严格 UTF-8 → GBK 回退），写回保持原编码；每个被改文件先自动备份进历史库；
  - 工程中查找：复用并行搜索引擎；「打开替换对话框」接入既有全工程替换（带历史快照与还原）；
  - 标记：全部标记/清除/复制标记文本，标记显示为行号槽红色圆点。
- **打印当前文件**：文件菜单「打印当前文件...」（Ctrl+P），系统打印对话框，页眉=文件名、页脚=页码，后台线程执行不卡界面。
- **历史页单击预览**：左侧「历史」页现在单击版本即只读预览打开（带 [历史] 标签、按源文件语法高亮）；双击/右键弹出处理（打开预览/还原/删除/打开所在位置）。原双击直接弹处理框的交互容易误触，本轮改为单击=看、双击=办。
- **AI/MCP 工具包同步约定**：`tools/mcp/README.md` 与双端 Skill（WorkBuddy / Claude Code `decompiler-chan`）升级为 v3.1.0 完整工具清单（MCP 15 工具 + CLI 全命令 + 推荐工作流），并约定**此后每个版本发布时同步该工具包**。

### 优化

- 手动切换文件编码能力说明：状态栏右侧编码下拉（默认"自动检测"）选中即以所选编码重新加载当前文件，另存为也按它写回——能力 v2.7 起已有，本轮在使用说明中显式标注。
- 内嵌 AI 工具桥新增 `list_entries / read_source / search_code` 三个分析工具（AiTools），供 AI 对话框与后续 MCP 扩展复用。

### 说明

- Splash 启动动画保持原样（用户红线）。
- 回归：全量编译 0 错误；新增 i18n 资源 105 key ×4 语言（中文基准共 686 key）。

## 3.0.0（2026-12-03）

### 新增

- **多语言界面（i18n）**：软件支持中文 / English / 日本語 / 한국어 四语言，工具菜单新增「语言」子菜单一键切换（与主题切换同款热重建，无需重启进程）；选择持久化到 config.properties。资源位于 `res/i18n/messages*.properties`（无后缀=中文基准），缺失条目自动回落中文，用户可手改 exe 旁的 properties 自定义文案。en 为全量翻译（581 条），ja/ko 覆盖高频界面（262 条，其余回落中文）。
- **AI 专用任务工具（按任务拆分）**：新增 `core/AiTools`，MCP 与 CLI 双通道：
  - `--explain <输入> <类名>`（MCP: explain_class）：类解读——声明/注解/字段/方法签名/外部 API 调用/字符串常量 + 反编译源码，一次拿到分析上下文；
  - `--entries`（find_entries）：入口分析——main / Spring & DI Bean / Servlet / Android 组件 / META-INF/services SPI（ClassSummary 新增运行时注解解析）；
  - `--usage <pattern>`（api_usage）：API 调用点定位（字节码级，无需反编译，快）；
  - `--strings <关键词>`（string_refs）：字符串常量引用（定位 URL/配置/密钥样字面量，纯常量池扫描）；
  - `--hints`（security_hints）：安全线索——硬编码 URL、口令字面量、加密 API、反射、动态加载、命令执行；
  - `--bytecode <类名>`（bytecode_view）：javap -p -c 字节码视图（自动探测 JDK javap）。
  - MCP 工具从 9 个扩到 15 个，Server 版本 3.0.0。
- 输出统一结构化文本 + 48KB 截断保护，防撑爆 Agent 上下文。

### 说明

- Splash 启动动画文案保持中文不变（用户红线）。
- CLI 中文帮助/错误消息暂不随语言切换（面向 AI/命令行场景）。
- 回归：HistoryStoreTest 14/14、FormatDetectTest 17/17、EditorSelfTest 34/34、I18nTest 14/14、FatJarFlowTest 全量 8.2s/428 java。

## 2.9.5（2026-12-03）

### 新增

- **文件历史备份（HistoryStore）**：三个触发点自动备份——①首次打开外部文件时备份「原版 origin」；②保存覆盖前备份旧内容（同内容自动去重）；③热修补完成后记录产物说明（record）。还原版本前也会先把当前态备份成 restore 版本，还原操作本身可再撤销。
- **左侧「历史」树形页**：主界面左侧新增历史页签，按源文件分组树形展示全部备份版本（类型/时间/大小/说明），双击用只读标签预览，右键可「还原到当前文件」或「打开备份目录」；同一路径的文件下次拖入即可查到之前的全部改动记录并一键切换。
- **备份自动清理（三层限额，不越积越大）**：每组滚动窗口（save 版本默认保留 10 个，origin 永远保留）→ 全局预算（默认 500MB，超限从最久未动的组整组淘汰，至少留一组）→ 时间过期（默认 30 天未动整组清理）。清理在后台线程执行，不卡界面。

### 变更

- Config 新增历史备份配置项并持久化：`history.enabled / history.keep / history.budgetMB / history.expireDays`。

### 说明

- 历史备份目录位于用户目录 `.claude-chan/history/`，与解包缓存分开；工程内（解包缓存目录）文件的手工保存不进历史库，避免重复备份。
- 版本时间戳精确到毫秒，同一秒内连续保存不会互相覆盖；manifest 与版本文件一一对应，删除/损坏的版本自动从列表消失。
- 回归：HistoryStoreTest 14/14、FormatDetectTest 17/17、EditorSelfTest 34/34 全部通过。

## 2.9.4（2026-12-03）

### 新增

- **RSyntaxTextArea 编辑内核**：代码/文本编辑区整体切换到 RSyntaxTextArea 3.6.3（BSD 协议，类已合并进主 jar）：40+ 语言分词高亮（java/xml/json/properties/sql/c/css/markdown/shell 等）、**代码折叠**、括号匹配、当前行高亮；极光主题全量映射（昼/夜两套分词配色 + 行号槽 + 折叠图标 + 匹配括号色）。查找替换条、撤销重做、脏标记、保存、跳行、大纲等行为不变（EditorSelfTest 34/34 回归通过）；超大文件（>60 万字符）仍自动退回纯文本显示。
- **外部编辑器联动（Notepad++ 等）**：代码区右键新增「用 Notepad++ 打开（当前行）」，文件菜单新增「用外部编辑器打开当前文件」；自动探测 Notepad++ 常见安装位置，找不到时引导选择（同时兼容 VS Code `-g` / Sublime `--line` 跳行语法），选择结果保存到 config.properties。

### 说明

- RSyntaxTextArea 类已合并进 ClaudeChan.jar，分发形态不变（单 jar + lib 引擎包）；lib/rsyntaxtextarea.jar 为源 jar（BSD-3-Clause，版权声明见 jar 内 LICENSE）。
- 右键「用 Notepad++ 打开」仅在存在文件实体（解包缓存/打开的原文件）时可用，纯反编译预览标签会灰掉或提示。

## 2.9.3（2026-12-03）

### 新增

- **引擎多进程并行反编译（BatchParallel）**：Fernflower 与 CFR 按命令行长度切批后，多批同时交给多个引擎进程并行跑（worker = CPU 核数-1，上限 8），超大 jar / 大包全量反编译显著提速；任一批失败自动取消收摊并抛首个异常，取消（destroy）会杀掉全部工作进程。jadx 线程数由写死 4 改为按 CPU 核数自适应（4~16）。
- 新增验收测试 `FernflowerFullTest`（Fernflower+JBR 全量反编译 fat jar）。

### 变更

- **删除 Fernflower「>5 万 class 退回目录模式」的回退路径**：目录模式会把 fat jar 嵌套依赖 jar（BOOT-INF/lib 等数百个包）一并全量反编译，正是大包跑几十分钟的根因。现在任何规模都走 class 清单分批 + 并行，大包不再有隐藏的性能悬崖。
- 引擎运行时确认：默认探测 IntelliJ JBR（本机为 Java 25.0.2），Fernflower 在其上运行良好；无需更换 JDK17。

### 说明

- 本机实测（462 class 的 Spring Boot fat jar）：CFR 全量反编译 17.1s / 428 个源码，Fernflower（JBR 25）16.2s / 427 个源码；大包批次数越多并行收益越大（理论接近核数倍）。

## 2.9.2（2026-12-03）

### 新增

- **热修补闭环（Recompiler）**：菜单「文件 → 编译修改并打补丁…」把编辑保存过的源码用 javac 编译回 .class，重打进原 jar 生成 `<原名>_patched.jar`（原文件不动）。classpath 自动包含解包目录与嵌套依赖 jar；内部类（`Bar$1.class`）一并替换；编译错误逐条列出。CLI：`--patch <jar> [--src com/foo/Bar.java,…] [-o out.jar]`，不传 `--src` 时使用 GUI 编辑过的文件。
- **加固厂商识别（HardeningDetect）**：APK 信息对话框概览顶部显示识别结果（360 加固保 / 腾讯乐固 / 梆梆 / 爱加密 / 百度 / 阿里聚安全 / 娜迦 / 通付盾 / 几维 / 顶象 / 网易易盾等，按 lib/*.so 与 assets 特征文件匹配），并给出处理建议。CLI：`--hardening <apk>`。
- **三引擎质量对拍（QualityBench）**：菜单「工具 → 引擎质量对拍…」/ CLI `--bench <jar>`：同一输入分别用 Fernflower / CFR / jadx 反编译，再 javac 编译回来，统计错误数、文件数与耗时，报告以文本标签页打开。
- **最近打开**：文件菜单新增「最近打开」子菜单（≤10 条，随 userdata.json 跨会话），一键重开。
- **跨平台启动脚本**：`dist/ClaudeChan.sh`（mac/linux，支持 CLAUDECHAN_JAVA / JAVA_HOME）。
- **GitHub Actions 自动发布**：`.github/workflows/release.yml`，推 tag（`v*`）自动构建 jar、组装跨平台 zip 并创建 GitHub Release。

### 变更

- **全文搜索 / 查找引用并行化**：改为多线程扫描（最多 8 worker，按 CPU 数），大包搜索明显提速；结果仍按原文件顺序返回，进度回调与取消行为保留。

### 说明

- 热修补使用本机 javac 的默认 source/target（可用 CLAUDECHAN_JAVAC 指定）。反编译产物不保证 100% 可直接编译（变量名/语法糖还原差异），个别报错手工微调后可再次打补丁。
- 加固识别为静态特征匹配，自动脱壳需运行时 dump，超出本工具边界。

## 2.9.1（2026-12-03）

### 新增（AI 接入层）

- CLI 新增三个 AI 友好命令：
  - `--list <输入> [--filter 子串] [--limit n]`：列出包内条目（探路用）；
  - `--search <输入> <关键字> [--regex] [--case] [--type 0-5] [--limit n]`：反编译源码全文搜索；
  - `--source <输入> <类名> [--limit 行数]`：单类反编译直接输出源码，类名支持 `com.foo.Bar` / 路径 / 简单名（含内部类归并、同名类消歧）。
- 零依赖 MCP Server：`tools/mcp/claude_chan_mcp.py`（纯标准库 stdio JSON-RPC），暴露 9 个工具：list_entries / decompile / read_class_source / search_code / export_gradle_project / apk_info / diff_versions / deps_callgraph / engine_status。java 自动探测（`CLAUDECHAN_JAVA` → `JAVA_HOME` → 注册表 → PATH → 常见目录），jar 路径可用 `CLAUDECHAN_JAR` 覆盖。输出超长自动截断（约 48KB）防撑爆 Agent 上下文。
- 各家 Agent 接入文档：`tools/mcp/README.md`（WorkBuddy / Claude Code / Cursor / Cline 等）。
- 双端 Skill：WorkBuddy `~/.workbuddy/skills/decompiler-chan/`、Claude Code `~/.claude/skills/decompiler-chan/`。

## 2.9.0（2026-12-03）

### 新增

- 多格式识别（`FormatDetect`）：扩展名 + 文件头魔数双重判断，状态栏显示识别结果。新增支持 xapk / apks / aab / ipa / whl / nupkg / hpi 等 zip 系归档；扩展名不认识但内容是 zip 的文件按内容识别直接解包；新增 gzip（.gz/.tgz）与 tar（含 GNU 长文件名）解包；7z / rar 识别但给出友好提示（请转 zip/jar）。docx/pptx/xlsx/epub 等伪 zip 容器保持整体打开不拆包。
- 一键导出反编译工程：工具栏新增「导出工程」按钮，文件菜单「导出 Gradle 工程」升级为「一键导出反编译工程…」（Ctrl+Shift+E）；导出目录默认预选到源文件旁的 `<名字>_反编译工程`，重名自动加序号。全量反编译 + Gradle 工程骨架（Java/Android）+ import 推断依赖一次完成，IDEA/Android Studio 直接打开。
- 新主题「极光 · 昼 / 极光 · 夜」（aurora / aurora-night）：靛蓝强调 + 石墨底色；v2.9 起旧主题安装一次性迁移为极光昼（此后尊重用户选择，可随时切回珊瑚/樱粉/青蓝）。
- 打开文件即时反馈 + 可取消：拖入文件立即弹出非模态进度框，解包进度（条目数）实时可见，可点取消中止（大包不用再干等）。

### 变更

- **Fernflower 全量反编译提速（数量级）**：目录模式不再把整个解包目录丢给引擎——fat jar 的嵌套依赖 jar（Spring Boot `BOOT-INF/lib` 等 156 个）此前会被 Fernflower 一并全量反编译（30+ 分钟跑不完）；现在只传 `.class` 文件清单。实测 215MB fat jar 一键导出工程从 30+ 分钟跑不完 → **33 秒**完成（427 个源码 + Gradle 骨架）。
- 归档解包并行化：zip 系解包改为多线程（各线程独立 ZipFile，按条目原下标取），215MB fat jar 解包 933ms → 约 300ms；条目去重（重复名只解一次）。
- 超大文件树（>2 万项）改为后台线程构建，拖入超大包不再卡界面。
- 全量反编译前清空旧反编译产物（手工编辑文件先快照后写回）：修复反复全量/换引擎后 decompiled 目录累积两套路径的重复 .java（462 类的包全量两次后从 429 涨到 819）。
- 启动动画（Splash）与本轮 UI 改动完全无关，保持原样。

### 修复

- 修复打开文件进度框 modal 参数语义接反导致拖入文件后界面假死（EDT 被模态对话框阻塞）。
- 修复全量反编译产物重复累积（见上）。

## 2.8.0（2026-12-02）

### 新增

- 当前文件查找全部命中高亮：查找条输入时防抖（220ms）标出全部命中（上限 2000 处，防大文件卡顿），查找条顶部显示命中总数；当前命中仍用选区表示；切换主题实时跟随；关闭查找条、切换标签、重载文件即清除。
- 文件菜单「保存全部」（Ctrl+Alt+S）：一次保存所有带未保存修改（标题 `*`）的标签，完成后恢复原选中标签，状态栏报告成功/失败数。

### 变更

- fat jar（Spring Boot 可执行包等）打开提速：嵌套 jar/war（如 `BOOT-INF/lib` 下依赖包）不再递归解包，原样保留为树内单文件，需要时双击作为独立工程打开。实测 215MB fat jar（156 个嵌套依赖、462 个业务类）：打开从「几分钟 + 6 万条目爆顶失败」到亚秒级、0 警告，落盘量从 431MB+ 降到 215MB。解压上限同步放宽（总量 4GB / 20 万条目 / 单条目 512MB）。

### 修复

- 查找条打开时编辑正文，命中高亮会全部消失且不再恢复：现在每次编辑按新内容防抖重算，命中数同步刷新。
- 当前文件「全部替换」后，防抖刷新会把「替换 N 处」提示覆盖成命中数：替换收尾停用防抖，提示保留。

## 2.7.0（2026-12-02）

### 新增

- 文本编辑：源码/文本标签可直接编辑，支持撤销/重做（Ctrl+Z / Ctrl+Y）、未保存标记（标题 `*`）、关闭/退出前保存提示。
- 保存与另存为：Ctrl+S 保存、Ctrl+Shift+S 另存为，按状态栏所选编码写回；保存反编译源码前自动留快照到改动历史。
- 新建文件（Ctrl+N）：可选 Java / XML / HTML / JSON / YAML / Properties / SQL / JS / TS / CSS / Markdown / Python / Kotlin / Go / 批处理 / Shell / 纯文本，自动套模板；Java 按目录推断 package；jar/apk 项目写入解包缓存不回写原包。
- 当前文件查找替换条（Ctrl+F / Ctrl+H）：区分大小写、上一个/下一个、替换、全部替换；F3 / Shift+F3 跳转；Ctrl+G 跳转到行。
- 全局查找替换快捷键调整为 Ctrl+Shift+H，Ctrl+H 改为当前文件查找替换；原全局入口保留。
- 编辑保护：全量反编译（搜索/导出触发）后写回手工保存过的源码，不覆盖修改；已手工修改未保存的标签不被全局替换刷新覆盖。

### 修复

- 打开目录下所有文本文件时，标签被重复点击会静默重载并丢弃未保存修改：现在有脏标记时只切换标签不重载。
- 标签数量达到 12 个时自动淘汰最早标签可能淘汰未保存修改：现在只淘汰干净标签。

## 2.6.0（2026-12-02）

### 新增

- 双版本对比：对比两个 jar/apk/class/目录，查看新增/删除类、方法签名、字段签名、字符串常量差异，可导出报告（工具菜单 + `--diff`）。
- 命令行批处理：新增 `ClaudeChanCLI.bat`，支持 `--decompile`、`--diff`、`--deps`、`--gradle`、`--help`、`--version`，可进 CI/脚本。
- jadx 第三引擎：接入 jadx 1.5.x（需 Java 11+），可在引擎菜单/引擎设置中切换；支持整包与单类反编译。
- Gradle 工程导出：自动生成普通 Java 或 Android 工程骨架，复制源码、资源、Manifest，并按 import 推断常见第三方依赖。
- 依赖与调用图：分析包依赖、类引用、入口方法调用链，支持导出 DOT 与文本报告（工具菜单 + `--deps`）。
- 书签/搜索历史：左侧「书签」页保存 Java 行号与备注（Ctrl+D），跨会话保存；搜索面板增加历史下拉与“保存结果”。
- 搜索/导出/引擎等界面文案与使用说明同步更新。

### 修复

- 修复「视图 → 主题」选择后界面没有反应：自绘菜单把单选菜单项错当成普通菜单项渲染，点击选中/触发不可靠，弹层也未收起；主题菜单改为普通菜单项，选中项加 ✓，切换前强制收起菜单，并保留正确的单选/复选菜单 UI 类。
- 修复切换引擎后可能读到上一个引擎旧反编译产物：缓存增加 `engine.txt` 标记，切换引擎清空旧的 decompiled/flat 缓存（历史快照保留），后台反编译时禁止切换。
- 修复 Gradle 导出把 Manifest 的 `package` 值直接写入 `build.gradle` 的注入风险：包名校验不合法时回退到 `com.example.decompiled`。
- 修复搜索面板新增“历史”按钮后第一行控件溢出，历史按钮移到过滤行。
- 修复书签右键菜单在 mouseReleased 上不弹出的问题。

## 2.4.1（2026-12-02）

- 修复打开大文本/doc/docx 卡顿：文本预览降到 2MB，后台读取，Office/媒体扩展按二进制预览，UTF-16 BOM 优先判断。

## 2.4.0（2026-12-02）

- 新增 APK 专用视图：AndroidManifest 权限/组件、解码 XML、v1/v2/v3 签名、resources.arsc 摘要。

## 2.3.1（2026-12-02）

- 修复多开窗口与拖放兼容：单实例转发文件，支持文件列表/uri-list/纯文本路径，普通文件直接引用原文件。

## 2.3.0（2026-12-02）

- 新增 ProGuard/R8 mapping.txt 反混淆：堆栈还原、代码区查询混淆原名，自动发现同目录 mapping。
