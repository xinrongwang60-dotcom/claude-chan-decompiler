# Vue 3 前端（v3.8.0 重写）

Claude 大小姐反编译工坊 · 前端部分。

开发者：wxr ｜ 联系邮箱：2807660832@qq.com ｜ 2026-12-04

---

## 这是什么

v3.8.0 启动的前端重写。**后端 Java 逻辑一行没改**，全部业务能力通过
新增的本地 HTTP 桥接层（`core/http/LocalApiServer.java` + `ApiRoutes.java`）
暴露给前端调用；前端用 Vue 3 + Element Plus 重写，替代原来 13,493 行的
Swing 界面代码。

| | 旧版（Swing） | 新版（Vue 3） |
|---|---|---|
| 界面代码 | `src/cn/wxr/decompiler/ui/` 25 个类 / 13,493 行 | `web/src/` 约 1,200 行 |
| 组件库 | 手写 `ModernUI` / `ModernComboBoxUI` | Element Plus |
| 代码编辑器 | RSyntaxTextArea | Monaco Editor |
| 菜单 | 8 个顶级 JMenu 手工维护 | Element Plus Menu，声明式 |
| 状态管理 | 散落在 MainFrame 字段 | Pinia |
| 多语言 | Java properties + I18n | vue-i18n（前端侧待接） |
| 对接方式 | 直接调 Java 方法 | 本地 HTTP + token |

## 目录

```
web/
├─ electron/
│  ├─ main.ts              Electron 主进程：拉起后端、注入基址与令牌
│  ├─ backend.ts            后端启动器（spawn 内置 JRE + jar --serve）
│  └─ preload.cjs           预加载：暴露 window.__CC_API__
├─ src/
│  ├─ api/client.ts         API 客户端（类型化封装）
│  ├─ stores/app.ts         Pinia 全局状态
│  ├─ components/
│  │  ├─ FileTree.vue       文件树（按包分组、后缀分色）
│  │  ├─ CodeEditor.vue     Monaco 代码区（大文件降级）
│  │  ├─ FindReplaceDialog.vue  查找替换（用户重点反馈的组件）
│  │  ├─ SearchPanel.vue    全文搜索
│  │  ├─ NavPanel.vue       代码导航
│  │  └─ AiPanel.vue        AI 助手（默认关闭）
│  ├─ App.vue               主界面骨架
│  └─ main.ts               入口
├─ tools/shot_web.mjs       Playwright 截图脚本（视觉验证用）
└─ vite.config.ts           构建配置（含 /api 代理与分包）
```

## 本地开发

### 1. 起后端

```bash
java -jar dist/ClaudeChan.jar --serve --port=17870
```

输出形如：

```
CC_API port=17870 token=1-7eb317257fc83f3d
```

### 2. 起前端

```bash
cd web
npm install
npm run dev
```

浏览器打开 `http://127.0.0.1:5180/`。

`/api` 请求由 Vite 代理转发到后端，端口在 `web/.env` 的 `CC_API_PORT` 里配。

## 构建

```bash
npm run build          # 类型检查 + 产物到 web/dist
npm run electron:build # 打包 Windows 安装包（NSIS + MSI）
```

产物在 `web/release/`。

## 与后端的约定

### 鉴权

后端每次启动生成随机 token。业务接口都要带 `X-CC-Token` 头：

```
X-CC-Token: 1-7eb317257fc83f3d
```

`/api/ping` 与 `/api/bootstrap` 不需要 token（bootstrap 用来拿 token）。
Electron 环境下由 preload 注入 `window.__CC_API__`，前端代码不感知 token。

### 已开放的接口

| 接口 | 方法 | 说明 |
|---|---|---|
| `/api/ping` | GET | 存活探测 + 版本号 |
| `/api/bootstrap` | GET | 取 token |
| `/api/project/open` | POST | 打开工程（path） |
| `/api/project/tree` | GET | 文件树 |
| `/api/project/info` | GET | 工程信息 |
| `/api/file/read` | GET | 读文件（自动触发反编译） |
| `/api/file/write` | POST | 写文件 |
| `/api/search` | GET | 全文搜索 |
| `/api/search/references` | GET | 查找引用 |
| `/api/nav/methods` | GET | 方法定义查找 |
| `/api/nav/classes` | GET | 类查找 |
| `/api/nav/callers` | GET | 查找调用者 |
| `/api/nav/hierarchy` | GET | 继承层级 |
| `/api/nav/line` | GET | 定位方法所在行 |
| `/api/engine/list` | GET | 引擎与预设列表 |
| `/api/engine/use` | POST | 切换引擎 |
| `/api/ai/chat` | POST | AI 对话（SSE 流式） |
| `/api/ai/tools` | GET | AI 工具清单 |
| `/api/history/list` | GET | 已修改文件 |
| `/api/bookmarks` | GET | 书签 |
| `/api/config` | GET | 配置（版本/语言/字号/主题） |
| `/api/i18n` | GET | 当前语言 |

## 注意事项

- **大文件**：超过 4MB 的文件在 `CodeEditor.vue` 里自动切轻量只读视图，
  避免 Monaco 卡死（对应 Swing 版的性能诉求）。
- **默认关闭 AI 助手**：`store.aiVisible` 默认 `false`，与 v3.8.0 Swing 侧
  「AI 助手默认关闭」的需求一致。
- **对话区被锁**：Swing 版的根因是分隔条高度算错，输入区被压成 0 高。
  Vue 版用 flex 布局 + 固定输入区高度，结构上不会出现该问题。
