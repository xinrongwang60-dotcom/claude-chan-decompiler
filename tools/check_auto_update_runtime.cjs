/**
 * tools/check_auto_update_runtime.cjs —— v3.10.8 自动更新运行时回归
 *
 * 不联网、不启动 Electron。通过替换 Module._load 注入假的 electron /
 * electron-updater，直接驱动 web/electron/updater.cjs 的真实逻辑：
 * 初始化 → 注册 IPC → 检查新版 → 下载进度 → 下载完成 → 安装并重启。
 */
const Module = require('module')
const path = require('path')

const originalLoad = Module._load
const handlers = {}
const events = {}
const sent = []
const captured = {
  feed: null,
  checks: 0,
  quitAndInstall: 0,
  autoDownload: null,
  autoInstallOnAppQuit: null,
  released: false,
}

const fakeWindow = {
  isDestroyed: () => false,
  webContents: {
    send: (channel, payload) => sent.push({ channel, payload }),
  },
}

const fakeAutoUpdater = {
  logger: null,
  autoDownload: false,
  autoInstallOnAppQuit: false,
  allowPrerelease: true,
  forceDevUpdateConfig: false,
  on(name, cb) {
    events[name] = cb
    return this
  },
  setFeedURL(feed) {
    captured.feed = feed
  },
  async checkForUpdates() {
    captured.checks++
    events['checking-for-update'] && events['checking-for-update']()
    events['update-available'] && events['update-available']({ version: '9.9.9' })
    events['download-progress'] && events['download-progress']({
      percent: 42,
      transferred: 420,
      total: 1000,
      bytesPerSecond: 1234,
    })
    events['update-downloaded'] && events['update-downloaded']({ version: '9.9.9' })
    return { updateInfo: { version: '9.9.9' } }
  },
  quitAndInstall(silent, forceRunAfter) {
    captured.quitAndInstall++
    captured.silent = silent
    captured.forceRunAfter = forceRunAfter
  },
}

const fakeElectron = {
  app: {
    isPackaged: true,
    getVersion: () => '3.10.8',
  },
  BrowserWindow: {
    getAllWindows: () => [fakeWindow],
  },
  ipcMain: {
    handle(channel, fn) {
      handlers[channel] = fn
    },
  },
  shell: {
    async openExternal() {
      captured.released = true
      return true
    },
  },
}

Module._load = function (request, parent, isMain) {
  if (request === 'electron') return fakeElectron
  if (request === 'electron-updater') return { autoUpdater: fakeAutoUpdater }
  return originalLoad.apply(this, arguments)
}

let updater
try {
  updater = require(path.join(__dirname, '..', 'web', 'electron', 'updater.cjs'))
} finally {
  Module._load = originalLoad
}

function ok(cond, name) {
  if (cond) {
    console.log('  [PASS] ' + name)
    return 1
  }
  throw new Error(name)
}

async function main() {
  let passed = 0
  try {
    updater.initAutoUpdater()
    passed += ok(!!handlers['cc-update-state'], '注册状态 IPC')
    passed += ok(!!handlers['cc-update-check'], '注册检查 IPC')
    passed += ok(!!handlers['cc-update-install'], '注册安装 IPC')
    passed += ok(!!handlers['cc-update-open-release'], '注册发布页 IPC')

    passed += ok(captured.feed && captured.feed.provider === 'github', 'GitHub 更新源')
    passed += ok(fakeAutoUpdater.autoDownload === true, '发现新版自动下载')
    passed += ok(fakeAutoUpdater.autoInstallOnAppQuit === true, '退出时自动安装')

    const r = await handlers['cc-update-check']({}, true)
    passed += ok(r && r.ok === true, '手动检查返回成功')
    passed += ok(r.state.status === 'downloaded', '下载完成状态')
    passed += ok(r.state.availableVersion === '9.9.9', '识别到新版本号')
    passed += ok(r.state.percent === 100, '下载进度收口到 100%')

    const stateR = await handlers['cc-update-state']({})
    passed += ok(stateR && stateR.ok && stateR.state.status === 'downloaded', '状态可被后加载页面取回')

    const progress = sent.filter((x) => x.channel === 'cc-update-event' && x.payload.percent === 42)
    passed += ok(progress.length > 0, '下载进度已广播给渲染进程')

    const installR = await handlers['cc-update-install']({})
    passed += ok(installR && installR.ok === true, '安装入口可用')
    passed += ok(captured.quitAndInstall === 1, '调用安装并重启')
    passed += ok(captured.forceRunAfter === true, '安装后自动拉起应用')

    await handlers['cc-update-open-release']({})
    passed += ok(captured.released === true, '发布页兜底可用')

    console.log('autoUpdateRuntime: ' + passed + ' passed, 0 failed')
    return 0
  } catch (e) {
    console.error('autoUpdateRuntime FAILED: ' + (e && e.message ? e.message : String(e)))
    return 1
  } finally {
    updater.stopAutoUpdater()
  }
}

main().then((code) => process.exit(code))
