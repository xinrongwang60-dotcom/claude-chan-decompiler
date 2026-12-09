# ClaudeChan 反编译工坊 · VS Code 扩展

把 ClaudeChan 的反编译与安全审计能力直接搬进 VS Code：在资源管理器里右键一个 `jar` / `apk` / `dex`，就能反编译、审计、解读，不用切窗口。

> 扩展本身不重复实现反编译逻辑，所有能力都调用 ClaudeChan CLI（`--audit` / `--decompile` / `--explain` / `--search`）。
> 因此 GUI、CLI、MCP、IDE 四端行为始终一致。

## 安装

1. 先装好 ClaudeChan 桌面端（自带 CLI），或从仓库取 `ClaudeChanCLI.bat` / `claudechan-cli`。
2. 安装扩展：`code --install-extension claudechan-decompiler-3.17.0.vsix`
3. 首次使用若没自动找到 CLI，会提示你选择路径（只需选一次，之后写进全局配置）。

也可以手动配置：

| 配置项 | 说明 |
|---|---|
| `claudechan.cliPath` | CLI 绝对路径，留空则自动查找 |
| `claudechan.guiPath` | 桌面端可执行文件路径，用于「在桌面端打开」 |
| `claudechan.auditFailOn` | 审计到该级别时写入「问题」面板（off / critical / high / medium） |
| `claudechan.autoAuditOnOpen` | 打开包文件时自动审计（默认关，大包会慢几秒） |

## 命令

| 命令 | 触发位置 | 作用 |
|---|---|---|
| `ClaudeChan: 一键安全审计` | 资源管理器右键 / 状态栏 | 14 类规则扫描，出评分与修复建议 |
| `ClaudeChan: 审计当前文件` | 编辑器标题右键 | 对当前 jar/apk 直接审计 |
| `ClaudeChan: 反编译到工作区` | 资源管理器右键 | 整包反编译到指定目录，完成后可一键打开 |
| `ClaudeChan: 解读类 / 入口分析` | 命令面板 | 输入类名，输出声明/方法/调用/字符串 |
| `ClaudeChan: 搜索包内代码` | 命令面板 | 字节码级全文搜索 |
| `ClaudeChan: 在桌面端打开` | 资源管理器右键 | 用桌面 GUI 打开该包 |
| `ClaudeChan: 设置 CLI 路径` | 命令面板 | 手动指定 CLI |

## 审计报告

审计结果在侧边 WebView 里展示：风险评分环、严重度分布、逐条证据（敏感值已脱敏）、修复建议、第三方依赖清单。

底部三个动作：

- **复制 AI 提示词** —— 把报告 + 分析要求拼成一段提示词，粘到 Claude / GPT / 本地模型即可继续深挖。
- **导出报告** —— 存成 Markdown，可直接进 PR 描述或安全工单。
- **重新扫描** —— 改完代码再跑一次。

把 `claudechan.auditFailOn` 设为 `high`，高危项会同时出现在 VS Code 的「问题」面板，方便和既有检查流程合并。

## 从源码构建

```bash
cd plugins/vscode
npm install
npm run compile
npx @vscode/vsce package --no-dependencies
```

产物：`claudechan-decompiler-<version>.vsix`。

## 已知限制

- 反编译大包（200MB+ fat jar）耗时较长，进度以通知形式展示，可取消。
- `--explain` / `--search` 的输出走「输出」面板，暂未做源码跳转（后续版本计划接 `TextDocumentContentProvider` 直接打开反编译结果）。
