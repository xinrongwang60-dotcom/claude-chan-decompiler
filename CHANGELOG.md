# 更新日志

## 3.20.0 包内文件直接看：class 单条反编译 + 配置文件语法高亮（wxr 2026-12-10）

用户截图三点反馈：
1. 「jar 包或者 war 包里没法看」——点包内 `Constants.class` 只显示
   「二进制条目，要看反编译源码请点顶部『作为工程打开』」；
2. 「配置文件没有高亮」——`application.yml` / `logback.xml` 一片黑字；
3. 「反编译的 class 文件也要高亮，正常的别的 war 包和 apk 也是」。

### 包内 .class 直接反编译
- 新增 `POST /api/archive/decompile`（body: `path` / `chain` / `entry`），
  返回 `{ok, source, engine, name, size}`。
- 实现要点：**不走 `Project.open(裸.class)`**。Project 的 `ensureDecompiled()` 用工程相对路径
  （`com/foo/Bar.class`）找类，而包内提取出来的是裸 `Bar.class`，必然报
  「找不到 class 文件」。改成把这一个文件直接喂给当前引擎的 `decompileFiles()`，
  从产出里挑同名 `.java`，读完立刻清临时目录。
- `chain` 继续逐级下钻，所以 **jar / war / apk 里的嵌套 jar 内的 class 同样能看**。
- 实测：把 `Config.class` 打成最小 jar 调接口 → CFR 产出 25,205 字符 Java 源码。

### 包内文本高亮
- 新增只读 `CodePreview.vue`（Monaco，不带编辑/保存链路，不碰 `store.activeTab`）。
- ArchiveViewer 里 `<pre>` 换成 `CodePreview`；`previewLang.ts` 按扩展名定语言
  （yml/yaml→yaml、xml/xsd/pom→xml、properties/MANIFEST.MF→ini、java→java…），
  猜不出来再退回内容嗅探。反编译源码固定 `java`。
- 高亮跟随主题（light / dark / aurora）。

### 回归
- 后端新增 `ArchiveDecompileTest`（8 项），已接入 `tools/run_ci_tests.py` → **21 个测试全过**；
  前端 126 → **130 项**；vue-tsc 0 error；ESLint 0 error；Prettier 通过。

## 3.19.2 顶栏彩色文字按钮 + 菜单常用操作全部外提（wxr 2026-12-10）

v3.19.1 把 4 个操作从「文件」菜单提出来了，但做成了四个灰色小圆圈——用户一句话点破：
「只是图标不明显啊，大一点、装饰一下、带文字、带点击动效和动态效果、上个色」。
紧接着又指着菜单条说「这里面的某些常用操作都要单独放出来」。

### 顶栏按钮重做
9 个常用操作全部做成**彩色圆角文字按钮**（图标 + 文字，30px 高，图标放大到 16px）：

| 来源 | 按钮 | 配色 |
|---|---|---|
| 文件 / 工具菜单 | 打开、保存、查找、反编译、打补丁 | 蓝 / 青 / 紫 / 橙 / 玫红 |
| 原顶栏快捷组 | 复制、定位、导出、打印 | 蓝 / 琥珀 / 绿 / 紫 |

**动效**：悬浮上浮 1px + 彩色投影 + 图标放大微转 + 高光掠过；按下回弹压扁；
点击在落点生成涟漪（`useRipple.ts` + 全局 `.cc-ripple`），620ms 自动移除。
无文件 / 无工程时按钮置灰但保留颜色，不是一片死灰。

**实测**：用 Electron 45 真窗口跑过——
启用态 9 个按钮颜色各异、文字清晰；涟漪节点确实生成（`ripple elements: 1`）；
1280px 窗口下 `barScroll === barClient === 1266`，品牌、菜单、按钮都不换行不裁切。
窄屏（<1140px）先收文字只留彩色图标，<980px 整组收起。

### 一个坑
`.cc-qa--open/.../--patch` 五个配色类写在 `.cc-qa` 基础规则**之前**，
同为单类选择器、后者覆盖前者 → 新组五个按钮全变蓝。
配色类必须放在 `.cc-qa` 之后（已在源码注释标明）。

### 回归
- 前端 126 项单测；vue-tsc 0 error；ESLint 0 error；Prettier 通过；自检 79 项全绿。

## 3.19.1 常用操作提到顶栏 + 打印预览修复（wxr 2026-12-10）

### 打印中心：一打开就红字「打印预览失败：An object could not be cloned.」
从 v3.11.0 上线起就一直是坏的，只是没人往这个按钮上点过。

- **根因**：`config` 是 `ref()` 包出来的 **reactive Proxy**，而 Electron 的
  `ipcRenderer.invoke` 走**结构化克隆**——结构化克隆不认 Proxy，直接抛
  `DataCloneError: An object could not be cloned.`。异常发生在渲染进程发出
  IPC 之前，所以主进程那边的 `print.cjs` 连日志都没有，看着像「后端没反应」。
- **修法**：新增 `plainPrintConfig()`（`utils/printContent.ts`），送 IPC 前先
  JSON 序列化摊平成普通对象。预览、打印、导出 PDF 四条链路全部改用它。
- 新增 `utils/printContent.test.ts` 8 条用例，其中一条直接把约束钉死：
  `structuredClone(reactive({...}))` 必须抛错、`structuredClone(plainPrintConfig(...))` 必须通过。

### 4 个常用操作从「文件」菜单提到顶栏
用户反馈「这几个操作应该放在外面」——每打印一次都要先点「文件」再找菜单项，太绕。

顶栏右侧新增快捷组（图标按钮 + 悬浮提示，无文件/无工程时自动置灰）：

| 按钮 | 动作 | 快捷键 |
|---|---|---|
| 📋 | 复制完整路径 | — |
| 📂 | 打开文件所在位置 | — |
| ⬇ | 导出 Gradle 工程 | — |
| 🖨 | 打印 / 打印预览 | `Ctrl+P` |

「文件」菜单里对应的 4 项已移除（避免两处重复），快捷键与右键菜单不受影响。
窄屏（< 1080px）自动收起快捷组，保证菜单条不换行。

### 顺手修掉：审计按钮一直是个空白圆
`App.vue` 模板里写的是 `<el-icon><warning /></el-icon>`，但 `Warning` **从没在
`main.ts` 的 ICONS 表里注册过**。Vue 找不到组件不报错、不崩溃，只渲染成空白——
顶栏那个圆圈看着像「按钮没做完」，实际已经上线好几个版本。
同批还发现 `SecurityAudit.vue` 的 `<document-copy />` 也没注册。

- 补注册 `Warning` 与 `DocumentCopy`。
- 新增 `src/icons.test.ts` 4 条门禁：扫描所有 `.vue` 模板里的 `<el-icon><xxx /></el-icon>`，
  逐个比对 `main.ts` 的注册表，**模板 ⊂ 注册表**，这类静默失效以后进不来。

### 回归
- 前端单测 114 → **126 项**（打印 8 + 图标 4）；vue-tsc 0 error；ESLint 0 error（7 个历史 warning）；Prettier 通过。

## 3.19.0 包内编辑能力打通 CLI / AI 工具 / MCP（wxr 2026-12-10）

v3.18.0 把「包内条目可编辑回写」做进了图形界面，但**只有界面能用**：
CLI 没有对应命令，AI 面板调不到，MCP 更是完全不知道有这回事。
这一版把同一条能力铺到三个入口，让 Agent 也能改包。

### 新增 5 个工具（CLI / AI 面板 / MCP 同名同义）
| 工具 | 作用 |
|---|---|
| `archive_list` | 列归档内条目（31 种格式，可下钻嵌套包） |
| `archive_read` | 读包内文本条目（UTF-8 / BOM / GBK 自动识别） |
| `archive_write` | **原地回写**包内文本条目 |
| `archive_export` | 导出包内任意条目（含二进制）到磁盘 |
| `archive_formats` | 归档格式能力清单（31 种可读 + 10 种需先转换） |

- **CLI**：`--archive-list` / `--archive-read` / `--archive-write` / `--archive-export` / `--archive-formats`，
  定位串沿用界面里的 `包!内层.jar!条目` 写法，三端语义完全一致。
- **AI 面板**：工具名进 `AI_TOOL_NAMES`，AI 可以直接「读配置 → 改 → 写回」，不用人肉搬运。
- **MCP**：`tools/mcp/claude_chan_mcp.py` 从 20 个工具扩到 **25 个**，
  Claude Code / Codex / Cursor / WorkBuddy 等客户端现在能直接改包内文件。
- 回写的三条硬约束原样保留：**只重写目标条目**（其余逐条原样拷贝）、
  **tmp + 原子替换**（失败不留半个包）、**二进制拒绝**（class/图片走 `archive_export`）。
  嵌套包明确拒绝回写并给出可执行提示，不做半吊子写入。

### 验证
- 自检新增 5 条 CLI 闭环用例：写 → 读回新内容 → 条目集合不变且 class 字节完好 →
  二进制被拒（退出码 2）→ 导出成功。**CLI 是 MCP 与 AI 的共同底座，这条链路钉住，三端一起稳。**
- 实测 MCP stdio 协议：`tools/list` 返回 25 个工具，`archive_write` 真写进了 jar（读回确认）。
- 自检 71 → **76 项全绿**。

## 3.18.2 门禁真正落地：CI 跑起来了，空 catch 有了交代（wxr 2026-12-10）

这一版没有新功能，全部用来把「说了但没做到」的部分补齐。

### CI 门禁此前是半空的（最重要）
- **前端 ESLint / Prettier / Vitest 三项配置齐全，但 CI 从没跑过**——
  workflow 里只做了 `typecheck + build`。等于写了测试没人执行，坏代码照样发版。
  现在 `Frontend gate` 一条命令串起 lint → format:check → test → typecheck → build。
- **6 个核心类测试没进 CI**：`GradleExporter / ApkInfo / ArscDecoder / AxmlDecoder /
  MappingFile / MediaTypes` 只在本地 `selfcheck` 里跑，CI 的测试清单是手写的，
  加测试时忘了同步。现在 CI 直接调用 `tools/run_ci_tests.py`，
  **本地与 CI 共用同一份清单**，不会再漂。
- `tools/run_ci_tests.py` 之前写死了 Windows 路径与 `;` 类路径分隔符，Linux 上根本跑不起来；
  改为按脚本位置推导根目录、`JAVA_HOME` 优先 `PATH` 兜底、`os.pathsep` 拼类路径。

### 48 处空 catch 全部给了交代
- `catch (X ignored) {}` 这种写法本身不算错，但**读者无法判断是「故意忽略」还是「忘了处理」**。
  逐个按上下文补上理由，例如：
  - 关流失败 → `关闭失败无需处理`
  - 可选 XML 属性 → `属性不支持时保持默认值`
  - 图表数据解析 → `图表数据解析失败就跳过该图表，不影响其余内容`
  - 配置落盘 → `配置落盘失败不阻断主流程`
  - 版本保险库 → `版本保险库失败不阻断操作`
- 现在仓库里**没有任何一处空 catch**。

### 关于「System.out 收敛」的核对结果
- 目前 `src/` 下共 92 处 `System.out`：`Cli.java` 81 处 + `Main.java` 9 处 + `Log.java` 2 处。
- 前两者是 **CLI 的输出契约**（JSON / 文本结果），不是散落的调试打印；`Log.java` 是日志出口本身。
- **业务类里 0 处**。`Log` 已提供 `error/warn/info/debug/probe` 五档 + 时间戳 + 异常栈，
  在 `HistoryStore` / `Project` / `MainFrame` / `FileRoutes` 共 21 个调用点使用，`--verbose` 可开 DEBUG。

## 3.18.1 左侧文件树右键菜单（wxr 2026-12-10）

补上上一版遗留的断层：包内条目已经能编辑回写了，但**想关掉它还得回到标签条上找同一个文件**。
现在左侧文件树里右键任何节点，都是同一套动作。

### 树节点右键菜单（新增）
- **复制完整路径 / 打开文件所在位置 / 关闭 / 关闭其他 / 关闭左侧 / 关闭右侧 / 全部关闭**，
  与标签右键完全一致——不管点的是工程内文件、压缩包内条目、还是多工程工作区的根。
- 压缩包内条目复制的是 `包路径!条目路径`（用户要的就是这个），
  但「在文件夹中显示」只把外层压缩包交给系统——带 `!` 的串传给资源管理器必然定位失败，
  这两条路径刻意分开算。
- 节点没有对应标签时（比如树里一个从没打开过的文件），关闭类动作自动置灰，
  不会「右键 A 却把 B 的标签关了」。
- 菜单跟着视口走：贴右下角时自动内收，Esc / 点击空白 / 窗口缩放都会关掉。

### 顺手修掉的一个真 bug
- **独立打开的文件与工程内文件匹配不上**：树里的相对路径一律是 `/`，
  而独立打开文件的 `sourcePath` 是系统原生路径（Windows 下是 `\`），
  直接字符串比较会把 `D:\proj\c/C.java` 和 `D:\proj\c\C.java` 当成两个文件。
  已统一归一化分隔符后再比较。

### 回归
- 前端 **114 项单测 0 失败**（新增 19 项：压缩包 `包!条目` 拆分、定位路径不带 `!`、
  绝对路径不重复拼接、`doc:` 前缀兼容、压缩包条目归当前标签、工作区根按 sourcePath 匹配、
  匹配不到返回空串、关闭动作的索引边界）。
- 类型检查 0 error，ESLint 0 error（7 个历史 warning 保留），Prettier 通过。

## 3.18.0 包内文件可编辑回写 + 归档格式全覆盖（wxr 2026-12-10）

这一轮解决的是一个一直很别扭的断点：**能看不能改**。
打开一个 jar，看到 `META-INF/MANIFEST.MF` 或 `application.properties` 里有个错字，
以前只能「解压 → 改 → 重新打包 → 重新打开」，四步做完思路早断了。

### 包内条目可编辑、保存即回写（核心新增）
- 压缩包浏览模式下，文本条目点「打开到编辑器」即可直接改；**Ctrl+S 保存会原地写回包内**，
  不再是「只读预览」。
- 回写实现（`ArchiveBrowser.writeText`）遵守三条硬约束：
  - **只重写目标条目**，其余条目逐条原样拷贝（保留条目名、时间戳、注释、目录条目），jar 结构不会被搅乱；
  - **先写 `xxx.ccwrite.tmp`，全部成功才替换原文件**，中途失败不会留下半个包；
  - 写前自动把原包落一份进版本保险库（幂等），改坏了能一键回滚。
- 保存后立即同步三处显示：编辑器内容、左侧树条目大小、压缩包预览正文——不会出现「明明存了但大小还是旧的」。
- 二进制条目（class / 图片 / dll）不硬改，改为「导出到磁盘」交给外部工具，改完再打回来。
- 压缩包顶部新增「作为工程打开」：从「看资源」一键切到「反编译 / 改代码 / 回写补丁」，
  不用关标签再去菜单里重新打开同一个包。

### 反编译源码一键回写补丁包
- 工具菜单新增「回写补丁包」：把改过的 `.java` 用 javac 编译回 `.class`，重打成 `<原名>_patched.jar`。
- 此前这条能力只在 CLI、Swing 界面和 AI 工具里存在，Vue 界面拿不到——
  用户在界面上改完源码就断了，看不到任何「把它变成一个能跑的包」的入口。现在补上了。
- 刻意**不就地覆盖原包**：原包永远是干净的对照物，出问题能立刻退回。

### 归档格式全覆盖（含冷门格式）
- 归档扩展名清单收成**唯一一份**（`FormatDetect.ZIP_EXTS`），识别、解包、工作区图标三处共用，
  不再各写一份、加个格式要改三个地方。
- 新增 **jmod / crx** 的私有头处理：这两种容器在真正的 zip 前面有 4 字节魔数 / Cr24 头，
  直接交给 `ZipFile` 会读不出来。现在按偏移剥头读取，**回写时把私有头原样写回**，包不会废掉。
- 新增冷门格式：`aab` / `apks` / `xapk` / `apkm` / `apkx` / `vsix` / `xpi` / `cbz` / `nupkg` / `whl` /
  `egg` / `hpi` / `jpi` / `kar` / `sar` / `har` / `ipa` / `lpk` / `orx` / `zipx`（累计 **31 种**归档）。
- 7z / rar / bz2 / xz / zst / cab / iso 明确识别并给出**可执行提示**（"请先用 7-Zip 转成 .zip"），
  而不是当成"未知文件"糊弄过去。

### 顺手修掉的三个真 bug
1. **APK 从来没反编译过 dex**：`ArchiveOpener.open` 里 `archive` 分支排在 `dexLike` 之前，
   而 APK 同时满足两者，于是永远只解出资源就返回——"支持 APK" 一直是残缺的。
   现在顺序改为 `dex 家族 → gzip/tar → zip 家族 → class → 原样拷贝`。
2. **压缩包句柄泄漏**：`readText` / `extract` 在「找不到条目」「条目过大」提前抛错时没有关闭 `ZipFile`，
   读一次不存在的条目就会把包锁住，后续回写全部失败。已改为 `try/finally` 全覆盖。
3. **jmod 打不开**：`FormatDetect` 认它是归档、`ArchiveBrowser` 也认，但没有偏移处理，
   `ZipFile` 直接抛异常。同一个格式在两处清单里各写一遍，是这类不一致的根源——已合并为单一清单。

### 门禁适配
- `App.vue` 与 `ApiRoutes.java` 拆分后，自检里 12 项"某文件必须包含某字符串"的门禁全红了。
  根因不是功能丢了，而是门禁写死了文件路径。新增 `read_union()`：对已拆分的入口返回
  「入口 + 同组全部源文件」的聚合内容，门禁回到判断"能力是否还在"。

### 回归
- 后端 **20 个测试 / 183 条断言 0 失败**（新增包内回写 19 条：只改目标条目、条目集合不变、
  GBK 编码、失败不留 tmp、二进制拒绝、嵌套包拒绝、jmod 私有头保留、23 种冷门格式识别）。
- 前端 **95 项单测 0 失败**（新增 6 条：回写走 archiveWrite 而非工程写盘、成功后清脏并同步大小、
  广播 `cc-archive-changed`、失败保持脏标记、缺归属信息直接报错、普通文件仍走 writeFile）。
- 自检 **70 项全绿**。

## 3.17.2 仓库卫生清理（wxr 2026-12-10）

功能面不变，只清仓库：把 5 天迭代堆积的构建垃圾全部移出仓库，git 工作区只剩真实源码改动。

- **移出 1.98GB / 7889 个文件**到 `D:\workbuddy-workspace\_cc_cleanup_backup_20261210\`（含 manifest.json，可原样还原；未硬删除）。
  - `web/release_stale_20261210/`（1.63GB 旧打包备份）、`build/`（18MB 编译输出）、`_release/`（22MB）、`_bak_i18n_380/`、`_wf_selftest_cases/`。
  - 根目录 191 个临时快照/日志/冗余 cross.zip；`_test/` 下 3532 个反编译产物（`.java` 测试源码全部保留）。
  - 3 张历史误入库且无人引用的验证截图（`_screen_vue.png` / `_splash_at1s.png` / `_splash_at4s.png`），已 `git rm --cached`。
- `.gitignore` 增加防复发规则：根目录 `/_*` 调试产物、`_*.png/jpg/log/zip`、`web/release_stale_*/`、`web/builder-debug.yml`。
- 保留不动：`src/`（97 java）、`_test/`（874 java，含 9 个新增 core 测试）、`web/release/win-unpacked`（桌面入口 exe）、`archive/` 封存包、全部 tracked 源码与 3.17.2 待提交改动。

## 3.17.2 工程健康度：测试网 + 日志收口 + 两处巨型文件拆分（wxr 2026-12-10）

功能面不变，本轮全部投入「让这个仓库能被别人接手、也经得起自己三个月后回看」。
一句话概括：**把口头约定变成可执行门禁，把两个两千行的巨型文件拆开，把散落的日志收进一个出口。**

### 开源基础（P0）
- 新增 `LICENSE`（MIT）与 `CONTRIBUTING.md`：此前仓库没有许可证，严格说别人连 fork 都算侵权。
- 修 `.github/workflows/release.yml` 的 electron-installer job 缺 `GH_TOKEN`——CI 一直在构建桌面包，但**从来没成功上传过**，只能靠本地手动发。改为 `--publish never` 后由独立 step 上传，CI 出包链路才真正打通。

### 测试网（P1）
- 前端引入 **Vitest + ESLint + Prettier**，并纳入 CI 门禁。
  - `stores/app.test.ts`（28 项）：关闭标签后的接替、`closeOther/Left/Right/All` 边界、脏标记、`normalizeRel`、getters。
  - `api/client.test.ts`（23 项）：`apiUrl`/token 注入、`mediaFileUrl` query 拼接、`undefined/null/''` 丢弃、五种错误分支（非 JSON / HTTP≥400 / `ok:false` / 超时 / 外部取消）。
  - `composables.test.ts`（15 项）：路径拼接与绝对路径识别、字节与计数格式化。
  - 前端测试 17 → **89 项**全绿；`vue-tsc` 0 error；ESLint 0 error（7 条历史 warning）；Prettier `--check` 全通过。
- 后端补 6 个高风险核心类的冒烟测试，共 **206 条断言**：
  `MediaTypes`(52) / `AxmlDecoder`(42) / `ApkInfo`(40) / `MappingFile`(34) / `GradleExporter`(26) / `ArscDecoder`(12)。
  - APK / AXML / ARSC 的二进制样本全部由测试**现场生成**（`AxmlFixture`），仓库不背体积，边界用例随时可加。
  - `GradleExporterTest` 自动挑选当前 JVM 上可用的引擎（CFR 优先），避免 CI 上因缺引擎误报。

### 日志收口（P2）
- 新增 `core/Log.java`：级别 `ERROR/WARN/INFO/DEBUG`，**只写 stderr**，永不污染 stdout。
  级别来源优先级 `--verbose` > `-Dcc.log.level` > `CC_LOG_LEVEL` > 旧开关 `-Dcc.cache.debug`。
- CLI 新增 `--verbose` / `-v` / `--quiet` / `-q`，Agent 调用时终于能按需开关诊断信息。
- `Project` / `MainFrame` 里 12 处死探针（`if (dbg) System.err.println(...)`）改为 `Log.debug`。
- `HistoryStore` 4 处静默 `catch {}` 补日志，其中 `sealOrigin` 保险库写失败从「完全静默」升到 `warn`——这是数据安全问题，以前坏了没人知道。
- 新增自检门禁 **「stdout 纯净」**：只允许 `Cli/Main/Log` 三个文件写 stdout，其余源码出现 `System.out.` 直接 FAIL。CLI 的 JSON 输出契约从口头约定变成可执行断言。

### 巨型文件拆分（P2）
- `ApiRoutes.java` **2018 行 → 214 行门面**：保留 `Session` 与 `register()`，业务段拆成同包 8 个 `Routes` 子类
  （Project / File / Search / Nav / Engine / Ai / History / Misc），公共工具与 `MediaStream` 收进 `abstract class Routes`。
  URL 与响应格式**一字未改**，`Session` 仍是嵌套类，`WorkspaceTest` / `ConfigPath380Test` 无需改动。
- `App.vue` **2284 行 → 1328 行**（script 1414 → 457）：抽出 6 个 composables
  `useFileOpen`（打开链路）/ `useTabs`（标签与右键菜单）/ `useFileStat`（顶栏统计）/
  `useUpdater`（自动更新桥接）/ `useExternalChange`（外部改动检测）/ `useShortcuts`（快捷键）。
  菜单分发从 118 行 `switch` 改成命令表，新增菜单项只加一行。

### 依赖升级
- **Electron 33.4 → 45.7**（跨 12 个大版本，33 已 EOL 且不再收安全补丁）、electron-builder 25.1 → 26.18、electron-updater 6.3 → 6.8。
  主进程只用 `BrowserWindow / ipcMain / dialog / shell / clipboard / Menu / webUtils` 这批长期稳定 API，无 `remote`、无废弃 protocol 接口，升级风险可控。

### 顺手修掉的真 bug
- `stores/app.ts` 的 `closeTabs`：批量关闭时用「旧数组下标」索引「过滤后的新数组」，
  关掉激活项左侧的标签会**跳过右邻、误选更靠后的标签**。这个 bug 手工点界面点不出来，是单测抓到的。

### 门禁现状
- 后端自检 **70 项全绿**（含新增 stdout 纯净门禁）；后端回归 **19 个测试 / 152 条断言 0 失败**；前端 **89 项 0 失败**。

## 3.17.1 新界面国际化 + Vue 3.5 API 现代化（wxr 2026-12-10）

v3.17.0 引入了安全审计面板与多根工作区，但界面文案是硬编码中文——在 12 语言的应用里，英文用户会看到一块纯中文面板。本轮把这块补齐，同时跟进 Vue 3.5 的组合式 API。

### 国际化补齐（v3.17.0 遗留缺陷）
- 安全审计面板全部文案进 `audit.*` 命名空间（25 条）：标题、扫描中、失败、评分/等级、5 档严重度、命中统计、同类命中折叠、修复建议、依赖清单、脱敏说明、四个操作按钮，以及 5 条 `ElMessage` 提示。
- 多根工作区进 `tree.*`：压缩包标签、已打开计数、「+ 添加」、关闭根、6 种根类型标签。
- 工具菜单与工具栏的「一键安全审计」进 `app.menuAudit`。
- 至此界面层不再有裸中文（仅剩代码注释）。

### Vue 3.5 API 现代化
- 三个对话框（查找替换 / 打印中心 / 设置）从 `defineProps` + `defineEmits` + `computed` 三件套改为 `defineModel`，模板侧统一 `v-model`。
- 8 处模板 ref 从 `ref<T | null>(null)` 改为 `useTemplateRef<T>('name')`（AiPanel / CodeEditor / FileTree / PdfViewer / PrintDialog / SettingsDialog / App×2），类型由模板自动推断，不再手写可空联合。

### 回归门禁
- 新增 `web/src/locales/locales.test.ts`（6 个用例）：zh/en 顶层分组一致、键集双向无缺失无多余、文案非空、**插值占位符两语言必须一致**、v3.17.0 新增界面关键键存在。这条测试专防「只改 zh 忘了 en」。
- 前端测试 17 → 23 项全绿；`vue-tsc` 0 error；ESLint 0 error。

## 3.17.0 一键安全审计 + 多工程工作区 + IDE 插件（wxr 2026-12-09）

本轮把「AI 分析」从问答式推进到 Agent 化，并解决「一次只能开一个包」的老限制。

### 一键安全审计（新增核心能力）
- 新增 `core/SecurityAudit.java`：14 类规则的结构化审计引擎，输出「规则 ID / 严重度 / 证据 / 修复建议 / 0~100 评分」。
  - 凭据：PEM 私钥块、AWS / Google / GitHub 密钥特征、JWT、JDBC 口令、`password=` 赋值
  - 危险调用：命令执行（Runtime / ProcessBuilder）、原生反序列化、动态加载（DexClassLoader / URLClassLoader / defineClass）
  - 其余：反射、弱加密（DES / ECB / MD5 / SHA-1）、明文 HTTP、路径穿越、WebView 暴露 JS 接口、不安全存储、硬编码内网 IP
  - 已知风险库识别：fastjson 1.x、Log4j 1.x、Commons Collections、XStream、Shiro、SnakeYAML
- **报告内所有密钥一律脱敏**（保留前 4 位 + 长度），避免报告被转发时二次泄露；这一条有专门的回归断言守着。
- CLI 新增 `--audit <输入> [--md] [-o 文件] [--fail-on critical|high|medium|low]`：默认 JSON、`--md` 出 Markdown 报告，`--fail-on` 命中即以退出码 3 结束（可直接卡 CI）。
- 新增 `POST /api/audit/run`、`POST /api/audit/save`。
- AI 工具桥与 MCP 各新增 `audit` 工具（MCP 工具数 19 → 20），Agent 可直接调用并拿到可读报告。
- GUI 新增「安全审计」面板：评分环 + 严重度过滤 + 逐条证据展开 + 修复建议 + 依赖清单，支持复制 Markdown、复制 AI 提示词、导出报告。入口：工具栏盾牌图标 / 工具菜单 / `Ctrl+Shift+A`。

### 多工程工作区（左侧树支持多 jar）
- `ApiRoutes.Session` 新增工作区层：可同时打开多个 jar / war / apk / dex / 目录 / 单文件，同一路径重复打开自动去重。
- 新增 `/api/workspace/list|tree|activate|close` 四个接口；切换根只替换指针，不重新解包，秒切。
- 左侧树按「根」分组：根始终可见并显示类型与类数，活动根展开包结构，其余折叠待命；根行悬停出现关闭按钮，关掉活动根自动切到下一个。
- 文件树改用 `defineModel` 风格的事件契约与 `computed` 分层，新增「+ 添加」入口直接再开一个包。

### IDE 插件（把能力塞进编辑器）
- 新增 `plugins/vscode/`：完整可打包扩展（`claudechan-decompiler-3.17.0.vsix`，140KB）。
  - 资源管理器右键 jar/apk → 一键安全审计 / 反编译到目录 / 在桌面端打开
  - 审计报告用 WebView 渲染（评分环 + 严重度分布 + 证据 + 修复建议 + 依赖），支持复制 AI 提示词、导出 Markdown、重新扫描
  - 可选把高危项写入 VS Code「问题」面板（`claudechan.auditFailOn`），与既有检查流程合并
  - 状态栏显示 CLI 就绪状态，未配置时点击引导选择路径
- 新增 `plugins/jetbrains/`：IntelliJ IDEA / Android Studio 插件工程（Kotlin + Gradle IntelliJ Platform 1.17）。
  - 三个 Action：一键安全审计（Swing HTML 报告窗，可复制/导出/重扫）、反编译到目录、在桌面端打开
  - 自带 60 行 `MiniJson`，刻意不引第三方库——平台对插件可见的库随版本变化，自带解析保证任何版本都能编译
  - 附 `external-tools/ClaudeChan-tools.xml`：不想编译插件的人 30 秒导入即用

### 回归与门禁
- 新增 `SecurityAuditTest`（30 项断言）：12 类规则命中、评分与等级、排序、Markdown/JSON 结构、空包健壮性，以及**明文密钥不得出现在报告里**的安全断言。
- 新增 `WorkspaceTest`（20 项断言）：多根打开 / 去重 / 切换 / 关闭活动根自动接替 / 全关回到未打开 / 关闭不存在的 id 不炸。

## 3.16.0 开源卫生 + 包体瘦身 + 前端测试（wxr 2026-12-09）

本轮按「产品实用性审计」的结论集中补齐工程与体验短板，不改功能逻辑。

### 包体瘦身（最影响下载意愿）
- `electron-builder.config.ts` 的 `compression` 从 `store`（完全不压缩）改为默认 `normal`；CI 发版设 `CC_COMPRESSION=maximum`。此前 MSI 高达 357MB、EXE 132MB，是同类工具（jadx ~45MB / Recaf ~50MB）的 7 倍以上。
- 新增 `electronLanguages: ['zh-CN', 'en-US']`，裁掉 Electron 自带 40+ 个 Chromium 语言包（约 41MB），只保留中英文；应用自身的 12 语言 UI 不受影响（走 app 内 i18n）。

### CI 发版闭环
- 修复 `release.yml` 的 `electron-installer` job 长期 failure：根因是 electron-builder 检测到 publish 配置后尝试自动发布、缺 `GH_TOKEN` 报错。改为显式 `--publish never`（发布交给 softprops 步骤），并注入 `GH_TOKEN` 双保险。
- CI 的 Electron job 增加 `npm test` 与 `npm run lint` 门禁。

### 开源基础文件
- 新增 `LICENSE`（MIT）——此前无许可证，法律上属于「保留所有权利」，挡住所有合法使用与贡献。
- 新增 `CONTRIBUTING.md`：开发环境、构建、测试、代码规范、PR 流程、版本号同步清单。

### 前端测试与规范
- 引入 Vitest：新增 `web/vitest.config.ts` 与首个测试 `src/utils/fileKind.test.ts`（17 个用例，覆盖格式判定优先级、svg 归类、无扩展名、大小写、MIME 映射等真实踩过的坑）。
- 引入 ESLint 9 flat config：`web/eslint.config.js`，起步以官方推荐为基线，重点拦 `no-debugger` / `no-duplicate-case` / `no-unreachable` 等真问题；`no-undef` 在 TS 中关闭（由 vue-tsc 负责）。
- `package.json` 新增 `test` / `test:watch` / `test:cov` / `lint` / `lint:fix` 脚本。
- 顺手修 `PrintDialog.vue` 一处 `old && old.destroy && old.destroy()` 的表达式语句（改为显式 `if`）。

### 上手引导
- 新增内置示例工程 `demo/demo.jar`（含泛型 / lambda / 内部类 / switch 的 `Inventory` 与入口 `Demo`，仅 4KB），随安装包打进 `resources/demo/`。
- 主进程新增 `cc-demo-file` IPC、preload 暴露 `getDemoFile()`，空状态欢迎页新增「加载内置示例，先跑一遍」按钮——新用户点一下即可跑通反编译全流程。

### 文档
- README 首屏重构：一句话价值 + 「与 jadx / jd-gui 的关键区别」对比表 + 3 步快速开始；53 项功能清单收进 `<details>` 折叠区，首屏只留「支持格式总览」。
- `selfcheck` 新增「开源卫生与包体瘦身」门禁（62 项），锁住 LICENSE/CONTRIBUTING、前端测试与 lint、压缩与 locales 裁剪、示例工程链路、CI `--publish never` 等不回退。

## 3.15.0 压缩包目录树移到左侧面板（wxr 2026-12-09）

- 用户反馈（附截图）：打开 zip 后压缩包目录树显示在中间标签页里，左侧主文件树面板却是「尚未打开文件」空白，树的显示位置不对。要求打开压缩包时目录树在左边。
- `store` 复用已有的 `ArchiveViewData.selected` 字段，新增 `selectArchiveEntry(key, path)`，让左侧树与中间预览共享选中态。
- `FileTree.vue`：活动标签是压缩包时，直接展示压缩包目录树——复用工程树同一套「扁平→树」逻辑，保留显式目录条目（含空目录如 deploy/rollback），由文件路径补出中间目录；顶部显示压缩包名与条目数；点击叶子选中条目而非 openFile；「定位当前」对准当前选中项；大树降级与展开/折叠工具照常生效。
- `ArchiveViewer.vue`：移除内部重复的 `cc-archive-tree` 树与 `nodes`/`toggle`/`choose` 逻辑，中间只做内容预览；选中态改为读写 store，新增 `watch(selectedPath)` 自动加载文本预览；空状态提示改为「点击左侧目录树中的文件开始预览」。
- 回归：`selfcheck` 新增「压缩包左侧树」门禁（覆盖共享选中态、左侧树构建、中间无残留内部树）；完整 `selfcheck` 61 项、`npm run typecheck`、`npm run build` 通过；Chrome headless 截图确认主界面正常渲染；桌面包重建，latest.yml=3.15.0。
- 版本 3.15.0 / BUILD_TAG 20261209.19；README / STABLE / CHANGELOG / AI_TOOLS / MCP / package.json(+lock) / Config 同步。

## 3.14.1 通知卡点击感 + 全量提示统一（wxr 2026-12-09）

- 用户反馈：关闭、打开及各类改动的提示要有卡片效果和「点击感」。
- **点击感动效**：重写 `ToastHost.vue`——悬停整卡抬升 3px 并加深阴影+彩色氛围光、按下时下沉缩放（`scale(0.985)`）、点击任意位置从鼠标处生成涟漪扩散、图标弹跳且悬停旋转、成功图标打勾描边动画、关闭按钮旋转+变色反馈、可点击卡片显示手型。进入/离开/堆叠位移动画用弹性贝塞尔曲线。
- **卡片操作按钮**：`toast.ts` 的 `ToastItem` 增加 `action`（label+run）；打开成功卡片带「定位文件」按钮，点击即在系统文件管理器显示该文件，并支持点整卡触发。
- **全量提示统一**：把 App.vue 剩余的校验/更新/反编译等提示，以及 HistoryPanel / AI / ArchiveViewer / BinaryViewer / EnginePanel / FindReplace / NavPanel / OfficeViewer / PrintDialog / SearchPanel / SettingsDialog 等组件的 success/info/warning 全部替换为 toast 卡片（共 71 处），错误仍用醒目的 ElMessage.error，带 HTML 的复杂提示保留原样。新增 toastClose/toastHint/decompileDoneTitle 中英文案。
- 回归：`selfcheck` 的「美观通知UI」门禁补充点击感与 action 断言；完整 `selfcheck` 60 项、`npm run typecheck`、`npm run build` 通过；桌面包重建，latest.yml=3.14.1。
- 版本 3.14.1 / BUILD_TAG 20261209.18；README / STABLE / CHANGELOG / AI_TOOLS / MCP / package.json(+lock) / Config 同步。

## 3.14.0 全面体检 + 美观动画通知（wxr 2026-12-09）

- 用户要求：仔细检查所有代码和前后端有没有 bug、正不正常；能优化体验和速度的就优化；打开/关闭/复制路径/打开文件位置这些提示太简单，改成好看的、带动态效果的 UI。
- **全面体检**：`selfcheck` 59/59、CI 11 类 0 失败、`npm run typecheck` 与 `npm run build` 均通过；审计后端 ApiRoutes/HistoryStore/BinaryDump 与前端打开/关闭/保存/历史链路，未发现功能性 bug。
- **修复的代码质量问题**：
  - `App.vue` 的 `dragover`/`dragleave`/`drop`/`keydown(onGlobalKey)` 四个 window 级监听此前用匿名函数注册且卸载时未移除，改为具名函数并在 `onBeforeUnmount` 正确清理，杜绝残留。
  - `promptGoto()` 里局部变量 `t` 遮蔽 i18n 的 `t`，重命名为 `curTab`（类型检查抓到）。
  - 外部改动检测启动时不该对全部标签并发 `stat`，改为只给当前活动标签建基线、其余惰性建立，减少启动时请求量。
  - 二进制文件被外部改动重新加载后，`BinaryViewer` 不刷新——新增 `cc-reload-binary` 事件，查看器监听后重拉头信息与分页。
- **美观动画通知**：新增 `composables/toast.ts`（全局通知状态，success/info/warning/error，最多 5 条堆叠）+ `components/ToastHost.vue`（右上角卡片：滑入/淡出动画、类型图标弹跳、彩色左边条、自动消失进度条、鼠标悬停暂停、路径点击复制、亮暗主题自适应）。
  - 将打开、关闭、批量打开、复制完整路径、打开文件所在位置、保存、保存全部、另存为、导出、跳转行、主题/编码切换、外部改动重载等反馈全部替换为新通知卡；错误仍用 ElMessage.error 保证醒目。
  - 进度条采用纯 CSS 动画 + `animationend` 关闭，零 JS 定时器开销。
- 回归：`selfcheck` 新增「美观通知UI」静态门禁；完整 `selfcheck` 60 项、`npm run typecheck`、`npm run build` 通过；桌面包重建，latest.yml=3.14.0。
- 版本 3.14.0 / BUILD_TAG 20261209.17；README / STABLE / CHANGELOG / AI_TOOLS / MCP / package.json(+lock) / Config 同步。

## 3.13.1 外部文件改动检测与拖放启动空白修复（wxr 2026-12-09）

- 用户反馈：文件在外部被改了软件识别不到、没有提示加载；另外拖文件到图标启动后软件一片空白、打不开，要求拖动各格式都支持。
- **拖图标启动空白根因**：`startup-files.cjs` 的 `extractOpenPaths()` 用 `statSync().isFile()` 过滤，**把目录直接丢掉了**——把文件夹拖到软件图标启动时队列为空，软件起来了却没有打开任何东西，看起来就是空白。改为文件与目录都收（目录交给 `openProject` 展开成工程树），新增 `allowDirs` 开关兼容旧行为。
- 另修冷启动通知丢失：`onFiles` 回调早于 `app.whenReady()`、`mainWindow` 为 null 时通知被丢弃。现在 `finishSplash()` 建好主窗口后延时补发两次拉取通知兜底；前端 `drainStartupFiles` 改为逐个打开并汇总状态，目录/文件都交给 `handleOpen` 分流。
- **外部文件改动检测**：新增后端 `/api/file/stat`（`path` 或 `rel` → mtime/size）；前端 `client.statFile`；`store` 给每个标签记录打开时磁盘指纹（`diskMtime`/`diskSize`），提供 `attachDiskStat`/`checkDiskChanged`/`reloadFromDisk`/`refreshDiskStat`；保存后刷新基线避免误判。
- `App.vue` 每 4 秒轮询 + 窗口聚焦时检查当前活动标签；文件被外部改动时弹确认框提示重新加载（脏文件不自动覆盖，只读类型提示重新打开），已提示过的不再重复弹窗。zh/en 文案同步。
- 回归：`check_startup_files_runtime.cjs` 新增目录入队/`allowDirs=false` 两例（共 11 项通过）；`ApiServer380Test` 新增 `/api/file/stat` 三项断言；`selfcheck` 新增「外部改动检测与拖放修复」静态门禁；完整 `selfcheck` 59 项、`npm run typecheck` 通过。
- 版本 3.13.1 / BUILD_TAG 20261209.16；README / STABLE / CHANGELOG / AI_TOOLS / MCP / package.json(+lock) / Config 同步。

## 3.13.0 原生二进制十六进制查看与文件夹逐级浏览优化（wxr 2026-12-09）

- 用户反馈：拖进来的文件夹里点 `.dll`，编辑器一片空白（状态栏 `16KB / 0 个字符 / ISO-8859-1`）——PE 二进制被当文本读成空页，看起来像打不开。同时要求文件夹每一级目录/文件都能丝滑点开切换、拖动文件与文件历史一并优化。
- 新增 `src/cn/wxr/decompiler/core/BinaryDump.java`：分页读取字节（单页上限 8192，绝不整读），输出 offset / hex / ASCII 三列；提取可打印字符串（类 `strings`，限前 256KB、最多 500 条）；解析 PE/PE-DLL/ELF/Mach-O/class/dex/zip/PDF 文件头，给出架构、位数、节区等可读信息。
- 新增 HTTP `/api/binary/info`、`/api/binary/dump`、`/api/binary/strings`，均支持绝对路径（`path`）与工程内相对路径（`rel`）；`/api/file/sniff` 也补上 `rel` 入参。
- 前端新增 `BinaryViewer.vue`（hex/ASCII 翻页、跳转偏移、字符串过滤、头信息徽标）；`fileKind` 增加 `binary` 类型，`ContentViewer` 分发到二进制查看器；`handleOpen` 与 `store.openFile` 对 dll/exe/so 等按类型智能分流，不再吐乱码。
- 拖放入口从只取 `files[0]` 改为逐个解析全部拖入文件，多文件批量打开并汇总提示；单个失败不影响其它。
- 工程树 `openFile` 嗅探到的磁盘真实路径回填到标签 `sourcePath`，历史面板据此关联版本历史——工程树里点开的文件也能看版本历史了。
- 文件夹树去掉 `default-expand-all`：大树（>600 节点）默认只展开顶层，新增「展开全部 / 折叠全部 / 定位当前」，过滤时自动展开命中项祖先，避免大目录一次渲染卡死。
- 回归：`_test/BinaryDump313Test.java` 23 项通过（PE/ELF/Mach-O/dex/PDF 头识别、分页对齐与限量、三列内容、字符串提取、空文件安全）；`ApiServer380Test` 新增二进制接口断言 5 条；`selfcheck` 新增「二进制查看与逐级浏览」静态门禁；完整 `selfcheck` 与 `npm run typecheck` 通过。
- 版本 3.13.0 / BUILD_TAG 20261209.15；README / STABLE / CHANGELOG / AI_TOOLS / MCP / package.json(+lock) / Config 同步。

## 3.12.1 修复拖文件到软件图标启动后不打开对应文件（wxr 2026-12-08）

- 用户反馈：把文件拖到软件图标上启动，软件起来了但对应文件没打开。根因：操作系统把文件路径作为命令行参数传给 Electron，而主进程完全不读 `process.argv`，也没有单实例锁、`second-instance`、`open-file` 事件处理；窗口内拖放（drop 事件）本来就正常，只有「图标启动」这条链路没接。
- 新增可测试模块 `web/electron/startup-files.cjs`：单实例锁（已运行时再拖文件交给同一实例，不开第二个窗口）；从 argv / `second-instance` / `open-file` 解析真实文件路径（跳过程序自身、开关、目录、不存在路径，支持空格与中文，去重）；队列缓存待打开文件，渲染进程就绪后通过 `cc-consume-open-files` 拉取，避免首屏竞态丢文件。
- `main.cjs` 在 `whenReady` 之前同步安装入口，抢不到锁就 `app.quit()`；抢到锁时新文件入队会通知并激活窗口。`preload.cjs` 暴露 `consumeOpenFiles` / `onOpenFilesAvailable`；`App.vue` 在 `store.init()` 后拉取并逐个 `handleOpen`，运行中再次拖入也实时响应。
- 回归：`tools/check_startup_files_runtime.cjs` 用假 Electron 驱动真实模块，9 项通过（argv 解析/去重/队列/second-instance/open-file/IPC/抢锁失败）；`selfcheck` 新增「图标拖放启动」静态门禁与运行时回归；完整 `selfcheck` 56 项全绿；`npm run typecheck` 通过。
- 版本 3.12.1 / BUILD_TAG 20261208.14；README / STABLE / CHANGELOG / AI_TOOLS / MCP / package.json(+lock) / Config 同步。

## 3.12.0 文件版本管理：打开即备份、原版不可变、按内容识别历史（wxr 2026-12-08）

- 用户反馈「之前有版本管理，继续优化：打开先备份一遍，修改到关闭算一个版本，左侧列版本历史，最初版本不可变，下次拖进来之前版本或改过的自动识别历史」。诊断发现后端 `HistoryStore` 早已成熟（原版/保存前/还原/滚动清理）但**只接在 Swing 老界面**，Electron 前端的历史面板只是列「编辑过的工程文件」，HTTP API 完全没暴露版本能力——本轮把整条链路接通并加固。
- 后端 `HistoryStore` 增强：
  1. `ensureOrigin()` 同步备份——打开即留「原版」，后端 `/api/document/read` 兜底调用，不依赖前端；
  2. `originVault()/sealOrigin()` 不可变原版保险库 `<workRoot>/history/.origins`，原版封存后任何滚动清理、`cleanNow`、`wipeAll/wipeGroup` 都不删除，还原时组内原版缺失自动回退保险库；`Version.immutable` 标记；
  3. `commitSession()` 把「打开→修改→关闭」落成 `session` 编辑版本（含未保存内容），CRC 去重；
  4. `identify()` 内容指纹识别——路径命中 → 内容 CRC 精确命中 → 同文件名大小最接近，拖入改名或改过的文件也能认出历史；
  5. `versionText()/groupByName()` 只读预览与安全的组定位，路径穿越一律拒绝。
- HTTP 新增 `/api/history/open`、`/api/history/versions`、`/api/history/groups`、`/api/history/session`、`/api/history/restore`、`/api/history/content`、`/api/history/wipe`；`/api/file/write`、`/api/document/write` 写回前自动 `beforeWrite` 留保存前版本。
- 前端 `HistoryPanel.vue` 重写为真实版本面板：当前文件/全部版本两视图，逐版预览、还原（还原前自动留版）、清空（原版保留）、不可变锁标；`App.vue` 打开后台备份原版、关闭脏标签提交编辑版本；中英文案同步。
- 回归：新增 `VersionHistory312Test`（16 项，原版不可变/保险库/编辑版本/去重/改名与改过识别/路径穿越/预览）与 `ApiServer380Test` 7 条 HTTP 断言；`selfcheck` 新增「版本管理」静态门禁；`npm run typecheck` 通过。
- 版本 3.12.0 / BUILD_TAG 20261208.13；README / STABLE / CHANGELOG / AI_TOOLS / MCP / package.json(+lock) / Config 同步。

## 3.11.1 二进制乱码硬兜底与一键全量反编译（wxr 2026-12-08）

- 用户反馈截图：旧版 v3.10.2 把 PDF 当纯文本打开，满屏乱码。当前版虽已修 PDF 分支，本轮再加两层硬兜底，杜绝复发：
  1. `/api/document/read` 在调用 `TextFile.read` 前用 `ContentSniff.sniff(f)` 按魔数判定，PDF / class / dex / 压缩包 / 图片等二进制一律返回 `binary=true`、`blocked=true` 和空正文，不再吐乱码；
  2. 前端 `handleOpen` 对 `text` / `other` 扩展名也先嗅探，PDF 走 `openMedia`，压缩包走 `openArchive`，class/dex 走工程反编译，未知二进制明确拒绝按文本打开。
- `store.openTextDocument()` 增加最终分流：后端返回 blocked 时自动按 kind 转到 PDF / 压缩包 / 反编译链路，避免出现“看起来是文本实际是二进制”的标签页。
- 新增一键全量反编译：后端 `/api/project/decompile` 调 `Project.ensureFullDecompiled()`，返回 class 数、java 数、耗时与日志；工具菜单新增「一键反编译整个工程」与「强制重新反编译（清缓存）」，完成后提示源码数量与耗时；缓存可复用时明确标注。
- 新增 `ApiServer380Test` 一键反编译接口断言与 `selfcheck` 静态门禁「二进制兜底与一键反编译」；`npm run typecheck` 通过。
- 版本 3.11.1 / BUILD_TAG 20261208.12；README / STABLE / CHANGELOG / AI_TOOLS / MCP / package.json / Config 同步。

## 3.11.0 统一打印中心：WPS 式预览、页设置与多格式打印（wxr 2026-12-08）

- 用户反馈「打开的很多格式要有打印功能，办公三件套和其他格式也要能打印，要能设置打印页、连接打印机、兼容各种打印配置」：新增 Vue 端统一打印中心，文件菜单与 `Ctrl+P` 均可打开。
- 打印中心左侧提供打印机枚举/刷新、份数、页码范围、逐份打印、纸张（含自定义）、方向、边距、缩放、背景图形、彩色/灰度、双面、每张纸页数、页眉页脚和静默直接打印；配置通过 localStorage 持久化。
- 右侧使用 pdf.js 预览 Electron 按同一套页设置生成的 PDF，保证「预览页数 = 实际打印页数」；支持翻页、缩放、适合宽度和导出 PDF。
- 覆盖格式：文本/代码（带行号）、Word（同段多图、表格、图表、附件）、Excel/ODS（多工作表、公式标记、工作表图片）、PPT（逐页、图片、图表、备注）、ODF/EPUB 章节、PDF 原文件、图片、音频/视频信息卡、压缩包目录树。
- Electron 新增 `web/electron/print.cjs`：隐藏窗口渲染打印 HTML，`printToPDF` 生成预览，`webContents.print()` 调用系统打印对话框，PDF 原文件走 `loadURL + print` 保留矢量质量；`getPrintersAsync()` 枚举系统打印机，失败时回退提示导出 PDF。
- 新增 `tools/check_print_runtime.cjs` 26 项运行时回归与 `selfcheck` 静态门禁「打印中心」；`npm run typecheck` 通过。
- 版本 3.11.0 / BUILD_TAG 20261208.11；README / STABLE / AI_TOOLS / MCP / package.json / Config 同步。

## 3.10.8 安装包自动更新：识别新版 → 拉取 → 安装即用（wxr 2026-12-08）

- 用户反馈「安装包要有识别最新版本的功能，识别到就拉取更新，更新完就直接能用」：桌面端接入 `electron-updater@6.3.9`，从 GitHub Releases latest 读取 `latest.yml` 自动判定新版。
- 启动后延迟 2.5 秒静默检查，之后每 6 小时复查一次；发现新版自动后台下载，下载进度实时推送到界面；下载完成后「安装并重启」，electron-updater 完成替换并自动拉起，回到可用状态。
- 退出应用时自动安装已下载更新（`autoInstallOnAppQuit=true`）；帮助菜单新增「检查更新」手动入口；右下角轻量卡片展示版本、下载进度、安装按钮、重试与「打开发布页」兜底。
- 安装更新前如存在未保存文件，会列出具体文件名并二次确认，避免重启丢改动；MSI 等不能静默替换的形态可通过「打开发布页」获取安装包。
- 打包配置补齐 `publish` GitHub 源，`electron-updater` 作为运行时依赖随 asar 打包；CI 上传 `latest*.yml` 与 `*.blockmap`，让自动更新元数据与安装包一起发布。
- 新增 `selfcheck` 静态门禁「安装包自动更新」与运行时回归「自动更新运行时回归」：后者用假 Electron / 更新器驱动真实 `updater.cjs`，覆盖检查、下载进度、状态回取、安装重启、发布页兜底共 17 项；`npm run typecheck` 通过。
- 版本 3.10.8 / BUILD_TAG 20261208.10；README / STABLE / MCP / package.json / Config 同步。

## 3.10.7 Word/PPT/Excel 图文混排完整展示（wxr 2026-12-08）

- 用户反馈「docx 里多张图片和文字混排时有些图片不显示」：复现后定位四类根因：
  1. `addImageBlock` 按图片部件全局去重，同一张图在不同段落 / 表格 / 页眉重复出现时只显示第一处；
  2. 图片块在 `<a:blip>` 处立即写入、段落文字在 `</w:p>` 才写入，导致图片全部跑到文字前面，观感像“图丢了”；
  3. 页眉 / 页脚 / 脚注只抽文字，根本没解析图片；
  4. `resolveRel` 把 `/word/media/x.png` 这类包内绝对路径错误拼成 `word/word/media/x.png`。
- Word 修复：图片块改为按原文顺序插入（文字先 flush 再落图片）；同一段落内 Choice/Fallback 才去重，不同段落 / 表格 / 页眉重复使用同一图片都会展示；页眉页脚脚注用富内容 handler 再读一遍（`emitText=false` 避免文字重复）；绝对 rel 路径按包根解析。
- PPT 修复：同一页重复引用同一图片不再被全局去重；同样受益于绝对 rel 路径修复。
- Excel 修复：新增 `appendExcelImages()`，通过 sheet→drawing→media 关系逐表抽取插图并写入 `sheets[].images`；没有 drawing 关系的老文件用 `xl/media/*` 作为兜底 `images`；前端 OfficeViewer 在表格下方展示工作表图片。
- PDF 同步增强：`useSystemFonts` + `stopAtErrors:false`，渲染前开启高质量图像平滑，渲染后 `pg.cleanup()` 释放位图资源；扫描件 / 图文混排 PDF 更稳更清晰。
- 新增 `OfficeMixedContentTest` 14 项：同段多图、重复图片、表格内图片、VML、页眉绝对 rel、Excel 插图与兜底、PPT 同页重复图片；纳入 selfcheck 与 CI core tests。
- 新增验收样例 `D:\workbuddy-workspace\decompiler-cn-viewer-check\混排图文.docx` 与 `make_mixed_docx.py`。
- 版本 3.10.7 / BUILD_TAG 20261208.9；README / STABLE / MCP / package.json / Config 同步。

## 3.10.6 前端打开/关闭体验优化（wxr 2026-12-08）

- 用户反馈「优化前端体验，比如打开某个文件提示和关闭」：打开文件现在在状态栏显示「正在打开：文件名」，完成后给出带类型的轻量提示（办公文档 / 图片 / PDF / 压缩包 / 文本等）；重复打开同一文件改为「已切换到已打开的文件」，不再误报“已打开”。
- 修复 PDF 打开分支：`kind === 'pdf'` 之前落到了普通文本读取，现在明确走 `store.openMedia()` 的流式 PDF 预览链路。
- 关闭体验：未保存确认由「有 N 个文件未保存」升级为列出最多 3 个具体文件名；单标签、批量、右键菜单关闭统一走 `closeTabsWithFeedback()`，关闭后给轻量提示；关闭当前文件时若没有打开文件会明确提示。
- 状态栏左侧改为显示当前文件完整路径，悬停显示完整值，点击即可复制；最近打开清空后增加成功提示。
- 新增中英文案 `opening` / `opened` / `openedReused` / `closed` / `closedMany` / `closeDirtyDetail` / `recentCleared`；`selfcheck` 新增静态门禁「前端体验提示」。
- 回归：`npm run typecheck` 通过；完整 `python tools/selfcheck.py` **46/46 全绿**。
- 版本 3.10.6 / BUILD_TAG 20261208.8；README / STABLE / MCP / package.json / Config 同步。

## 3.10.5 打开文件路径操作（wxr 2026-12-08）

- 用户反馈「打开的文件要有复制完整路径和一键打开文件所在位置」：文件菜单与标签右键菜单同时新增「复制完整路径」「打开文件所在位置」。
- 路径解析覆盖四类标签：独立打开的本地文件直接用 `sourcePath`；工程内文件用工程根目录 + 相对路径拼接；压缩包标签定位到压缩包本体；压缩包内条目复制为「压缩包!条目」并定位到外层压缩包。
- Electron 主进程新增 `cc-copy-text` 与 `cc-reveal-file` IPC，分别用 `clipboard.writeText` 与 `shell.showItemInFolder`，绕开 `file://` 下渲染进程剪贴板权限问题；浏览器模式自动回退 Clipboard API / `execCommand`，并提示不支持直接定位。
- 新增 `selfcheck` 静态门禁「文件路径操作」，防止菜单、IPC、preload、中英文案任一处漏改；`npm run typecheck` 通过。
- 版本 3.10.5 / BUILD_TAG 20261208.7；README / STABLE / MCP / package.json / Config 同步。

## 3.10.4 办公写回安全 + YAML 精细体验（wxr 2026-12-08）

- 用户关注「办公文档在咱软件改完保存后别打不开」：新增 `OfficeValidator.java`，对 ZIP 完整性、OOXML 必需部件、所有 XML/rels 的 well-formed、workbook→sheet 关系、单元格引用重复、条目数/解压总量做流式校验。
- `OfficeEdit.editCell` 流程改为：**原文件先校验 → 生成带时间戳备份 → 写临时文件 → 产物再校验 → 通过才原子覆盖**；校验不过绝不覆盖原文件，并返回备份路径。Word/PPT 仍保持前后端双重只读，不会被误写回。
- 新增 `/api/document/validate` 接口与 OfficeViewer「校验文件结构」按钮，用户可主动确认文件仍能被 Word/Excel/WPS 正常打开；写回成功提示里带备份路径。
- YAML 精细化：新增 `yamlLint.ts`，自研缩进宽度/风格识别、Tab 缩进报错、缩进倍数与跳跃提醒、重复 key、冒号空格、引号与流式括号闭合检查；通过 Monaco Marker 显示波浪线与提示，编辑器同步开启缩进可视化、按文件推断 tabSize，并在右上角显示 `YAML · 空格 ×2 · N 处提醒`。
- 回归：`OfficeFormulaTest` 新增备份/写回后校验/损坏文件拒绝编辑断言；`ApiServer380Test` 新增 validate 接口与写回返回校验/备份断言；新增 `check_yaml_lint.js` 10 项并纳入 selfcheck 静态门禁；`npm run typecheck` 通过。
- 版本 3.10.4 / BUILD_TAG 20261208.6；README / STABLE / MCP / package.json / Config 同步。

## 3.10.3 开发/配置文件五端对齐（wxr 2026-12-08）

- 修复用户反馈的「`.yml` / `.properties` 打不开、识别不了、高亮不对」：根因是 Electron 默认文件过滤器只有 `java/xml/json/txt/md/pdf`，开发格式根本选不到；同时内容嗅探的 `$` 规则把 SCSS 误判成 PowerShell。
- 统一 165 个开发/配置后缀在五处的映射：Electron 文件选择框、`fileKind.ts` 类型判定、`CodeEditor.langOf` 语言映射、`TextFile.TEXT_EXTS` CLI 文本判定、`Syntax.EXT` Swing 高亮；新增 `selfcheck` 静态门禁 `开发文件映射一致性`，以后漏一处直接失败。
- `CodeEditor.langOf` 改为**扩展名映射优先**：只有无扩展名/生僻后缀才采用后端 `detectedLang`，避免内容嗅探误判反向覆盖正确映射。
- 修正 `ContentSniff` / `langSniff` 的 PowerShell 判定：不再只看开头的 `$`，必须出现 `Write-Host` / `param(` / `$_` / `$env:` 等专有语法；新增 SCSS/LESS 变量语法识别。
- 补齐 `.hbs` / `.tf` / `.graphql` / `.gradle` 等后缀在前后端的文本判定与语言映射；Swing `Syntax` 同步补齐，避免三端结果不一致。
- 回归：`DevFileCompatTest` 覆盖 165 个后缀的 `isTextExt`、关键格式的 Swing 模式与内容嗅探；`ContentSniffTest` 58 项；新增 CI 测试项；`npm run typecheck` 通过。
- 版本 3.10.3 / BUILD_TAG 20261208.5；README / STABLE / MCP / package.json / Config 同步。

## 3.10.2 无扩展名文件按内容识别（wxr 2026-12-08）

- 新增 `ContentSniff.java`：只读文件头 64KB，先排除二进制（NUL/控制字符/class/zip/pdf 等魔数），再按内容特征给出 Monaco 语言 ID；`/api/file/sniff` 供前端在无扩展名文件打开前分流，`/api/document/read` 同时返回识别到的语言。
- 前端 `App.vue` 对无法按扩展名分类的文件先嗅探：文本（代码、XML、JSON、YAML、SQL、Shell 等）直接进编辑器，二进制仍走原反编译工程链路。
- 新增 `web/src/utils/langSniff.ts` 镜像后端规则；`CodeEditor.vue` 优先使用后端识别结果，未知/生僻后缀用内容嗅探兜底，压缩包内无后缀条目同样高亮；语言分词器继续按需加载。
- Electron 文件选择框已有「全部文件」过滤器，可直接选无扩展名文件。
- 回归：`ContentSniffTest` 覆盖 XML/JSON/Python/Java/Go/Rust/SQL/YAML/HTML/CSS/Markdown/INI/Shell/Dockerfile/JS/TS 以及二进制/无扩展名 class/PDF/大文件；`ApiServer380Test` 新增嗅探接口与读取接口断言。
- 版本 3.10.2 / BUILD_TAG 20261208.4；README / STABLE / MCP / package.json / Config 同步。

## 3.10.1 PDF 分页预览 + 办公富内容（wxr 2026-12-08）

- 修复 PDF 走「解包工程」导致完全打不开的问题：新增 `pdf` 内容类型，复用 `/api/media/file` 的 Range 流式通道；前端 `PdfViewer.vue` 用 pdf.js 按页渲染，支持翻页、缩放、适应宽度/窗口、页码跳转与纯文本提取。
- pdf.js 最终采用 UMD 经典脚本 `pdf.min.js` / `pdf.worker.min.js` 动态注入（避开 Vite/esbuild 处理大源码时的 ENOMEM，并兼容 Electron `file://`），cmaps / standard_fonts 随应用离线提供，中文 PDF 不依赖 CDN；单页 canvas + 切页令牌，避免快速翻页竞态与整本加载。
- Word/PPT 富内容：`OfficeText` 通过 rels 映射内嵌图片与图表部件，解析 chart XML 的标题/系列/分类/缓存数值；Word 生成 image/chart 块，PPT 每页带 images/charts；OLE 附件统一列为 attachments。
- 新增 `/api/office/part` 流式输出内嵌部件，前端 OfficeViewer 渲染图片、图表表格与条形图、附件下载链接；压缩包内文档给出「解压后查看」提示，不假装能显示。
- 回归：`OfficeFormulaTest` 36 项（新增图片/图表/附件/部件抽取断言）、`ApiServer380Test` 新增 PDF Range 与 Office 部件接口断言；pdf.js 实测可解析验收 PDF。
- 版本 3.10.1 / BUILD_TAG 20261208.3；README / STABLE / MCP / package.json / Config 同步。

## 3.10.0 办公表格 / 压缩包树 / 沉浸式预览（wxr 2026-12-08）

**Excel / ODS 复杂报表识别**
- `OfficeText.analyze()` 新增 `<f>` 公式解析：支持 shared / array 公式还原，保留缓存值 `<v>`、单元格类型 `t`、样式序号 `s`；`sheets[].cells` 是与 `rows` 并行的富单元格矩阵，`formulaCount` 汇总公式数。
- 新增合并单元格 `<mergeCells>` 解析（`merged[].ref/r1/c1/r2/c2`）、`dimension` 使用区域、工作表 `state`（hidden / veryHidden）；前端显示 fx 标记、公式栏、合并区域与隐藏表标签。
- ODS 新增多工作表结构化解析（表格名、重复行列、单元格值），与 xlsx 共用表格渲染路径。
- 新增 XLSX 基础单元格写回 `/api/document/edit-cell`：只改目标 sheet 与重算标记，文本用 inlineStr 不动 sharedStrings，写临时文件后原子替换；前端公式栏可直接写入值或公式。

**压缩包树形浏览**
- 新增 `ArchiveBrowser`：zip/jar/war/ear/apk/aar/vsix/jmod 直接读，tar/tar.gz/gz 归一化成缓存 zip；7z/rar 明确提示不支持而不是静默失败。
- 新增 `/api/archive/tree|read|analyze|file`，支持嵌套包 chain（最多 5 层）与 Range 流式媒体；条目数 2 万、单条目 64MB、总量 512MB 三重上限 + 路径穿越清洗。
- 前端 `ArchiveViewer` 左侧目录树逐级展开，右侧按类型预览文本/图片/音视频/办公文档/下一级压缩包，双击进入嵌套包。

**预览体验**
- 视频改为黑色沉浸舞台，新增适应窗口 / 铺满裁剪 / 原始尺寸、全屏、沉浸模式（隐藏工具栏），双击全屏；媒体错误提示明确说明容器解码限制。
- 开发文件扩展名与 Monaco 语言映射补齐 Go/Python/TS/Rust/Kotlin/Elixir/FSharp/Julia/Solidity/HCL 等，rst 改用 reStructuredText 分词器；文件选择框新增「压缩包」过滤器。

**回归**
- 新增 `OfficeFormulaTest`（22 项）、`ArchiveBrowserTest`（21 项）、`ApiServer380Test` 压缩包与写回断言（31/31）。
- 版本 3.10.0 / BUILD_TAG 20261208.2；桌面包 exe/msi/app.asar/app.jar 全量同步重建。

## 3.9.0 稳定性 + Notepad++ 式文件支持（wxr 2026-12-08）

**引擎稳定性（实测复现后修复）**
- 并行反编译子进程不带 `-Xmx`：24 核 / 32GB 机器起 8 进程时默认堆合计超 60GB，JVM 原生 OOM 崩溃（`hs_err_pid`，G1 virtual space），表现为反编译/搜索随机失败。新增 `EngineOptions.childHeapMb/workers`，按物理内存一半与可用内存 60% 双重预算分配，夹在 384~2048MB。
- Fernflower 遇个别畸形 class 返回非 0 → 旧逻辑丢弃整批产物，一个坏 class 毁掉整次搜索/反编译。改为按失败性质分流：有产物记警告继续；崩溃/OOM 降级单进程重试。
- CFR 完全不看退出码 → 子进程被 OOM 打死仍报成功（732 → 183 个 .java 静默丢失）。改为非 0 即上报。
- `--bench` 三引擎全零产出仍报 `BENCH_OK`，改为 `BENCH_FAIL` + 退出码 2；运行期错误不再刷 40 行用法。
- 回编译 argfile / javac 子进程字符集统一，修复中文路径下「找不到文件」与中文错误行乱码导致错误数恒为 0。

**性能**
- 反编译产物跨进程复用：完成标记 `decompile.done`（引擎标签\tclass数\tjava数）三重校验，重复 `--search`/`--source` 从 ~31s 降到 ~1s；新增 `--refresh` 强制重编。

**Notepad++ 式文件支持**
- 办公文档只读预览：`docx/docm/xlsx/xlsm/pptx/pptm/odt/ods/odp/epub` 纯文本抽取（Word 正文/脚注/页眉页脚、Excel 多工作表 TSV、PPT 每页文字与备注、ODF/EPUB），JDK 自带 ZipFile+StAX，零第三方依赖，单部件 64MB 上限防压缩包炸弹。
- 普通文本直接打开：UTF-8/BOM/GBK 自动识别，32MB 上限；Swing 与 Vue 前端都可编辑保存回原文件，办公文档只读。
- CLI 新增 `--office <文档>`、`--text <文件>`；本地 HTTP 新增 `/api/document/read`、`/api/document/write`；MCP 新增 `read_office_document`、`read_text_file`（沿用 FS 白名单开关）。
- 语言高亮：Swing 由 11 种扩到 60+ 种精确分词器映射；Vue/Monaco 支持全部 84 种基础语言，扩展名表覆盖 Notepad++ 常见格式，无扩展名脚本按 shebang/内容嗅探。

**性能与稳定性加固（同日追加）**
- Office 抽取改为**全流式**：ZipFile 输入流直接喂 StAX，不再把 64MB XML 整段读进 String；共享字符串表设 20 万条 / 32MB 双上限，输出 48MB 截断。实测 20000×20 单元格（3.2MB 文本）抽取 **225ms**。
- 容错：页眉/脚注/备注/工作表等可选部件损坏自动跳过并给出提示，正文坏了才明确报错；个别 EPUB 章节坏了不影响其余章节。
- Swing 打开普通文本也移到后台线程，32MB 日志不再让 EDT 假死。
- Monaco 改走 `editor.api.js` 轻量入口，并把主入口里的 70+ 个编辑器贡献（查找/折叠/多光标/跳转/右键菜单等）原样抽到 `web/src/monaco-contribs.ts` 静态导入，功能一个不少；核心语言静态注册、其余 60+ 语言按扩展名动态导入，避免一次性注册全部语言；新增切标签竞态保护，快速切换不会把旧文件内容写回。
- **右上角文件统计**：显示当前文件原始大小（MB/KB/B）+ 行数 + 字符数，悬停可看精确字节数、编码、未保存状态与工程 class/文件数。性能上原始大小由后端 `/api/file/read`、`/api/document/read` 直接返回（不重复读磁盘），行数/字符数只在切标签或停止输入 350ms 后计算一次，按标签页缓存并用 O(1) 戳判断命中，不在每次按键时全量扫文本。

**测试与工程**
- 新增 `tools/selfcheck.py`：静态门禁 → 编译打包 → 16 个测试类 → CLI 退出码矩阵 → 端到端集成，一条命令本地等价于 CI；新增中文路径热修补、缓存复用、Office 抽取、GBK 文本等回归用例。
- `ChildHeap390Test` / `OfficeTextTest` / `SyntaxStateTest` / `ConfigWhitelistTest` 挂进 `release.yml` 门禁。
- 版本 3.9.0 / BUILD_TAG 20261208.1。

**接口与页面体验梳理（同日第四轮）**
- 请求层统一超时：普通接口 30 秒，工程打开 / 搜索 / 文件读写 / Office / AI 等长任务 10 分钟；`AbortController` 覆盖到响应体读完，超时与连接失败都给出明确中文提示，不再让前端永远转圈。
- 配置写入白名单统一到 `Config.normalizeTheme/normalizeLang`：`DARK → dark`、`zh-tw → zh-TW`，`blink` / `xx-pirate` 之类脏值直接拒绝，不再写进 `config.properties`；API 与本地读取共用同一份规则。
- `/api/document/read` 把独立打开的本地文件也加入「最近打开」；响应直接带 `size`，右上角统计不用重复读磁盘。
- 查找 / 替换：行号改增量扫描，替换改为一次 `parts.join('')`，2000 处命中不再反复复制整段文本（旧实现是 O(n²)）；点击命中列表真正跳到对应行。
- 搜索 / 导航结果点开文件后 dispatch `cc-goto-line` 定位命中行；代码导航还先走 `/api/nav/line` 尽量落到声明行。Ctrl+G 直接按输入行号跳转，不再绕 `navLine` 取 `min` 反而跳回顶部。
- 保存全部改为单文件失败不影响其余文件，最后汇总错误；前端主题缺省从错误的 `dark` 改成与后端一致的 `light`；右上角统计 tooltip 区分「独立打开的本地文件」与工程文件。
- 回归：新增 `ConfigWhitelistTest`（10 项）与 HTTP 配置白名单端到端断言；`selfcheck` **37/37**，`vue-tsc` 与 `vite build` 全绿。

**AI 助手全面加固（同日第五轮）**
- **修复 SSE 只发 `open` 就断流**：`LocalApiServer.dispatch()` 的 `finally` 曾无条件 `ex.close()`，把后台线程持有的 SSE 通道提前关掉，前端永远等不到 `done`/`error`。现在 SSE 通道由 `SseSession` 自己关闭，普通接口仍照常收尾。
- **前端流式和停止生成**：SSE 改走后端注入的 `apiUrl`（Electron 打包后不再写死相对路径）；兼容 CRLF 数据帧和末帧无空行；新增 `delta` 事件先显示回复、工具调用即时展示；「停止生成」同时断开前端 `AbortController` 并调用 `/api/ai/cancel`，后端 `cancelFlag` 贯穿 `LlmClient` 读循环与工具循环，真正停得下来。
- **上下文与会话**：`AiService.trimHistory` 按 `aiCtxLimit` 裁剪历史，保留最近消息并插入压缩标记；前端只带最近 40 条；设置中心新增上下文上限（20k~2M）。新增 `/api/ai/sessions`、`/api/ai/session`、`/api/ai/session/delete`，落盘到 `workRoot/chats`，面板可切换/新建/删除/自动保存会话。
- **安全与体验**：完全权限发送前强制确认（与 system 提示词承诺一致）；`AI_TOOL_NAMES` 补齐 `read_office_document` / `read_text_file`（GUI 工具桥 17 项）；配置写入的 `baseUrl` 只接受 http(s)；AI 面板加复制回复、重试上一条、新会话、token 估算、模型提示和「去设置」入口。
- 回归：`AiService380Test` 扩展覆盖工具调用上限、长历史压缩、取消标志、会话 CRUD、SSE `open`/`error`；`selfcheck` **37/37**，`vue-tsc` 与 `vite build` 全绿。

**办公三件套与媒体展示修复（同日第六轮）**
- **修复独立文件打开后一片空白**：过去主区只看 `hasProject`，拖入 docx/png/mp4 时后端没有工程上下文，标签建好了却被欢迎页盖住。现在只要存在标签就显示标签页与内容区。
- **办公文档结构化展示**：新增 `/api/document/analyze` 与 `OfficeText.analyze()`，全流式解析 Word 段落/标题/表格/页眉脚注、Excel 工作表与单元格、PPT 幻灯片与备注、ODF/EPUB 章节；新增 `OfficeViewer.vue` 分区渲染，Excel 按工作表切换并分片加载（默认 200 行），不再是 Monaco 里一大坨纯文本。旧版二进制 `.doc/.xls/.ppt` 给出明确「请另存为」提示。
- **图片 / 音频 / 视频预览**：新增 `MediaTypes`、`/api/media/info`、`/api/media/file`（支持 HTTP Range 206 / 416、`Accept-Ranges`、正确 MIME 与中文文件名），新增 `MediaViewer.vue`：图片缩放/旋转/滚轮适应窗口，视频/音频原生播放器；媒体字节流不进前端内存，`<img>/<video>` 用 query token 通过鉴权。
- **统一内容路由**：`TabItem` 新增 `kind/mime/sourcePath/office/mediaUrl`；`App.vue` 按扩展名分派到 OfficeViewer / MediaViewer / CodeEditor / 反编译工程；办公与媒体只读禁止回写，状态栏编码下拉只对文本显示。
- **回归**：`OfficeTextTest` 扩展结构化断言；`ApiServer380Test` 覆盖 `/api/document/analyze`、媒体 MIME、Range 206/416；`selfcheck` **37/37**，`vue-tsc` 与 `vite build` 全绿。
- **同日补丁**：用户仍反馈打不开，追到两个交付链路问题——① Electron 文件选择框默认过滤器没列办公/媒体扩展名，文档选择器里根本看不到 docx/png/mp4；② `web/release` 里的 `app.asar` 与后端 jar 还是 12-06 旧包，界面跑的是旧代码。已补齐分组过滤器、修正 `build_electron.py` 写死 Node 路径导致打包失败的问题，并重新生成 `ClaudeChan-latest.exe/.msi`。
- **真实验收**：用生成的 docx/xlsx/pptx/png/mp4/mp3 样例在生产前端包中逐项打开：Word 段落/表格/页眉、Excel 双工作表、PPT 正文/备注、图片 1×1 实际加载、视频 640×360/5s 且跳到 3.5s 走 Range、音频 3s 正常加载。
- **桌面包同步固化为流程**（用户明确要求）：`tools/build_electron.py` 现在一条命令先清空 `web/release` 旧包、全量重建后端 jar、再 vite build 与 Electron 打包，最后校验 app.asar/jar/exe/msi 都为当次产物；旧程序占用文件时给出明确关闭提示。`tools/selfcheck.py` 新增「桌面包陈旧检查」门禁：app.asar 不能比 web/dist 旧，桌面包 jar 的 class 指纹必须与 dist jar 一致，`selfcheck` 现 **38/38**。

## 3.8.5 AI / MCP 接入更新（wxr 2026-12-06）

- **MCP 协议升级**：`tools/mcp/claude_chan_mcp.py` protocolVersion 升到 `2025-06-18`（兼容回协商 2025-03-26 / 2024-11-05），initialize 增加 instructions，tools/list 带 title 与 readOnlyHint 注解。
- **MCP 工具补全**：新增 `read_file`、`list_files`，工具总数 15 → 17，与内置 AI 工具目录对齐。
- **内置 AI 工具清单**：`/api/ai/tools` 与 AiBridge 目录同步为 15 项（12 只读 + 3 写操作），不再只报 9 项。
- **AI 设置常用模型**：新增一键填充（Claude Fable 5.2 / Opus 5.5 / Sonnet 5.5 / Haiku 5.5 / DeepSeek Chat），自动带出 API 地址与协议；模型名仍可手填。
- **操作说明**：AI 章节补充 MCP 接入位置。
- 版本 3.8.5 / BUILD_TAG 20261206.3。

## 3.8.4 安全加固（wxr 2026-12-06）

- **HTTP 桥接 CORS 收紧**：不再返回 `Access-Control-Allow-Origin: *`；仅允许 Electron 渲染进程（Origin: null）与本地 Vite dev server（localhost/127.0.0.1）。
- **/api/bootstrap 来源校验**：普通网页来源一律 403，避免本地 token 被任意网站读取；Electron 仍走 preload 注入，不依赖该接口。
- **文件路径约束**：`/api/file/read`、`/api/file/write`、`/api/file/save-as`、`/api/nav/line` 的 rel 拒绝绝对路径/盘符/`..` 回溯；写目标经 canonical 校验必须落在解包目录或反编译目录内。
- 版本 3.8.4 / BUILD_TAG 20261206.2。

## 3.8.3 基础功能补全（wxr 2026-12-06）

**Vue 版补齐日常工作流，界面重新分组；Swing 封存不变，登录动画/桌面图标/快捷方式未动。**

- **文件菜单补齐**：打开文件 / 打开文件夹拆分；保存、保存全部、另存为、最近打开、关闭当前、关闭全部、退出。
- **标签批量关闭**：标签右键关闭其他/左侧/右侧/全部，脏文件关闭前确认。
- **主题**：默认浅色；浅色/深色/极光三套（极光为深蓝+青色独立配色，含 Monaco 主题），切换立即持久化。
- **编码转换**：状态栏编码下拉（UTF-8/GBK/GB18030/UTF-16 等），按新编码重读；后端读写/另存为支持 encoding，自动探测 BOM/UTF-8/GBK。
- **代码导航**：补齐引用、调用者、继承入口；搜索/引用/导航返回 `.java` 与文件树 `.class` 自动归一，跳转不再报「找不到 class 文件」。
- **顶栏重做**：IDE 式文字菜单条 文件 / 工具 / 视图 / 帮助，主题并入视图（当前项带 ✓），右侧齿轮设置与 AI 助手。
- **操作说明**：设置中心新增「操作说明」页，8 节讲清各功能与快捷键；帮助菜单可直接定位。
- **视图菜单**：搜索/代码导航/历史面板开关，界面字号放大/缩小/重置（持久化）。
- **支持开发者**：设置内恢复收款码页。
- **导出回归**：文件 → 导出 Gradle 工程保持包目录结构，Android 工程自动补 Gradle 结构。
- **版本号**：Config.VERSION 3.8.3、BUILD_TAG 20261206.1；README/徽章/关于页同步。

## 3.8.2 稳定版收口（wxr 2026-12-05 16:50）

**决策：v3.8.2 定为稳定版，停止功能迭代。见 `STABLE.md`。**

- **新增 `STABLE.md`**：一份简短的「什么时候该改、什么时候别动」说明。核心三条改动条件：真影响干活的问题 / 环境变化导致不能用 / 明确想要且真会用的能力；其余（追新功能、改版本号、调颜色、凭想象加功能）一律不动。附改前检查清单与关键文件路径。
- **README 顶部加稳定版标记**：打开第一眼就看到 v3.8.2 已定版、停止迭代，并指向 `STABLE.md`。
- **清理仓库**：把 12 个未跟踪的本机调试产物（7 张调试截图 + 5 个硬编码本机路径的打包/推送脚本）移出仓库到 `D:\workbuddy-workspace\_cc_stable_backup\`，未删除；仓库现在只有入库文件，无临时残留。
- **源码封存**：新增 `archive/ClaudeChan-v3.8.2-source.zip`（10.2MB / 286 文件），按 git 入库清单打包的完整快照，含 `STABLE.md`，校验通过；不含 `.git` / 构建产物 / node_modules / 本机脚本。与老版 Swing 封存包并列。
- **不变项**：版本号仍为 3.8.2、构建号 20261205.1；登录动画、桌面图标、`ClaudeChan.lnk`、已发布的 GitHub Release 均未改动。
- **说明**：本次是文档与仓库整理，不涉及代码/构建变更，**不重新发版、不打新 tag**。

## 3.8.2 界面细节（wxr 2026-12-05 15:20）

**用户反馈两处观感问题：标题栏图标被裁成一条、查找框周围一片黑。**

- **标题栏图标不完整（真因：打包配置用了单尺寸 PNG 当 exe 图标）**：`electron-builder.config.json` 的 `win.icon` 原本指向 `../icons/claude_chan_256.png`，转换出的图标只有一个 256×256 尺寸；Windows 标题栏 16×16 的位置只画出图标顶部一条横边（截图实测约 9×2 像素）。现改为指向多尺寸 `../icons/claude_chan_v2.ico`（内含 16/32/48/64/128/256 六档），并在 `main.cjs` 的 `BrowserWindow` 上显式 `icon: claude_chan_window.ico` 兜底。图形与桌面快捷方式完全同一套，视觉不变，只是补全了小尺寸。实测标题栏已是完整的 16×16 头像。
- **菜单项没有图标（观感不完整）**：顶栏「菜单」按钮与 10 个下拉项全部补上图标——打开工程（文件夹）/ 保存全部（文件）/ 查找（放大镜）/ 替换（笔）/ 全文搜索（缩放）/ 代码导航（定位）/ 引擎参数（芯片）/ 导出 Gradle 工程（下载）/ 历史备份（时钟）/ 设置（齿轮），按钮本身也加了汉堡图标。`Menu` 图标以 `IconMenu` 名注册，避免与 HTML 原生 `<menu>` 标签冲突。实测 10 项全部命中 `.el-icon`。
- **查找框周围发黑、挡住代码（真因：el-dialog 默认带全屏深色遮罩）**：`FindReplaceDialog.vue` 改为非模态浮窗——`:modal="false"` 去掉黑色遮罩、`:trap-focus="false"` 不再抢键盘焦点、`draggable` 可拖动、`top="4vh"` 贴顶部。另加样式把遮罩层 `pointer-events` 设为 `none`、弹窗本身设为 `auto`，保证背后代码照常可点可改。实测遮罩背景为 `rgba(0,0,0,0)`、`pointer-events=none`，弹窗 `pointer-events=auto`。
- **版本号同步**：Config.VERSION 3.8.0 → 3.8.2、BUILD_TAG 20261204.2 → 20261205.1；README 横幅/徽章与 `dist/使用说明.md` 同步为 v3.8.2（2026-12-05）。CI 的 README 门禁按 `Config.VERSION` 校验，必须一致，否则发版直接失败。
- **验证方式**：`vite build`（2930 模块 / 36s）→ `electron-builder --dir`（8.5s，asar 17MB）→ 启动实测 + CDP 校验 + 截图确认：标题栏图标完整、菜单 10 项均有图标、查找浮窗无黑底且背景可交互。
- **不变项**：登录动画、桌面图标 `icons/claude_chan_v2.ico`、桌面快捷方式 `ClaudeChan.lnk` 均未改动。
- **注意**：本次仍只重建 `win-unpacked`；GitHub Release 上的 nsis / msi 安装包需重新发版才会带上这些改动。

## 3.8.1 修复（wxr 2026-12-05 14:50）

**两个用户可见问题：桌面图标点不开、左上角出现英文菜单。**

- **桌面快捷方式打不开（真因：手工构造的 lnk 文件损坏）**：`ClaudeChan.lnk` 只有 429 字节，是此前用纯字节拼接生成的，结构不完整。实测 `ShellExecute(lnk)` 返回 **5（拒绝访问）**，而直接启动 exe 返回 42（成功）——说明 exe 没问题，坏的是快捷方式本身。现改用系统标准接口（WScript.Shell）重建，1158 字节，`ShellExecute` 返回 42，双击可正常启动。旧文件备份在 `D:\workbuddy-workspace\_ClaudeChan.lnk.bak`。目标路径、图标（`icons/claude_chan_v2.ico`）、工作目录均保持不变。
- **左上角英文菜单（真因：Electron 默认原生菜单栏未移除）**：`web/electron/main.cjs` 里从未调用 `Menu.setApplicationMenu`，Electron 在 Windows 上会自动生成英文的 `File / Edit / View / Window / Help` 菜单栏，显示在窗口最左上角。现改为 `Menu.setApplicationMenu(null)` 直接置空——界面内已有自己的中文顶栏菜单，原生菜单栏纯属多余，移除不影响 Ctrl+C/V 等快捷键。
- **组件文案中英混杂（Element Plus 未指定语言包）**：`web/src/main.ts` 里 `app.use(ElementPlus)` 未传 `locale`，分页「Total」、表格「No Data」、日期选择器月份/星期等内置文案默认英文。现显式传入 `zhCn`（`element-plus/es/locale/lang/zh-cn`），与产品「默认全中文」一致。
- **验证**：重建 asar（16.7MB，含新 `main.cjs` 与中文前端）→ 启动实测：t=1s 登录动画、t=5s 主界面；截图确认左上角无英文菜单栏，界面全中文（菜单 / AI 助手 / 过滤文件 / 尚未打开文件 / 把文件拖进来就能开始）。登录动画与桌面图标未改动。
- **注意**：本次只重建了 `win-unpacked`（桌面快捷方式指向的运行目录）。GitHub Release 上的 nsis / msi 安装包仍是旧版，需要重新发版才会带上这两处修复。

## 3.8.0 界面定版（wxr 2026-12-04 20:45）

**决策：Vue 3 新界面为唯一正式界面，Swing 老界面封存。**

- **封存 Swing 老版**：老版可运行产物（exe / jar / sh / CLI / 使用说明 / lib 引擎）打包为 `archive/ClaudeChan-Swing-legacy-20261204.zip`，附封存说明。仅归档留念，不再维护、不再发布、不再提供更新。
- **文档口径统一**：README 与使用说明改为「Vue 3 唯一正式界面」；下载表格里 MSI 从「经典界面」改为「新界面」，并说明与 EXE 界面相同、仅安装格式不同；移除「偏好经典界面」入口。
- **CI 收口**：`release.yml` 的经典 Swing MSI job（`installer`）设 `if: false` 停用——它产出的 `ClaudeChan-latest.msi` 与 Vue 版同名，继续发布会互相覆盖。代码保留供追溯，去掉 `if: false` 即可恢复。现在对外发布的 Windows 安装包只有 Vue 版的 exe / msi / cross.zip。
- **不变项**：登录动画、桌面图标（`icons/claude_chan_v2.ico`）、桌面唯一快捷方式 `ClaudeChan.lnk` 均保持原样；已实测该快捷方式指向 Vue 版 exe。
- 验证：workflow 语法门禁 PASS（无重复键 / 无 Tab）；README 版本号门禁条件保留（v3.8.0 横幅 + 徽章）；封存包 9.5MB / 9 个条目齐全。

## 3.8.0（2026-12-04）「前端重写：Vue 3 + 后端桥接」

### 修复（同版本第四批）：CI 发版流水线三个断点

v3.8.0 首次跑 GitHub Actions 时，三个 job 里有三个失败，日志已逐条定位并修复：

- **`build` job 卡在核心测试门禁（真因：测试源码从未进过仓库）**：`.gitignore` 里有一行 `_test/`，把整个测试目录排除在仓库之外。v3.8.0 新增的 4 个测试源文件（`NavIndex370Test` / `UpdateChecker370Test` / `ApiServer380Test` / `AiService380Test`）本地写完就忘了入库，CI 上 javac 直接报 `file not found: _test/NavIndex370Test.java` 并以 exit code 2 中止。**更隐蔽的是**：`icons/` `lib/` `res/` `dist/` 里部分文件是历史 `git add -f` 强行入库的，所以「本地能跑」不等于「仓库里有」，光靠本地验证发现不了这类问题。现把 `_test/` 改成**白名单**（默认忽略、只放行 `*.java`），4 个测试源文件已入库。
- **`electron-installer` job 卡在 `npm ci`（真因：lock 文件与 package.json 不同步）**：`electron` 与 `electron-builder` 挪进 `devDependencies` 后，`web/package-lock.json` 仍是旧版（134 条依赖，electron / electron-builder / app-builder-lib / 7zip-bin 全部缺失），npm 直接报 `EUSAGE: Missing: electron@33.4.11 from lock file` 并退出。现已重新生成 lock（533 条），并显式 `npm ci --include=dev`——否则只装生产依赖，`electron-builder` 命令根本不存在。同时复用 npm 已下好的 Electron 运行时（`CC_ELECTRON_DIST`），省一次约 100MB 下载。
- **`installer` job 在非 tag 触发时挂在 `Package msi`（真因：MSI 版本号非法）**：MSI 的 ProductVersion 只接受「数字.数字.数字」，原代码在非 tag 场景填 `"manual"`，jpackage 直接跳过打包（`Version [manual] contains invalid component [manual]`），随后 `Get-ChildItem installer` 因目录不存在而报错。现改为从源码 `Config.VERSION` 取合法版本号兜底。

**新增防复发门禁**：

- `tools/ci_paths_check.py`：发版前核对 workflow 引用的每个路径是否真的已入库（当前 38 个路径全绿），缺失直接 exit 1。已接入 CI 作为 build job 的第一道关。
- `tools/check_workflow.py`：自写 YAML 子集解析器，检查 workflow 的重复键与 Tab 缩进。**同一个 `with:` 块里写两个 `path:` 时 YAML 后者覆盖前者，GitHub 直接返回 422，整个 workflow 起不来**，而且本地肉眼看不出来。刻意不依赖 PyYAML——它默认允许重复键并静默覆盖，反而查不出这类问题。已接入 CI。
- `tools/run_ci_tests.py`：本地按 CI 的完全相同顺序与参数跑 10 个核心测试，避免「本地过了 CI 挂了」。

### 新增

- **Vue 3 前端工程**（`web/`）：启动前端界面重写。后端 Java 逻辑**一行未改**，全部业务能力经新增的本地 HTTP 桥接层暴露给前端；界面代码由 13,493 行 Swing 重写为约 1,200 行 Vue 3 + Element Plus，菜单/对话框/表单观感由成熟组件库保证。
- **本地 HTTP 桥接层**（`core/http/LocalApiServer.java` + `ApiRoutes.java`）：基于 JDK 自带 `com.sun.net.httpserver`，**零第三方依赖**，不增加 jar 体积。21 个接口覆盖工程打开、文件树、读写、搜索、引用查找、代码导航、引擎切换、AI 对话、历史备份、书签、配置。仅监听 `127.0.0.1`，每次启动生成随机 token，业务请求须带 `X-CC-Token` 头，防止本机其它进程误调。
- **`--serve` 无界面服务模式**：`java -jar ClaudeChan.jar --serve --port=N` 只起桥接服务不开 Swing，启动后向 stdout 打印 `CC_API port=... token=...`，供 Electron 主进程解析。这是前后端解耦的接缝。
- **JSON 序列化器**（`core/Json.java`）：与既有 `MiniJson`（解析器）配套，零依赖，供桥接层构造响应体。
- **Electron 桌面壳**（`web/electron/`）：主进程负责拉起后端、注入基址与令牌、加载前端；preload 用 `contextBridge` 安全暴露 `window.__CC_API__`；不写任何业务逻辑。`electron-builder` 配置产出 NSIS + MSI 双安装包，安装到用户目录便于后续增量更新。
- **Monaco Editor 代码区**：替代 RSyntaxTextArea，语法高亮/查找/折叠能力更完整；**超过 4MB 的大文件自动切轻量只读视图**，避免编辑器卡死，保住「打开大 jar 不卡」的核心体验。
- **前端按需分包**：monaco 与 Element Plus 单独成 chunk，首屏只加载约 26KB 业务代码，编辑器按需再拉；monaco 语言包只注册实际用到的 8 种（java/xml/json/yaml/sql/css/js/shell），避免一次性引入 80+ 种语言。

### 修复 / 变更

- **i18n 转义方向错误（真 bug）**：中文基准包有 118 处写成 `\\n`，Java `Properties` 解析成字面反斜杠+n，导致**欢迎页整段挤成一行、满屏打印 `\n`**。英文包 119 处、中日韩包 7 处同病。已按语义分类精确修复（真换行 vs 需要显示字面转义符两种方向分别处理），并用真实 `java.util.Properties` 复核：欢迎页恢复真换行，`FindReplaceDialog.s2` 的正则转义说明仍正确显示为字面 `\n \r \t \0 \x`。
- **可编辑下拉框「看不见输入框」**：`ModernComboBoxUI` 的可编辑编辑器是 `BasicComboBoxEditor$BorderlessTextField`，无背景无边框，视觉上像只剩一根光标细线。现补齐背景、前景色、边框与最小宽度。
- **AI 助手对话区被锁**：根因是分隔条按「面板总高」算，而分隔条实际相对输入容器自身高度，参数面板展开后输入区被压成 0 高。现按容器实际高度重算，并在尺寸变化/参数面板开合后重算。
- **AI 助手默认关闭**：新增 `aiDockAutoOpen` 配置项，默认不自动展开，需显式开启才恢复展开状态。
- **查找/替换对话框观感**：五个页签的表单统一换成 `FormGrid` 栅格（标签列右对齐固定 96px、输入框统一 28px 高、选项区成行），按钮列加左分隔线并统一尺寸，窗口 700×470 → 760×520。

### 验证

- `ApiServer380Test` 13/13 全绿：真实打开 `lib/cfr-bcv.jar`（1302 个类，39ms），验证 token 校验、文件树、读文件、搜索、导航、引擎列表、404 路由。
- `--serve` 模式实测：端口探测、token 下发、接口全链路 curl 验证通过。
- Vue 前端 `vite build` 成功；产物分块符合预期（业务 26KB / vendor 90KB / element 949KB / monaco 4.7MB）。
- Java 全量编译 0 错误；`ApiServer380Test` 已加入 CI 门禁。

### 新增（同版本第三批）：AI 真实接入 · 设置中心 · 引擎面板 · 多语言

- **LLM 调用下沉到 core 层**（`core/LlmClient.java`）：把原先写在 Swing `AiChatPanel` 里的 HTTP 请求逻辑抽到 core，OpenAI 兼容 `/chat/completions` 与 Anthropic 官方 `/v1/messages` 双协议统一实现，Swing 与 Vue 共用同一份代码，避免两套行为跑偏。
- **AI 编排服务**（`core/AiService.java`）：system 提示词构造、`<tool>{...}</tool>` 工具调用循环、结果回喂、工具块折叠全部收敛到 core。工具目录按**请求级权限档**生成（仅本工具只读 / 完全访问），不再污染全局 `Config.aiScope`。
- **`/api/ai/chat` 真实可用**（`core/http/ApiRoutes.java`）：普通模式返回 `{ok, reply, tools[]}`；`stream:true` 走 SSE，事件类型 `open` / `tool` / `done` / `error`，工具调用过程与最终回复分别推送。**未配置 API Key 时优雅报错而不是 500**。
- **AI 配置读写接口**：`GET/POST /api/ai/config`，前端设置中心可直接填 API 地址、Key、模型、协议、默认权限档；**API Key 只回传掩码不回传明文**，Key 在后端仍是加密存储。
- **Vue 设置中心**（`web/src/components/SettingsDialog.vue`）：三个页签——界面（字号/整体缩放/编辑器字号/主题/语言）、AI 助手（API 地址/协议/Key/模型/默认权限）、关于。语言切换**立即生效**并写回后端配置。
- **Vue 引擎参数面板**（`web/src/components/EnginePanel.vue`）：预设（默认/快速/保真/混淆/自定义）、线程数、懒加载预取开关与数量、自定义引擎原始参数，与 Swing 侧 `EngineOptions` 同一套后端配置。
- **Vue 历史备份面板**（`web/src/components/HistoryPanel.vue`）：列出本工程被编辑过的文件，点击直达。
- **导出 Gradle 工程接口**（`POST /api/project/export`）：Vue 端菜单「导出 Gradle 工程」直连后端 `GradleExporter`。
- **Vue 多语言**：12 语言包（`web/src/locales/`），中文与英文为完整翻译，其余 10 种当前回退英文（缺 key 自动回退，不会显示空白）；生成脚本 `tools/gen_locales.py`。
- **全局快捷键**（Vue 侧）：Ctrl+F 查找、Ctrl+H 替换、Ctrl+G 跳行、Ctrl+S 保存全部、F12 代码导航，与 Swing 侧一致。

### 修复（同版本第三批）

- **Monaco worker 加载失败（会连带废掉高亮）**：不配 `MonacoEnvironment` 时 monaco 会去加载 `./node_modules/common/services/editorWebWorkerMain.js`，打包后该路径不存在 → 浏览器拒绝加载 → **Java 语法高亮、查找全部、代码折叠、类型提示全部失效**（界面看着正常，但功能是坏的）。现显式配置 5 个 worker（editor/json/css/html/ts）。踩坑记录：monaco 0.58 的 `package.json` exports 把 `"./*"` 映射到 `"./esm/vs/*.js"`，所以导入路径必须写 `monaco-editor/editor/editor.worker`（**不能**写 `monaco-editor/esm/vs/editor/editor.worker`，后者会被再拼一次前缀变成 `esm/vs/esm/vs/...`）；也不能用 `new URL(..., import.meta.url)`，Vite 会按组件目录解析成 `/src/components/monaco-editor/...`。
- **设置页/AI 面板 403**：`SettingsDialog` 与 `AiPanel` 挂载即请求 `/api/config`、`/api/ai/config`，此时应用启动流程尚未拿到 token，全部 403。现改为等 `store.ready` 后再拉配置。
- **刷新页面丢失工程上下文**：后端 `Session` 是常驻的，页面刷新后工程仍在，但前端不知道，界面显示"未打开文件"。现 `store.init()` 调 `/api/project/info` 探测并恢复；后端无工程时该接口返回空结果而非 500，`/api/project/tree` 同理。
- **Electron 启动时序**：原实现先建窗口再起后端，preload 拿不到基址与令牌，前端所有接口 403。现改为**先起后端、后建窗口**，preload 用 `ipcRenderer.sendSync` 同步取信息。
- **拖入文件取不到路径**：Electron ≥32 起 `File.path` 被移除，改用 `webUtils.getPathForFile`（preload 侧 `pathForFile`）。
- **内置 JRE 缺模块导致后端起不来**：jlink 时漏了 `jdk.httpserver`，运行时报 `NoClassDefFoundError: com/sun/net/httpserver/HttpHandler`。已在 JRE 模块列表补上（这是 HTTP 桥接层能跑的前提）。
- **查找对话框"区分大小写"文案与语义相反**：`ignoreCase=true` 实际含义是"忽略大小写"，文案写反了。

### 验证（同版本第三批）

- `AiService380Test` 25/25 全绿：system 提示词、权限档目录差异、工具块解析与折叠、OpenAI/Anthropic 响应解析、JSON 转义、未配置 Key 时优雅失败、`/api/ai/config` 读写与 Key 掩码、空消息报错。
- **真实浏览器截图验证**（`web/tools/shot_cdp.mjs`，走 Chrome DevTools Protocol，免 playwright 依赖）：欢迎页 / 打开工程 / 文件树 / 代码区 / AI 面板 / 查找对话框 / 菜单共 7 张截图，**控制台 0 错误**。
- Vue `vue-tsc --noEmit` 0 错误；`vite build` 成功，5 个 worker 独立产出。
- 内置精简 JRE（jlink，含 `jdk.httpserver`）实测可拉起后端并正常响应 `/api/ping`。
- 回归：`HistoryStoreTest` 20/20、`FormatDetectTest` 17/17、`I18nTest` 24/24、`HexTextTest` 21/21、`NavIndex370Test` 16/16、`UpdateChecker370Test` 27/27、`ApiServer380Test` 13/13、`AiService380Test` 25/25，合计 **163 项通过**。

### 验证（同版本第四批）

- 按 CI 完全相同的方式本地复跑：`javac` 编译 11 个测试源文件 **0 错误**（CI 之前就卡在这一步），11 个测试**全部通过**，合计 **204 项断言 0 失败**。
- `tools/ci_paths_check.py`：38 个 CI 引用路径全部确认已入库。
- `tools/check_workflow.py`：自测用例 **7/7 通过**（3 个真问题必须报出来：`with` 块两个 `path`、同 step 两个 `run`、`on` 块两个 `push`；4 个正常写法不得误报）。
- Vue `vue-tsc --noEmit` 0 错误；`vite build` 成功（2929 模块，25.5s）。
- `npm ci` 干跑通过，lock 与 package.json 完全同步。

### 说明

本版 Swing 界面**保留可用**，Vue 版作为并行通道继续开发，功能对齐后再切换默认入口；旧版安装包与 CLI 用法不受影响。

### 补充（同版本第四批）：Windows 安装包产出

- **Vue 3 版 Windows 安装包**（Electron 打包）：`ClaudeChan-latest.exe`（NSIS，安装向导式，可选安装目录）+ `ClaudeChan-latest.msi`，与 jpackage 版 MSI 并行产出。安装到用户目录（`%LOCALAPPDATA%`），后续可做增量更新；内置精简 JRE，**用户零 Java 环境也能用**；桌面与开始菜单快捷方式图标沿用原版，未改动登录动画与桌面图标。
- **asar 瘦身 150MB**：前端依赖（Vue / Element Plus / Monaco 等）已在 vite build 阶段静态编译进 `dist/`，运行时不需要 `node_modules`。原先 electron-builder 把整个 `node_modules` 打进 asar，安装包凭空多背 150MB。现把这些依赖移到 `devDependencies` 并在打包配置里显式 `!node_modules/**/*` 排除，asar 由 165MB → **16.5MB**，安装包 NSIS 由 157MB → **137MB**、MSI 由 165MB → **146MB**。
- **打包命名冲突修复**：electron-builder 中 `msi.artifactName` 会覆盖 `win.artifactName`，导致 NSIS 目标也被命名成 `.msi`，两个产物互相覆盖（NSIS exe 根本没生成）。现去掉 `msi.artifactName`，统一由 `${ext}` 决定：nsis→`.exe`、msi→`.msi`。
- **国内/离线环境打包三坑固化**：① npm `~/.npmrc` 里的 `proxy=` 会被透传给 app-builder，代理未启动时 Go 侧下载直接 `proxyconnect` 失败 → 打包时置 `NO_PROXY=*` 绕过；② `winCodeSign` / `nsis` 默认从 GitHub Release 下载，本机不通 → 改走 npmmirror 镜像（`ELECTRON_BUILDER_BINARIES_MIRROR`，**地址必须带结尾斜杠**，否则拼出 `...binarieswinCodeSign-2.6.0/...`）；③ app-builder 解压 `.7z` 依赖 `7za`，npm 自带的 `node_modules/7zip-bin/win/x64/7za.exe` 不在 PATH → 打包时补进 PATH。三个坑已封装进 `tools/build_electron.py`，一条命令可复现。
- **CI 新增 `electron-installer` job**（Windows）：独立构建 Vue 版 exe + msi 并附到 Release，与现有 `installer`（jpackage MSI）并行，互为补充。

### 验证（同版本第四批）

- 打包产物实测：`ClaudeChan-latest.exe` 137MB、`ClaudeChan-latest.msi` 146MB，`app.asar` 16.5MB。
- **打包后内置 JRE 真实拉起后端**：`resources/runtime/bin/java.exe -jar resources/app/ClaudeChan.jar --serve --port=17999` → 正常输出 `CC_API port=17999 token=...`，`/api/ping` 返回 `{"ok":true,"version":"3.8.0"}`。
- **打包后端真实反编译验证**：打开自身 `ClaudeChan.jar` → 960 个类 / 1079 个文件 / 274ms；`/api/file/read` 读出真实反编译源码；`/api/search` 命中 3 处；`/api/engine/options`、`/api/ai/tools`、`/api/config`、`/api/i18n` 全部正常。
- **token 鉴权验证**：错误 token 请求业务接口返回 **403**，`/api/bootstrap` 免鉴权仅用于前端初次取 token。
- 25 个 HTTP 接口全部注册可用（工程/文件/搜索/导航/引擎/AI/历史/配置/书签/导出）。

## 3.7.0（2026-12-04）「看懂速度：代码导航」

### 新增

- **方法调用跳转**：光标停在方法名上，Ctrl+点击或 F12 打开「定义」列表，跳转到该方法的声明行；右键「查找调用者」(Ctrl+Alt+H) 列出所有调用该方法的位置，点击即达。基于 class 字节码的 invoke 指令解析，无需反编译即可给出调用关系。
- **类继承导航**：右键「查看继承层级」(Ctrl+Alt+U) 展示当前类的父类链、实现的接口、子类与实现类，点击跳到对应源码。同包/同类候选优先排序。
- **导航结果对话框**：候选按类型用箭头/符号标注（← 调用者 / → 被调用 / ↑ 父类 / ◇ 接口 / ↓ 子类实现），支持输入过滤、双击或回车跳转、批量定位方法声明行。
- **常驻导航索引**：复用现有自研字节码解析器（BytecodeRefs / DependencyAnalyzer），按工程惰性构建一次，避免每次跳转重扫 class；切换工程自动重建。

### 修复 / 变更

- 方法声明行定位修正：单行方法体 `bar() { ... }` 以 `}` 结尾时不再漏判，正确区分声明行与调用行。
- 12 语言补齐代码导航 18 个文案 key（中文基准 + 其余语言英文兜底）。

### 验证

- NavIndex370Test 16/16、Gui370SmokeTest 14/14、真实 gson.jar E2E 8/8；i18n/格式/sniff/engine 回归全绿；全量编译 0 错误。

### 新增（同版本第二批）：应用内更新检查（低风险版）

- **启动时自动检查更新**：后台线程读取 GitHub latest release（24 小时一次，可在设置中心关闭），发现新版本弹提示框，显示「当前版本 → 最新版本」与本次更新说明，提供「去下载 / 跳过此版 / 稍后」。
- **只检查、不替换**：本版**不会自动下载或替换任何本地文件**，「去下载」仅用浏览器打开 Release 页，零破坏风险；网络异常/解析失败一律静默回退，不影响正常使用。
- **手动检查入口**：帮助菜单「检查更新...」与设置中心「关于」页「立即检查」按钮，随时手动触发（不受 24 小时开关限制）。
- **跳过此版本**：点「跳过此版」记录版本号，自动检查不再重复提示该版本。

## 3.6.0（2026-12-04）「协议识别、界面字号与体验整理」

### 新增

- **十六进制协议文本识别与转换**（工具菜单 → 十六进制协议文本转换，Ctrl+Shift+B）：串口调试/网络抓包/协议文档里「16进制显示」的内容（如 `0000: 48 45 4C 4C 4F ...`、`0x48 0x65`、`48-65-6C`、连续 `48656C6C6F`），一键按需解码成可读文本或反向编码，跟随状态栏编码（UTF-8/GBK/GB18030 等 12 项）。保守识别（≥4 字节且解析成功），普通英文/中文不会误判。带偏移前缀的报文按行正确剥离偏移，不再把 `0000:` 解成 ``。
- **全局界面字号与缩放**：设置中心 → 外观新增「界面字号」(12~22) 与「界面缩放」(80%~150%)，覆盖菜单/树/标签/表格/对话框，保存即时生效并持久化。代码字号（11~30）此前声明了却漏接进 UI，本版一并接回。
- **文件名与扩展名分色**：左侧树「打开的文件」节点文件名主体深色、`.后缀` 珊瑚色加粗，一眼区分格式；字号跟随全局设置。

### 修复 / 变更

- **Ctrl+F / Ctrl+H 无反应**：根因是加速器绑在菜单项，焦点位于树/表格/AI 面板时被组件自身输入映射吞掉。本版在根窗格 WHEN_IN_FOCUSED_WINDOW 层再注册一次全局绑定，任意焦点都能打开查找/替换对话框。
- **搜索菜单归类**：按「查找 → 替换 → 导航 → 工程级搜索」四组重排并加分隔线，功能一目了然。
- **查找对话框尺寸**：760×540 缩到 700×470，1366×850 屏占比 < 40%，不再遮挡代码区。
- **强制单实例**：实测双击两个 exe 只保留一个进程（第二个自动把请求交给主实例并激活窗口），本版加 E2E 断言固化该行为；打开动画/Splash/桌面图标一律未动。
- **源码注释规范化**：全部 67 个类补齐统一注释头——开发者 wxr、联系邮箱 2807660832@qq.com、更新时间、功能说明。
- 测试：HexText 单测 21 断言、HexConvert E2E 5 断言、Gui360 冒烟 11 断言，全套回归绿（核心 24 / GUI343 18 / GUI342 12 / Sniff 18 / EngineOptions 17 / Gui351 17）。

## 3.5.1（2026-12-04）「高亮分色与编码扩容」

### 修复

- **HTML/XML 整页黑的大问题**：代码高亮主题逐 token 上色时漏掉了 HTML/XML 专用的 `MARKUP_*` 系列 token 类型（标签定界、标签名、属性名、属性值、标签注释、DOCTYPE、HTML 实体等），这些 token 全部落成正文黑色，导致打开 html/xml 文件时整页不分色。现已全面补齐：
  - 标签定界 `< > </>` = 关键字蓝
  - 标签名 `div/span` = 类型紫
  - 属性名 `class/id` = 青色
  - 属性值 `"xxx"` = 字符串琥珀
  - 标签注释 / DOCTYPE / 处理指令 = 灰 / 珊瑚
  - HTML 实体 `&nbsp;` = 数字粉
- **其他基础 token 补色**：括号等分隔符（蓝）、C 系预处理指令 `#include`（珊瑚）、错误 token（红色醒目）、正则（字符串色）——xml/html/java/css/js/json 等基础格式全部合理分色，不止 HTML。

### 新增

- **编码切换扩容**：状态栏编码下拉从 8 项扩到 12 项，补 **Big5（繁中）**、**Shift_JIS（日文）**、**EUC-KR（韩文）**、**windows-1252（西欧）**。普通文本文件（html/xml/txt/csv 等）与反编译 java 一样：下拉选编码立即按新编码重载，保存也跟随所选编码，不破坏原文件。

### 说明

- 新增 GUI 冒烟 17 断言（MARKUP 九类 token 非正文色、四色互异、编码列表 12 项、中文文件名 .html 走 HTML 模式）；全套回归绿（核心 24 / GUI343 18 / GUI342 12 / 语法识别 18）。

## 3.5.0（2026-12-04）「引擎参数与批量反编译」

### 新增

- **引擎参数面板**：【引擎设置】改为双页签——路径页 + 参数页。参数名从 Fernflower 内核（java-decompiler.jar）常量池实测提取（`dgs/rbr/rsy/din/das/den/hdc/lit/bto/asc/udv/ump/fdi/iib/vac/ren/nns` 等 17 项），不是猜测；面板可选 5 套预设：
  - **默认**（与旧版逐字节一致，仅 `-dgs=1`，老用户零感知）
  - **极速**（关泛型签名/变量名恢复、开桥方法移除，追求大包出码最快）
  - **保真**（开断言/匿名类验证/finally 反内联，出码更像原始源码）
  - **混淆友好**（开容错/重命名/字面量原样，适合加固混淆包）
  - **自定义**（高级用户手写 `-dgs=1 -rbr=0` 参数串，完全接管）
- **并行进程数可调**：1~16 档或自动（CPU 核数-1，上限 8），Fernflower/CFR 批量反编译与 jadx `--threads-count` 统一遵守该设置。
- **CFR 参数串**：可填 `--comments false` 等附加参数。
- **单类批量预取**：点一个类时把同包的一批 class（默认 40 个，可调/可关）一起反编译——**JVM 冷启动 1~3 秒是"点开慢"的根源**，一次起 JVM 反编译一批，后续点同包类直接读缓存秒开。

### 修复 / 变更

- **改参数不生效的问题**：反编译缓存标签纳入引擎参数指纹（`EngineOptions.fingerprint`），保存新参数后旧产物自动失效重新反编译，不再"拉了参数没反应"。升级到 3.5.0 首次打开会重编一次（一次性）。
- 引擎设置对话框加参数预览（测试按钮显示当前 Fernflower 命令行参数），参数可见可查。
- 新增引擎参数单测 17 断言（预设/参数解析/指纹/线程边界/幂等）+ GUI 冒烟 6 断言；全套回归绿（核心 24 / GUI343 18 / GUI342 12 / 语法识别 18 / 参数 17 / GUI350 6），真实 Fernflower 反编译验证 default 与 fast 参数均能正常产出源码。

### 说明

- 未改 Fernflower 算法源码：源码需 JDK21 编译环境且兼容性风险高，本版采用"基于源码真实参数的调用层改造"（零兼容风险）。

## 3.4.3（2026-12-04）「优化AI助手」


### 新增

- **AI 停靠面板可拖宽**：主内容区与 AI 面板之间改为可拖动分隔条（JSplitPane），按住中间分隔条左右拖即可调整面板宽度，拖完自动记忆（`aiDockWidth`），重启后按记忆恢复；多余空间优先留给代码编辑区。
- **隐藏后右边缘 AI 标识条**：点「隐藏面板」收起后，主窗口右边缘保留醒目的「AI」竖排标识条（常驻不消失），点一下即可重新展开面板——不会再出现"收起来就找不到了"。
- **输入框可拉伸**：对话区与输入区之间新增垂直分隔条，拖动即可把输入框拉高/压低，高度同样记忆（`aiInputHeight`）、重启恢复；Ctrl+Enter 发送保持不变。
- **麦克风语音输入**：输入框旁新增 🎤 麦克风按钮，点击自动聚焦输入框并唤起 Windows 系统语音输入（Win+H），说话即转文字，零依赖不联网。
- **权限档常驻底部**：「当前软件目录 / 完全访问权限」权限选择从参数区挪到底部工具条常驻可见，切换权限一目了然（完全权限下写操作仍逐次弹确认）。

### 修复 / 变更

- **AI 面板 UI 全面重写**：头部精简为「标题 + 测试连接 + ⚙ 参数设置 + 隐藏面板」，API 端点/Key/模型/协议/目标文件收进可折叠参数面板（默认收起），会话切换行常驻头部（之前的对话记忆随手可切）；对话字号提升到 13，发送键用主题胶囊高亮样式。
- **桌面旧版本问题定位**：桌面快捷方式指向 `dist\ClaudeChan.exe` 本体，重新安装/更新 exe 后快捷方式无需改动即指向新版（语言乱码等旧问题随 v3.4.2/v3.4.3 一并根治）。
- 显隐状态恢复逻辑保持 v3.4.0 修复（以自身字段翻转，不用 `isVisible()`），启动时面板宽度、输入区高度、显隐状态一次性恢复。
- 新增 GUI 冒烟 18 断言（分栏拖宽记忆 / 边缘标识条显隐 / 二次打开组件复位 / 麦克风按钮 / 权限档 / 参数面板折叠 / 输入区高度记忆），本地回归全绿（GUI 30 项 / 滚轮 5 项 / 语法识别 18 项 / i18n 24 项 / 格式识别 17 项 / 历史备份 20 项 / exe 启动冒烟）。

## 3.4.2（2026-12-04）

### 修复

- **历史页左键绝不弹窗**：单击/双击/任意次点击历史版本一律只读预览，不再弹出「历史版本」处理对话框；废弃易误触发的 260ms 单双击区分计时器（快速点击/切换版本时会误弹窗）。还原 / 删除 / 打开所在位置等处理只走鼠标右键菜单。
- **语言子菜单韩文/越南文乱码**（한국어 显示 ????、Tiếng Việt 显示垃圾字形）：根因是全局菜单字体「Microsoft YaHei UI」为物理字体、没有 Swing 复合字体的字形回退，雅黑缺谚文与越南语扩展变音字形。新增按文本内容挑字体（`fontFor`）：含韩文谚文 / 越南语等扩展拉丁字符的菜单项与下拉项自动切换逻辑复合字体 Dialog（自动回退 Malgun Gothic / Arial 等），其余保持雅黑观感；菜单与下拉渲染器统一生效。
- **查找替换对话框输入框塌缩**（查找 / 替换 / 文件查找 / 工程中查找 / 标记 五个页签）：查找目标、替换为、目录等可编辑下拉在搜索历史为空时塌缩成箭头宽度，"..." 浏览按钮被挤换行，整个布局看似损坏。已给全部 8 个输入框与文件类型下拉设足首选宽度（260~480px），无历史记录也保持完整布局。

### 变更

- 新增 GUI 冒烟 12 断言（语言菜单字体回退逐项断言 + 查找对话框 8 输入框宽度），本地回归 7 套件全绿（GUI 冒烟 14 项 / 滚轮 5 项 / 语法识别 18 项 / i18n 24 项 / 格式识别 17 项 / CLI 冒烟）。

## 3.4.1（2026-12-04）

### 新增

- **代码区字号设置**：设置中心外观页新增「代码字号」（11~30），保存后立即应用到所有已开页签（含行号槽），新开页签与重启后自动按配置生效；Ctrl+滚轮缩放保留，仍可与设置互补微调。
- **语法高亮内容兜底识别**：扩展名判不出格式时按文件内容特征自动识别——HTML（doctype/html 标签）、XML（声明头/命名空间/AndroidManifest）、Java（package/class 声明/@Override）、JSON（`"key":` 形态）、SQL（select/insert/create 等语句头）、Properties（key=value 全行形态）、Shell（shebang）、C 系（预处理指令）；无扩展名/生僻扩展名的文件也能正确分色。
- **HTML 独立高亮模式**：`.html/.htm/.xhtml` 从 XML 模式拆出，改用 RSyntaxTextArea 专用 HTML 分词器，标签/属性/文本分色更准确。

### 修复

- **代码区鼠标滚轮滚动失效的大 bug**：实测滚轮事件以代码编辑组件（RSyntaxTextArea）为事件源时不会冒泡到滚动容器的滚轮处理器，导致拖入文件后上下滚轮毫无反应；修复为滚轮监听内显式驱动滚动条（普通滚轮=纵向、Shift+滚轮=横向），任何事件链路下必滚。已新增 5 断言滚轮自动化冒烟（真实滚轮下滚/上滚 + 三种事件源直发）验证。
- **v3.4.0 语言持久化三处半成品**（"改完下次点开就没"）：① 配置加载白名单仍只有 4 种语言，fr/de/es/pt/it/ru/vi/zh-TW 重启会被重置回简体中文；② 设置中心语言下拉读取只映射 4 种语言；③ 设置中心保存语言只识别 (en)/(ja)/(ko) 结尾，选其它语言保存实际切回中文。三处全部改为 12 语言全表映射，语言代码忽略大小写并统一规范写法（zh-tw → zh-TW），存盘同步规范化。
- 测试抓出 `Config` 静态初始化顺序 NPE：语言白名单数组声明在单例之后导致启动即崩，已调整声明顺序。

### 变更

- 代码字号与滚动相关自动化测试新增：滚轮冒烟 5 断言、语法识别/配置持久化 18 断言，本地回归全绿（GUI 冒烟 14 项 / 格式识别 17 项 / i18n 24 项）。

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


### 同版本第五批：跨平台引擎探测（wxr 2026-12-04）

CI `build` job 反复失败在 `/api/search` 500「未找到 Fernflower 内核」。真正的根因不是路径分隔符，而是 `Config.detectEngineJava()` 只找 `java.home/bin/java.exe`——Linux runner 上只有 `java`，于是 `engineJava=null`，CFR / Fernflower 双双判定不可用，回退链直接断掉。

改动：
- `Config.detectEngineJava()`：跨 Windows / Linux / macOS 找 `java.exe` 与 `java`，兼容 JRE 布局与 `JAVA_HOME`。
- `Config.findInLib()`：用 `File` 分段探测 lib 目录；顺带修掉 `new File(appDir, "..", "lib")` 这个三参数编译错误（`File` 没有该构造）。
- `ApiRoutes.Session.currentEngine()`：默认引擎不可用时回退 CFR → jadx，不再硬用 Fernflower。
- `ExternalEditor.detect()`：LOCALAPPDATA 路径分段拼接。
- 新增 `_test/ConfigPath380Test.java`：锁定跨平台路径与引擎回退回归。
- `tools/run_ci_tests.py`：补上后端重新编译（之前只编译测试，改了 src 也在跑旧 class，是排查踩的最大坑）。
- `release.yml`：核心测试门禁纳入 `ConfigPath380Test`；`ci_paths_check.py` REQUIRED 同步。

验证：本地按 CI 同参数 **11 个测试全部通过，204 项断言 0 失败**；workflow 语法门禁 0 错误、重复键自测 7/7、路径核对 38 项已入库。


### 同版本第六批：桌面 exe 构建号可见（wxr 2026-12-04 18:05）

用户反馈「桌面快捷方式点开看着没变化」。实跑验证：exe 一直是最新（17:52 重打包，
内嵌 jar 含 findInLib / findJavaInHome / currentEngine），真正原因是这批修复全是
CI / 跨平台后端逻辑，**界面零改动，标题栏也只有 v3.8.0**，肉眼无法判断新旧。

改动：
- `Config.BUILD_TAG = "20261204.2"`：标题栏与「关于」弹窗显示 `[build ...]`。
- 重新打包桌面 exe（77 源文件全量重编 → jar → launch4j exe）。
- 实测窗口标题：`Claude 大小姐反编译工坊 v3.8.0  [build 20261204.2]`。

以后每次重打包桌面 exe 更新 BUILD_TAG，用户一眼即可确认是不是最新版。


### 同版本第七批：保留登录动画 + 恢复桌面唯一图标（wxr 2026-12-04 19:37）

用户反馈「桌面没有新版啊，不是说了新版图标和登录动画保留」。核对发现两个疏漏：
1. 之前建的一堆调试图标（Vue新版 / 旧版Swing / 备份）把桌面搞乱，真正原名的
   `ClaudeChan.lnk` 一度缺失；且手工拼的 396 字节 lnk 缺 LinkInfo，Windows 无法解析目标。
2. 登录动画（Swing 版 Splash.java：Claude 形象 + 星屑 + 进度条，2.6 秒淡出）
   在 Vue/Electron 重写时丢了——用户明确要求保留。

改动：
- 新增 `web/electron/splash.html`：把 Swing Splash 动画 1:1 移植到 Electron
  （coral-light 配色 + 头像 + 星屑 + 阶段文字 + ease 进度条）。
- `web/electron/main.cjs`：启动时先播动画，`cc-splash-done` 后淡出再开主窗口；
  修复「先 destroy 唯一窗口触发 window-all-closed → app.quit 导致主窗口被关」的顺序 bug。
- `web/electron/claude_chan_256.png`：动画头像随 asar 打包。
- `tools/restore_desktop_icon.py`：纯 Python 构造带 LinkInfo 的合法 lnk，
  恢复桌面唯一 `ClaudeChan.lnk` → Vue exe，图标仍用 icons/claude_chan_v2.ico（未变）。
- 清理调试期间多建的图标，桌面只剩一个 `ClaudeChan.lnk`。

验证：实测双击后 t=1s 显示「启动动画」窗口，t=4.5s 切到 Vue 主界面（截图确认），
桌面图标名与图标文件均保持原样。
