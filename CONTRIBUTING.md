# 参与贡献 · Contributing

感谢你愿意为 **Claude 大小姐反编译工坊（ClaudeChan Decompiler）** 做贡献。本文说明开发环境、构建、测试与提交规范，帮助你的改动顺利合入。

## 目录

- [行为准则](#行为准则)
- [开发环境](#开发环境)
- [项目结构](#项目结构)
- [构建与运行](#构建与运行)
- [测试](#测试)
- [代码规范](#代码规范)
- [提交与 PR](#提交与-pr)
- [版本号同步（重要）](#版本号同步重要)

## 行为准则

- 尊重、务实、对事不对人。
- 提交前请先搜索是否已有相关 issue / PR，避免重复。
- 报告 bug 请附：操作系统、版本号、复现步骤、期望结果、实际结果（有截图更好）。

## 开发环境

| 依赖 | 版本 | 说明 |
|---|---|---|
| JDK | **8**（编译）/ **21**（jlink 打包 JRE） | 源码以 `-source 1.8 -target 1.8` 编译 |
| Node.js | **22.x** | 前端与 Electron |
| Python | **3.8+** | 本地门禁脚本（`tools/selfcheck.py`） |
| Git | 任意较新版本 | — |

> Windows 上 Maven 的 `sh` 脚本可能损坏，本项目**不使用 Maven**，直接用 `javac` + `jar` 构建。

## 项目结构

```
src/cn/wxr/decompiler/     后端 Java（core / engine / ui 三层）
  core/                    业务核心：反编译、格式识别、历史、AI、HTTP 桥接
  core/http/               LocalApiServer + ApiRoutes（59 个接口）
  engine/                  Fernflower / CFR / jadx 引擎封装
  ui/                      Swing 老界面（已封存，不再维护）
web/                       前端 + Electron
  src/                     Vue 3 + TS（组件、stores、api）
  electron/                主进程、preload、启动参数解析
  release/                 打包产物（不入库）
_test/                     测试源码（只放行 *.java，其余为生成产物）
tools/                     构建、门禁、发布脚本
```

## 构建与运行

### 后端 jar

```bash
mkdir -p build dist/lib
find src -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 1.8 -target 1.8 -g -nowarn \
      -cp lib/rsyntaxtextarea.jar -d build @build/sources.txt
cp -r res build/ 2>/dev/null; cp lib/rsyntaxtextarea.jar build/ 2>/dev/null
jar cfe dist/ClaudeChan.jar cn.wxr.decompiler.Main -C build .
```

或直接 `python tools/build_jar.py`（若存在）。

### 前端开发

```bash
cd web
npm ci --include=dev
npm run dev            # Vite 开发服务器
npm run typecheck      # 类型检查
npm run build          # 类型检查 + 生产构建
```

### 桌面应用

```bash
cd web
npm run electron:build # 构建安装包（需先构建后端 jar）
```

## 测试

**提交前必须全绿**：

```bash
# 1) 一键本地门禁（61 项，含后端编译、接口、格式、UI 契约等）
python tools/selfcheck.py

# 2) CI 同款测试集
python tools/run_ci_tests.py

# 3) 前端类型检查
cd web && npm run typecheck

# 4) 前端单元测试
cd web && npm test
```

新增功能请同步补测试：
- 后端核心逻辑 → 在 `_test/` 加 `XxxTest.java`（`public static void main` 风格），并登记到 `tools/run_ci_tests.py` 与 CI workflow。
- 前端纯逻辑（stores / api / utils）→ 在 `web/src/**/*.test.ts` 加 Vitest 用例。

## 代码规范

- **Java**：4 空格缩进，UTF-8，类/方法写简短中文注释说明"为什么"而非"做什么"。避免新增无注释的空 `catch`；确实要忽略请注明原因。
- **前端**：2 空格缩进，TypeScript，组件用 `<script setup lang="ts">`。避免 `as any`，必要时加注释说明。
- **国际化**：所有面向用户的文案走 i18n（`web/src/locales/*.ts` 与 `res/i18n/*.properties`），不要硬编码中文。
- **不引入不必要的第三方依赖**：后端刻意保持零第三方依赖（仅 `com.sun.net.httpserver`），前端依赖也很克制，新增前请说明必要性。

## 提交与 PR

- 一个 PR 只做一件事，标题用 `feat:` / `fix:` / `perf:` / `docs:` / `refactor:` / `test:` / `chore:` 前缀。
- 提交信息写清楚动机与影响面。
- PR 描述请附：改动点、验证方式（跑了哪些测试）、截图（UI 改动）。
- 涉及界面的改动请附亮/暗主题截图。

## 版本号同步（重要）

本项目的版本号分布在多处，**改版本必须同步全部**，否则 CI 的版本一致性门禁会失败：

| 位置 | 字段 |
|---|---|
| `src/cn/wxr/decompiler/core/Config.java` | `VERSION`、`BUILD_TAG` |
| `tools/mcp/claude_chan_mcp.py` | `SERVER_VERSION` |
| `web/package.json` / `web/package-lock.json` | `version` |
| `README.md` | 顶部横幅、徽章、下载段 |
| `STABLE.md` / `AI_TOOLS.md` | 版本标注 |
| `CHANGELOG.md` | 新增对应条目 |

`python tools/selfcheck.py` 会校验其中多项一致性。

---

有问题欢迎开 issue 讨论，也可以直接提 PR。再次感谢！
