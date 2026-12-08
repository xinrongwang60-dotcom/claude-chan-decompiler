/**
 * electron/updater.cjs —— Claude 大小姐反编译工坊 · 安装包自动更新
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.10.8）
 *
 * 目标（用户明确要求）：识别最新版本 → 拉取更新 → 更新完直接能用。
 *
 * 实现边界：
 *  1) 只面向打包后的 Windows 安装包；开发模式默认不联网，CC_UPDATE_DEV=1 可强制联调。
 *  2) 更新源指向 GitHub Releases latest，使用 electron-builder 生成的 latest.yml。
 *  3) 启动后延迟检查，避免和内置 JRE / 后端启动抢磁盘；之后每 6 小时复查一次。
 *  4) 发现新版本自动下载，下载完成广播给渲染进程；用户点「安装并重启」后由
 *     electron-updater 完成 NSIS 替换。退出应用时自动安装已下载更新。
 *  5) MSI 等不能静默替换的形态保留「打开发布页」兜底，不让用户卡住。
 */
const { app, BrowserWindow, ipcMain, shell } = require('electron')

const { autoUpdater } = require('electron-updater')

const FEED = {
  provider: 'github',
  owner: 'xinrongwang60-dotcom',
  repo: 'claude-chan-decompiler',
  releaseType: 'release',
}
const RELEASE_PAGE =
  'https://github.com/xinrongwang60-dotcom/claude-chan-decompiler/releases/latest'

const CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000
const STARTUP_DELAY_MS = 2500

let initialized = false
let checking = false
let timer = null
let startupTimer = null

/** 渲染进程可能晚于事件产生才加载完，所以状态必须由主进程常驻持有。 */
let state = {
  status: 'idle',
  currentVersion: app.getVersion(),
  availableVersion: '',
  releaseDate: '',
  releaseNotes: '',
  percent: 0,
  transferred: 0,
  total: 0,
  bytesPerSecond: 0,
  manual: false,
  message: '',
  time: Date.now(),
}

function enabled() {
  return app.isPackaged || process.env.CC_UPDATE_DEV === '1'
}

function setState(patch) {
  state = Object.assign({}, state, patch || {}, { time: Date.now() })
  globalThis.__CC_UPDATE_STATE__ = state
  broadcast()
  return state
}

function getState() {
  globalThis.__CC_UPDATE_STATE__ = state
  return state
}

function broadcast() {
  for (const w of BrowserWindow.getAllWindows()) {
    if (!w.isDestroyed()) {
      try {
        w.webContents.send('cc-update-event', state)
      } catch {
        /* 窗口已关闭或正在导航，忽略 */
      }
    }
  }
}

function fmtError(e) {
  if (!e) return '未知错误'
  if (typeof e === 'string') return e
  return e.message || String(e)
}

function versionOf(info) {
  if (!info) return ''
  return String(info.version || '').replace(/^v/, '')
}

function notesOf(info) {
  let n = info && info.releaseNotes
  if (Array.isArray(n)) n = n.map((x) => (x && x.note) || String(x)).join('\n')
  if (typeof n !== 'string') return ''
  return n.slice(0, 4000)
}

/** 注册 IPC；渲染进程用这些接口手动检查、安装、打开发布页。 */
function registerIpc() {
  ipcMain.handle('cc-update-state', async () => ({
    ok: true,
    enabled: enabled(),
    state: getState(),
  }))

  ipcMain.handle('cc-update-check', async (_e, manual) => checkForUpdates(!!manual))

  ipcMain.handle('cc-update-install', async () => {
    if (state.status !== 'downloaded') {
      return { ok: false, message: '更新尚未下载完成', state: getState() }
    }
    try {
      setState({ status: 'installing', message: '正在安装更新…' })
      // isSilent=false 保留安装器界面；isForceRunAfter=true 安装完自动重启应用。
      autoUpdater.quitAndInstall(false, true)
      return { ok: true, state: getState() }
    } catch (e) {
      const msg = fmtError(e)
      setState({ status: 'error', message: msg })
      return { ok: false, message: msg, state: getState() }
    }
  })

  ipcMain.handle('cc-update-open-release', async () => {
    try {
      await shell.openExternal(RELEASE_PAGE)
      return { ok: true }
    } catch (e) {
      return { ok: false, message: fmtError(e) }
    }
  })
}

async function checkForUpdates(manual) {
  if (!enabled()) {
    const s = setState({
      status: 'unsupported',
      manual: !!manual,
      message: '开发模式不检查自动更新，安装包会自动检查',
    })
    return { ok: false, message: s.message, state: s }
  }
  if (checking) {
    const s = setState({ manual: state.manual || !!manual })
    return { ok: true, state: s }
  }
  checking = true
  setState({ status: 'checking', manual: !!manual, message: '', percent: 0 })
  try {
    const result = await autoUpdater.checkForUpdates()
    const info = result && result.updateInfo
    // 没有新版本时 update-not-available 事件已落状态；结果作为兜底。
    if ((!info || !versionOf(info)) && state.status === 'checking') {
      setState({ status: 'not-available', message: '当前已是最新版本' })
    }
    return { ok: true, state: getState() }
  } catch (e) {
    const msg = fmtError(e)
    setState({ status: 'error', message: msg })
    return { ok: false, message: msg, state: getState() }
  } finally {
    checking = false
  }
}

function bindEvents() {
  autoUpdater.on('checking-for-update', () => {
    setState({ status: 'checking', message: '' })
  })

  autoUpdater.on('update-available', (info) => {
    setState({
      status: 'available',
      availableVersion: versionOf(info),
      releaseDate: (info && info.releaseDate) || '',
      releaseNotes: notesOf(info),
      message: '发现新版本，正在下载…',
      percent: 0,
    })
  })

  autoUpdater.on('update-not-available', (info) => {
    setState({
      status: 'not-available',
      availableVersion: versionOf(info) || state.currentVersion,
      message: '当前已是最新版本',
    })
  })

  autoUpdater.on('download-progress', (p) => {
    const percent = Math.max(0, Math.min(100, Math.round(Number(p && p.percent) || 0)))
    setState({
      status: 'downloading',
      percent,
      transferred: Number(p && p.transferred) || 0,
      total: Number(p && p.total) || 0,
      bytesPerSecond: Number(p && p.bytesPerSecond) || 0,
      message: '正在下载更新 ' + percent + '%',
    })
  })

  autoUpdater.on('update-downloaded', (info) => {
    setState({
      status: 'downloaded',
      availableVersion: versionOf(info) || state.availableVersion,
      releaseDate: (info && info.releaseDate) || state.releaseDate,
      releaseNotes: notesOf(info) || state.releaseNotes,
      percent: 100,
      message: '新版本已下载，安装并重启后立即生效',
    })
  })

  autoUpdater.on('error', (e) => {
    const msg = fmtError(e)
    // 后台检查失败不弹窗，只在前端轻量提示；手动检查会返回 ok=false。
    setState({ status: 'error', message: msg })
  })
}

function initAutoUpdater() {
  if (initialized) return
  initialized = true

  globalThis.__CC_UPDATE_STATE__ = state
  registerIpc()

  try {
    autoUpdater.logger = {
      info: () => {},
      warn: (...a) => console.warn('[updater]', ...a),
      error: (...a) => console.error('[updater]', ...a),
    }
    autoUpdater.forceDevUpdateConfig = !app.isPackaged && enabled()
    autoUpdater.setFeedURL(FEED)
    autoUpdater.autoDownload = true
    autoUpdater.autoInstallOnAppQuit = true
    autoUpdater.allowPrerelease = false
    bindEvents()
  } catch (e) {
    setState({ status: 'error', message: '更新组件初始化失败：' + fmtError(e) })
    return
  }

  if (!enabled()) {
    setState({ status: 'unsupported', message: '开发模式不检查自动更新' })
    return
  }

  // 延迟启动，避免和 JRE 解压 / 后端启动抢 IO。
  startupTimer = setTimeout(() => {
    startupTimer = null
    checkForUpdates(false)
  }, STARTUP_DELAY_MS)

  timer = setInterval(() => checkForUpdates(false), CHECK_INTERVAL_MS)
}

function stopAutoUpdater() {
  if (startupTimer) clearTimeout(startupTimer)
  if (timer) clearInterval(timer)
  startupTimer = null
  timer = null
}

module.exports = {
  initAutoUpdater,
  stopAutoUpdater,
  checkForUpdates,
  getState,
  RELEASE_PAGE,
  FEED,
}
