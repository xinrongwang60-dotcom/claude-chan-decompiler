# 稳定版说明

> 维护者：wxr ｜ 邮箱：2807660832@qq.com ｜ 定版时间：2026-12-05 ｜ 当前版本：v3.17.1（2026-12-10 迭代）

这份文件只有一个目的：**说清楚什么时候该动这个项目，什么时候别动。**

## 当前状态

- v3.17.1 为当前版本（v3.17.0 的功能面不变，只补国际化与 Vue 3.5 API 现代化），Vue 3 界面是唯一正式入口，Swing 老版已打包封存，不再维护。v3.8.2 的稳定策略仍适用：优先修实际影响使用的问题，不为“看起来该有”而加功能。
- 桌面只有一个 `ClaudeChan.lnk`，指向 Vue 版 exe；图标 `claude_chan_v2.ico` 与登录动画是产品约定，**任何改动都不能动这两样**。
- 对外只发 Vue 版安装包：exe / msi / cross.zip，固定直链 `ClaudeChan-latest.*` 指向最新版。
- 已验证可用：反编译、搜索替换、代码导航、一键导出 Gradle 工程、热修补回写、AI 助手、历史备份。日常够用。

## 什么情况下才该改

只有这三种情况值得动手：

1. **真影响干活的问题** —— 你实际使用中反复被同一个问题卡住，不是"觉得可能有问题"。
2. **环境变了导致不能用** —— 系统升级、Java/JRE 变化、GitHub Actions 规则变化，导致构建或运行挂掉。
3. **你明确想要某个新能力，并且会用** —— 想清楚"我每周会用几次"，答案小于一次就别做。

## 什么情况下别动

- 只是因为看到别人项目有新功能，觉得"我们是不是也该有"。
- 单纯想改版本号、改日志措辞、调界面颜色这类没有实际收益的改动。
- 凭想象加功能——加完大概率闲置，还会带来新的维护负担。

## 真要改之前，按顺序做

1. 先读 `CHANGELOG.md` 顶部，确认上一版做了什么、哪些坑踩过。
2. 在 `D:\workbuddy-workspace\` 下建任务目录写清楚目标，不要直接在仓库里试。
3. 改完跑本地门禁：
   - `python tools/check_workflow.py`
   - `python tools/ci_paths_check.py`
   - 若改了 `Config.VERSION`，必须同步 README 横幅 + 徽章（CI 会按版本号校验）。
4. 改了 Java 源码就要重编译 jar（`build.bat` 或等价脚本），并同步到
   `web/release/win-unpacked/resources/app/ClaudeChan.jar`。
5. 启动实测：登录动画 → 主界面 → 菜单 → 查找框，确认图标和动画没变。
6. 发版：打 tag 推 GitHub，等 CI 全绿再对外说。注释一律带 `wxr / 日期 / 功能 / 2807660832@qq.com`。

## 文件都在哪

| 用途 | 位置 |
|---|---|
| 源码 | `src/`、`web/src/`、`web/electron/` |
| 本机可运行版 | `web/release/win-unpacked/ClaudeChan.exe`（桌面快捷方式指向它） |
| 正式安装包 | GitHub Releases v3.17.1 |
| 封存的老版 | `archive/ClaudeChan-Swing-legacy-20261204.zip` |
| 源码封存包 | `archive/ClaudeChan-v3.8.2-source.zip`（v3.8.2 快照） |
| 本机调试脚本备份 | `D:\workbuddy-workspace\_cc_stable_backup\` |
| 发版流水线 | `.github/workflows/release.yml` |

## 一句话

**能用就别改。** 真要改，先问自己"这个月我遇到过几次"，答案少于两次就关掉编辑器去干活。
