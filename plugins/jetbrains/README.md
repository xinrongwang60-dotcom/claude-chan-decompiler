# ClaudeChan 反编译工坊 · JetBrains 插件

在 IntelliJ IDEA / Android Studio / WebStorm 里右键一个 `jar` / `apk` / `dex`，直接安全审计或反编译。

> 插件不重复实现反编译逻辑，全部调用 ClaudeChan CLI（`--audit` / `--decompile`），
> 因此与桌面端 GUI、MCP、VS Code 扩展行为完全一致。

## 两种用法

### 方式一：直接导入外部工具（不用编译，30 秒搞定）

1. 打开 `Settings → Tools → External Tools`
2. 点左上角 **导入** 图标，选择 `external-tools/ClaudeChan-tools.xml`
3. 把每条工具的 `COMMAND` 改成你机器上 `ClaudeChanCLI.bat` 的真实路径
4. 在项目树里右键 `jar`/`apk` → `External Tools → ClaudeChan 安全审计`

已内置三条：安全审计、反编译到目录、依赖分析。

### 方式二：编译安装插件（有设置界面与结果窗口）

需要 **JDK 17+** 与网络（首次构建会下载 IntelliJ Platform SDK，约 1GB）。

```bash
cd plugins/jetbrains

# 没有 gradle 的话先用 wrapper（首次需要联网下载 gradle）
gradle wrapper --gradle-version 8.5

# 构建插件 zip
./gradlew buildPlugin
# Windows: gradlew.bat buildPlugin

# 产物
# build/distributions/claudechan-jetbrains-3.17.0.zip
```

安装：`Settings → Plugins → 齿轮 → Install Plugin from Disk…` 选择上面的 zip。

调试运行：`./gradlew runIde` 会启动一个带插件的沙箱 IDE。

## 功能

| 动作 | 位置 | 说明 |
|---|---|---|
| ClaudeChan: 一键安全审计 | 项目树右键 / Tools 菜单 | 14 类规则，出评分 + 证据 + 修复建议，可复制 Markdown / 导出报告 |
| ClaudeChan: 反编译到目录 | 项目树右键 | 整包反编译，完成后自动刷新 VFS |
| ClaudeChan: 在桌面端打开 | 项目树右键 | 需要完整 GUI 时交给桌面端 |

设置项（`Settings → Tools → ClaudeChan`）：

- **CLI 路径** —— 留空则自动在常见安装目录查找
- **桌面端路径** —— 用于「在桌面端打开」
- **审计提醒级别** —— `off` / `critical` / `high` / `medium`，命中时弹提醒

## 实现说明

- `ClaudeChanCli.kt`：进程调用封装。`stderr` 单独线程读取，避免大输出时缓冲区写满导致死锁；带超时保护。
- `MiniJson.kt`：自带 60 行 JSON 解析。**刻意不引第三方库**——IntelliJ 平台对插件可见的库随版本变化，Gson 曾在部分版本被内部化，自带解析能保证任何版本都能编译。
- `AuditDialog.kt`：`JEditorPane` 只认 HTML 3.2，所以版式全部用 `<table>` 实现，颜色内联，亮暗主题都能看。
- `Actions.kt`：IO 全在 `executeOnPooledThread`，结果回 `invokeLater`，不在 EDT 上阻塞。

## 兼容性

- `since-build 233`（2023.3）起，`until-build` 不设上限，跟随平台升级。
- 只用 `AnAction` / `Messages` / `FileChooser` / `PersistentStateComponent` / `Configurable` 这些长期稳定的 API。

## 已知限制

- 审计结果窗口是 Swing HTML，不支持折叠交互（VS Code 版是 WebView，交互更丰富）。
- 反编译大包时 IDE 不阻塞，但结果要等命令结束才展示（未做流式进度）。
