/**
 * electron/main.cjs —— Claude 大小姐反编译工坊 · Electron 主进程
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：Electron 只做三件事 ——
 *  1) 拉起内嵌 JRE + ClaudeChan.jar 的 HTTP 桥接服务（--serve）
 *  2) 把后端基址与令牌注入渲染进程（preload 桥接）
 *  3) 加载 Vue 前端页面
 * 真正的业务逻辑全在 Java 后端，Electron 不含业务代码。
 *
 * 【为什么是 .cjs 而不是 .ts】
 * Electron 主进程直接跑 JS，不走 Vite 编译；写成 .cjs 免去额外的
 * TS→JS 编译步骤与 tsconfig 的 moduleResolution 坑，打包最稳。
 */
const { app, BrowserWindow, ipcMain, dialog, shell, clipboard, Menu } = require('electron')
const path = require('path')
const { spawn } = require('child_process')
const { existsSync } = require('fs')
/**
 * v3.10.8 wxr：安装包自动更新。单独成模块，主进程只负责在 app ready 后初始化。
 * 逻辑详见 electron/updater.cjs：延迟检查 → 自动下载 → 一键安装并重启。
 */
const { initAutoUpdater, stopAutoUpdater } = require('./updater.cjs')
/**
 * v3.11.0 wxr：统一打印中心。隐藏窗口渲染打印 HTML / PDF，
 * 由主进程提供打印机枚举、打印预览 PDF、系统打印与 PDF 导出。
 */
const { initPrinting } = require('./print.cjs')
/**
 * v3.12.1 wxr：拖文件到软件图标启动——单实例锁 + 启动参数/second-instance/open-file
 * 解析与缓存，渲染进程就绪后来取。详见 electron/startup-files.cjs。
 */
const { initStartupFiles } = require('./startup-files.cjs')

/**
 * wxr 2026-12-04：部分 Windows 机器（本机实测）Electron 33 GPU 子进程崩溃，
 * 报 "GPU process isn't usable. Goodbye." 直接退出、窗口都建不出来。
 * 在 app ready 之前无条件禁用 GPU 合成，用软件渲染，功能与外观不受影响。
 * 影响：Vue 版在本机可正常启动；这是本机显卡驱动兼容问题的兜底。
 */
app.commandLine.appendSwitch('disable-gpu')
app.commandLine.appendSwitch('disable-gpu-compositing')
app.commandLine.appendSwitch('in-process-gpu')

let mainWindow = null
/**
 * wxr 2026-12-04：登录动画窗口（与 Swing 版 Splash.java 视觉一致）。
 * 双击图标后先看到 2.6 秒的 Claude 形象 + 星屑 + 进度条动画，再进主界面。
 * 这是产品约定，Vue 重写版必须保留。
 */
let splashWindow = null
let backendProc = null
/** v3.8.0 wxr：后端信息（主进程持有，preload 同步取） */
let backendInfo = null

/** v3.8.0 wxr：开发模式走 Vite dev server，打包模式走本地静态文件。 */
const isDev = !app.isPackaged
const DEV_URL = process.env.CC_WEB_URL || 'http://127.0.0.1:5180'

/** 解析打包后资源目录（Electron 下是 resources 目录）。 */
function resourcePath(...p) {
  return path.join(process.resourcesPath, ...p)
}

/**
 * 拉起后端桥接服务。
 *
 * 后端启动后会打印一行：CC_API port=17860 token=xxxx
 * 从 stdout 解析出端口与令牌。
 */
function startBackend(javaPath, jarPath, appDir, timeoutMs = 30000) {
  return new Promise((resolve, reject) => {
    if (!existsSync(javaPath)) {
      reject(new Error(`找不到内置 Java：${javaPath}`))
      return
    }
    if (!existsSync(jarPath)) {
      reject(new Error(`找不到主程序 jar：${jarPath}`))
      return
    }
    const args = ['-jar', jarPath, '--serve', '--port=0', '--app-dir=' + appDir]
    const proc = spawn(javaPath, args, { stdio: ['ignore', 'pipe', 'pipe'], windowsHide: true })
    let buf = ''
    const timer = setTimeout(() => {
      reject(new Error(`后端启动超时（${timeoutMs}ms）`))
    }, timeoutMs)
    const onData = (d) => {
      buf += d.toString('utf8')
      const m = buf.match(/CC_API\s+port=(\d+)\s+token=([A-Za-z0-9\-]+)/)
      if (m) {
        clearTimeout(timer)
        const port = parseInt(m[1], 10)
        resolve({
          info: { port, token: m[2], baseUrl: `http://127.0.0.1:${port}` },
          proc,
        })
      }
    }
    proc.stdout && proc.stdout.on('data', onData)
    proc.stderr && proc.stderr.on('data', onData)
    proc.on('exit', (code) => {
      clearTimeout(timer)
      reject(new Error(`后端进程退出，code=${code}\n${buf.slice(-500)}`))
    })
    proc.on('error', (e) => {
      clearTimeout(timer)
      reject(e)
    })
  })
}

/**
 * wxr 2026-12-04：创建登录动画窗口（无边框、居中、置顶、480x300）。
 * 动画页自己计时 2.6 秒后发 cc-splash-done，主进程收到后淡出并开主窗口。
 */
function createSplashWindow() {
  splashWindow = new BrowserWindow({
    width: 480,
    height: 300,
    frame: false,
    transparent: false,
    resizable: false,
    movable: false,
    center: true,
    alwaysOnTop: true,
    skipTaskbar: true,
    show: true,
    backgroundColor: '#FFFFFF',
    webPreferences: {
      nodeIntegration: true,
      contextIsolation: false,
    },
  })
  splashWindow.loadFile(path.join(__dirname, 'splash.html'))
  splashWindow.on('closed', () => { splashWindow = null })
}

/** 动画结束后淡出登录窗口，再显示主窗口。 */
function finishSplash() {
  if (splashWindow && !splashWindow.isDestroyed()) {
    try {
      let opacity = 1
      const t = setInterval(() => {
        opacity -= 0.12
        if (splashWindow && !splashWindow.isDestroyed()) {
          try { splashWindow.setOpacity(Math.max(0, opacity)) } catch (e) { /* 忽略 */ }
        }
        if (opacity <= 0) {
          clearInterval(t)
          // wxr 2026-12-04 fix：必须先建主窗口再销毁 splash。
          // 反过来的话 destroy 掉唯一的窗口会触发 window-all-closed -> app.quit()，
          // 主窗口刚建就被关掉，用户看到的是「动画放完就没了」。
          createWindow()
          if (splashWindow && !splashWindow.isDestroyed()) splashWindow.destroy()
          splashWindow = null
          if (backendInfo) {
            for (const w of BrowserWindow.getAllWindows()) {
              if (!w.isDestroyed()) w.webContents.send('cc-backend-ready', backendInfo)
            }
          }
          // v3.13.1：冷启动时 onFiles 回调早于 whenReady、mainWindow 为 null 被丢弃。
          // 主窗口建好后延时补发一次，让前端再拉取一遍队列，兜底「拖图标启动却空白」。
          if (pendingOpen && pendingOpen.size > 0) {
            setTimeout(notifyOpenFiles, 1200)
            setTimeout(notifyOpenFiles, 3000)
          }
        }
      }, 30)
    } catch (e) {
      createWindow()
      if (splashWindow && !splashWindow.isDestroyed()) splashWindow.destroy()
      splashWindow = null
    }
  } else {
    createWindow()
  }
}

/** wxr 2026-12-04：动画期间的关闭事件不算「所有窗口都关了」，不能退出。 */
app.on('window-all-closed', () => {
  if (process.platform !== 'darwin' && !splashWindow) app.quit()
})

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1360,
    height: 860,
    minWidth: 1024,
    minHeight: 680,
    show: false,
    backgroundColor: '#1e1e1e',
    title: 'Claude 大小姐反编译工坊',
    // wxr 2026-12-05：显式指定多尺寸 .ico 作为窗口图标。
    // 之前没指定，Windows 拿到的是单尺寸图标，标题栏 16x16 位置
    // 只画出图标的一条横边（用户反馈「图标被遮住 / 不完整」）。
    // 这个 ico 与桌面快捷方式用同一套图，视觉不变，只是补全了 16/32/48/64/128/256。
    icon: path.join(__dirname, 'claude_chan_window.ico'),
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: false,
    },
  })

  mainWindow.once('ready-to-show', () => mainWindow && mainWindow.show())

  // 外部链接用系统浏览器打开，不在应用内导航
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    shell.openExternal(url)
    return { action: 'deny' }
  })

  if (isDev) {
    mainWindow.loadURL(DEV_URL)
  } else {
    mainWindow.loadFile(path.join(__dirname, '../dist/index.html'))
  }
}

/**
 * v3.8.0 wxr：拉起后端服务。
 * 必须在建窗口之前完成 —— preload 要同步拿到基址+令牌，
 * 否则渲染进程里的 Vue 启动时 bootstrap 拿不到 token，所有接口 403。
 */
async function bootBackend() {
  const javaPath = isDev
    ? process.env.CC_JAVA || 'java'
    : resourcePath('runtime', 'bin', 'java.exe')
  const jarPath = isDev
    ? path.join(__dirname, '../../dist/ClaudeChan.jar')
    : resourcePath('app', 'ClaudeChan.jar')
  const appDir = path.join(app.getPath('userData'), 'workspace')
  try {
    const r = await startBackend(javaPath, jarPath, appDir)
    backendProc = r.proc
    backendInfo = r.info
    globalThis.__CC_BACKEND__ = r.info
    return true
  } catch (e) {
    dialog.showErrorBox('后端启动失败', (e && e.message) || String(e))
    return false
  }
}

/**
 * v3.12.1 wxr：图标拖放启动的入口处理。必须同步执行、早于 whenReady，
 * 否则单实例锁抢不到（第二个窗口已经起来了）。
 * 抢锁失败 = 这是用户第二次拖文件到图标：本进程直接退出，
 * argv 会由 Electron 送给已存在实例的 second-instance 事件去打开。
 */
let pendingOpen = null
function notifyOpenFiles() {
  if (!mainWindow || mainWindow.isDestroyed()) return
  try { mainWindow.webContents.send('cc-open-files-available') } catch (e) { /* 前端未就绪 */ }
}
const startupFiles = initStartupFiles({ app, ipcMain }, {
  onFiles: () => notifyOpenFiles(),
  onSecondInstance: () => {
    // 已运行时再次拖文件到图标：把现有窗口激活，用户立刻看到新打开的文件
    if (mainWindow && !mainWindow.isDestroyed()) {
      if (mainWindow.isMinimized()) mainWindow.restore()
      mainWindow.focus()
    }
  },
})
pendingOpen = startupFiles.queue

if (!startupFiles.gotLock) {
  app.quit()
} else {
app.whenReady().then(() => {
  /**
   * wxr 2026-12-05：移除 Electron 默认原生菜单栏。
   * 不设置时 Windows 会自动生成英文的 File / Edit / View / Window / Help，
   * 出现在窗口左上角，与产品「默认全中文」的约定冲突。
   * 界面内已有自己的中文顶栏菜单（Vue 侧 el-dropdown），原生菜单栏纯属多余，
   * 直接置空即可，不影响任何快捷键（Ctrl+C/V 等由渲染进程与系统处理）。
   */
  Menu.setApplicationMenu(null)

  // v3.10.8 wxr：自动更新与主流程解耦。检查失败只记状态、不弹窗、不阻断启动。
  initAutoUpdater()

  // v3.11.0 wxr：打印中心 IPC。拿到的是mainWindow引用，但只在调用时才读取。
  initPrinting(() => mainWindow)

  // wxr 2026-12-04：先播登录动画（产品约定，与 Swing 版一致），后端同时异步启动。
  // 动画结束（cc-splash-done）后淡出并建主窗口；后端此时大概率已就绪。
  createSplashWindow()
  ipcMain.once('cc-splash-done', () => finishSplash())
  bootBackend().then((ok) => {
    if (!ok) return
    // 后端就绪后广播给渲染进程；preload 的同步值此时仍是 null，
    // 前端 bootstrap() 会 fallback 到 /api/bootstrap，拿到 token 即可用。
    for (const w of BrowserWindow.getAllWindows()) {
      if (!w.isDestroyed()) w.webContents.send('cc-backend-ready', backendInfo)
    }
  })

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0 && !splashWindow) createWindow()
  })
})
} // end if (startupFiles.gotLock)

app.on('before-quit', () => {
  // v3.10.8 wxr：停掉定时检查，避免退出阶段还在请求 GitHub Releases。
  stopAutoUpdater()
  try {
    backendProc && backendProc.kill()
  } catch (e) {
    /* 忽略 */
  }
})

/**
 * IPC：渲染进程请求选择文件（拿真实磁盘路径给后端打开）。
 *
 * wxr 2026-12-06：openFile 与 openDirectory 不能同时设置——Electron 文档明确，
 * Windows/Linux 下两者同设只会显示“文件夹选择器”，用户选单个文件没有反应、
 * 对话框也不关闭。这里拆成两个独立 IPC：选文件 / 选文件夹。
 */
ipcMain.handle('cc-pick-file', async () => {
  const r = await dialog.showOpenDialog({
    properties: ['openFile'],
    filters: [
      {
        // v3.9.0 wxr：默认过滤器必须包含办公/图片/音视频，
        // 否则用户从「文件 → 打开文件」选 docx/png/mp4 时根本看不到文件，
        // 只能手动切到「全部文件」——体验上就等于“兼容不了”。
        name: '所有支持的文件',
        extensions: [
          // 反编译 / 归档
          'jar', 'class', 'war', 'ear', 'zip', 'apk', 'dex',
          'aar', 'vsix', 'jmod', 'tar', 'gz', 'tgz',
          // JVM / 后端语言
          'java', 'kt', 'kts', 'scala', 'groovy', 'gradle',
          'xml', 'xsl', 'xsd', 'dtd', 'wsdl', 'pom', 'svg', 'tld', 'tag', 'fxml', 'mxml',
          // 前端 / 模板
          'html', 'htm', 'xhtml', 'vue', 'svelte', 'jsp', 'hbs', 'handlebars',
          'json', 'jsonc', 'json5', 'ipynb',
          'css', 'scss', 'sass', 'less',
          'js', 'jsx', 'mjs', 'cjs', 'mts', 'cts', 'ts', 'tsx',
          // 配置（用户反馈 yml / properties 之前根本选不到）
          'yml', 'yaml', 'properties', 'ini', 'cfg', 'conf', 'toml', 'env',
          'editorconfig', 'gitignore', 'gitattributes', 'dockerignore',
          'npmrc', 'gitmodules', 'babelrc', 'eslintrc', 'prettierrc',
          // 脚本 / 系统语言
          'py', 'pyw', 'pyi', 'rb', 'rake', 'php', 'phtml', 'pl', 'pm', 'lua',
          'go', 'rs', 'swift', 'c', 'h', 'cpp', 'hpp', 'cc', 'cxx', 'cs', 'vb', 'vbs',
          'sql', 'mysql', 'pgsql', 'sh', 'bash', 'zsh', 'fish', 'bat', 'cmd',
          'ps1', 'psm1', 'awk', 'sed',
          // 文档 / 数据
          'md', 'markdown', 'mdx', 'rst', 'tex', 'csv', 'tsv', 'log', 'txt', 'text',
          'diff', 'patch', 'srt', 'make', 'mk', 'mf', 'dockerfile', 'cmake',
          // 其它开发语言
          'asm', 's', 'v', 'sv', 'vhdl', 'proto', 'thrift', 'tcl', 'lisp',
          'clj', 'cljs', 'cljc', 'edn', 'd', 'idl', 'tf', 'tfvars', 'hcl',
          'graphql', 'gql', 'ex', 'exs', 'erl', 'hrl', 'hs', 'lhs', 'fs', 'fsx',
          'fsproj', 'jl', 'sol', 'coffee', 'ftl', 'vm', 'liquid', 'pug', 'twig',
          'nix', 'm', 'mm', 'zig', 'nim',
          'f', 'f90', 'for', 'sty', 'el', 'scm', 'as', 'nsi', 'bbcode',
          'pas', 'dpr', 'dfm',
          // PDF / 办公 / 媒体
          'pdf',
          'doc', 'docx', 'docm', 'dot', 'dotx', 'dotm',
          'xls', 'xlsx', 'xlsm', 'xltx', 'xltm', 'xlsb',
          'ppt', 'pptx', 'pptm', 'pps', 'ppsx', 'ppsm',
          'odt', 'ods', 'odp', 'odg', 'epub',
          'png', 'apng', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'ico', 'avif',
          'mp3', 'wav', 'wave', 'ogg', 'oga', 'm4a', 'aac', 'flac', 'opus', 'weba',
          'mp4', 'm4v', 'webm', 'ogv', 'mov', 'mkv', 'avi', 'wmv', 'flv',
        ],
      },
      {
        name: '办公文档',
        extensions: ['doc', 'docx', 'docm', 'dot', 'dotx', 'dotm', 'xls', 'xlsx', 'xlsm',
          'xltx', 'xltm', 'xlsb', 'ppt', 'pptx', 'pptm', 'pps', 'ppsx', 'ppsm',
          'odt', 'ods', 'odp', 'odg', 'epub'],
      },
      {
        name: '图片',
        extensions: ['png', 'apng', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'ico', 'svg', 'avif'],
      },
      {
        name: '音频 / 视频',
        extensions: ['mp3', 'wav', 'wave', 'ogg', 'oga', 'm4a', 'aac', 'flac', 'opus', 'weba',
          'mp4', 'm4v', 'webm', 'ogv', 'mov', 'mkv', 'avi', 'wmv', 'flv'],
      },
      {
        name: '压缩包',
        extensions: ['zip', 'jar', 'war', 'ear', 'apk', 'aar', 'vsix', 'jmod', 'tar', 'gz', 'tgz'],
      },
      { name: 'PDF 文档', extensions: ['pdf'] },
      { name: '全部文件', extensions: ['*'] },
    ],
  })
  return r.canceled ? null : r.filePaths[0]
})

/** IPC：渲染进程请求选择文件夹（打开目录工程）。 */
ipcMain.handle('cc-pick-folder', async () => {
  const r = await dialog.showOpenDialog({
    properties: ['openDirectory'],
  })
  return r.canceled ? null : r.filePaths[0]
})

/** IPC：另存为对话框（返回目标路径）。 */
ipcMain.handle('cc-save-file', async (_e, defaultName) => {
  const r = await dialog.showSaveDialog({
    defaultPath: defaultName || undefined,
  })
  return r.canceled ? null : r.filePath
})

/**
 * v3.10.5 wxr：复制完整路径。
 * 渲染进程直接写剪贴板在 file:// 下可能没有权限，统一走主进程最稳。
 */
ipcMain.handle('cc-copy-text', async (_e, text) => {
  if (typeof text !== 'string' || !text) return false
  try {
    clipboard.writeText(text)
    return true
  } catch {
    return false
  }
})

/**
 * v3.10.5 wxr：在系统文件管理器中定位并选中文件。
 * 路径不存在时直接返回 false，前端给出提示，不打开空文件夹。
 */
ipcMain.handle('cc-reveal-file', async (_e, filePath) => {
  if (typeof filePath !== 'string' || !filePath) return false
  try {
    if (!existsSync(filePath)) return false
    shell.showItemInFolder(filePath)
    return true
  } catch {
    return false
  }
})

/** IPC：退出应用。 */
ipcMain.on('cc-quit', () => {
  app.quit()
})

/** IPC：取后端信息（异步版）。 */
ipcMain.handle('cc-backend-info', () => backendInfo || null)

/**
 * v3.16.0：返回内置示例工程 jar 的路径，供首次使用「一键加载示例」。
 * 打包后位于 resources/demo/demo.jar；开发模式下取仓库根 demo/demo.jar。
 */
ipcMain.handle('cc-demo-file', () => {
  const p = isDev
    ? path.join(__dirname, '../../demo/demo.jar')
    : resourcePath('demo', 'demo.jar')
  try {
    return existsSync(p) ? p : null
  } catch {
    return null
  }
})

/**
 * v3.8.0 wxr：同步取后端信息（preload 用）。
 * preload 在页面 load 之前执行，这里必须能同步返回，否则页面拿不到 token。
 */
ipcMain.on('cc-backend-info-sync', (e) => {
  e.returnValue = backendInfo || null
})
