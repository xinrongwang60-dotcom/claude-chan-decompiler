/**
 * electron/preload.cjs —— Claude 大小姐反编译工坊 · Electron 预加载脚本
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 职责：把后端基址与令牌安全地注入 window.__CC_API__，
 * 让渲染进程里的 Vue 代码能访问本地 HTTP 接口。
 */
const { contextBridge, ipcRenderer } = require('electron')
const { webUtils } = require('electron')

/**
 * v3.8.0 wxr：同步取后端信息。
 *
 * 时序关键：主进程改成「先起后端、后建窗口」，所以 preload 执行时
 * 后端已经就绪，这里用 sendSync 一次拿到，页面 load 时 __CC_API__ 即可用。
 * （原来用 ipcRenderer.on 异步等推送，页面早已加载完，前端拿不到基址。）
 */
let backend = null
try {
  backend = ipcRenderer.sendSync('cc-backend-info-sync')
} catch {
  backend = null
}

const api = {
  baseUrl: backend ? backend.baseUrl : '',
  port: backend ? backend.port : 0,
  token: backend ? backend.token : '',
}

contextBridge.exposeInMainWorld('__CC_API__', api)

contextBridge.exposeInMainWorld('ccElectron', {
  /** 取后端信息（同步）。 */
  backendInfo: () => backend,
  /**
   * wxr 2026-12-04：主进程先建窗口、后端异步起来后发 cc-backend-ready。
   * 前端 bootstrap() 等这个事件再取令牌，避免首屏竞态。
   */
  onBackendReady: (cb) => {
    ipcRenderer.once('cc-backend-ready', (_e, info) => {
      try {
        if (info && info.baseUrl && info.token) {
          window.__CC_API__ = { baseUrl: info.baseUrl, port: info.port, token: info.token }
          window.__CC_BACKEND_READY__ = info
        }
      } catch { /* ignore */ }
      try { cb && cb() } catch { /* ignore */ }
    })
  },
  /**
   * v3.12.1 wxr：拖文件到软件图标启动时，主进程缓存的待打开文件队列。
   * 前端就绪后拉取并逐个 handleOpen；采用拉取而非推送，避免首屏竞态丢文件。
   */
  consumeOpenFiles: () => ipcRenderer.invoke('cc-consume-open-files'),
  /** v3.16.0：取内置示例工程 jar 路径（首次使用「一键加载示例」）。 */
  getDemoFile: () => ipcRenderer.invoke('cc-demo-file'),
  /** 又有新文件进队列（已运行时再次拖到图标），收到后重新拉取。 */
  onOpenFilesAvailable: (cb) => {
    const listener = () => { try { cb && cb() } catch { /* ignore */ } }
    ipcRenderer.on('cc-open-files-available', listener)
    return () => ipcRenderer.removeListener('cc-open-files-available', listener)
  },
  /** 弹系统文件选择框，拿真实磁盘路径（仅文件）。 */
  pickFile: () => ipcRenderer.invoke('cc-pick-file'),
  /** wxr 2026-12-06：弹系统文件夹选择框（openFile/openDirectory 不能同设）。 */
  pickFolder: () => ipcRenderer.invoke('cc-pick-folder'),
  /** wxr 2026-12-06：另存为对话框，返回目标路径。 */
  saveFile: (defaultName) => ipcRenderer.invoke('cc-save-file', defaultName),
  /** v3.10.5 wxr：复制文本到系统剪贴板。 */
  copyText: (text) => ipcRenderer.invoke('cc-copy-text', text),
  /** v3.10.5 wxr：在系统文件管理器中定位并选中文件。 */
  showItemInFolder: (filePath) => ipcRenderer.invoke('cc-reveal-file', filePath),
  /** v3.11.0 wxr：统一打印中心桥接。 */
  printPrinters: () => ipcRenderer.invoke('cc-print-printers'),
  printRender: (payload) => ipcRenderer.invoke('cc-print-render', payload),
  printDo: (payload) => ipcRenderer.invoke('cc-print-do', payload),
  printUrl: (payload) => ipcRenderer.invoke('cc-print-url', payload),
  printSavePdf: (payload) => ipcRenderer.invoke('cc-print-save-pdf', payload),
  printSaveUrl: (payload) => ipcRenderer.invoke('cc-print-save-url', payload),
  /** v3.10.8 wxr：安装包自动更新桥接。 */
  getUpdateState: () => ipcRenderer.invoke('cc-update-state'),
  checkUpdates: (manual) => ipcRenderer.invoke('cc-update-check', !!manual),
  installUpdate: () => ipcRenderer.invoke('cc-update-install'),
  openUpdateRelease: () => ipcRenderer.invoke('cc-update-open-release'),
  onUpdateEvent: (cb) => {
    const listener = (_e, state) => {
      try { cb && cb(state) } catch { /* ignore */ }
    }
    ipcRenderer.on('cc-update-event', listener)
    return () => ipcRenderer.removeListener('cc-update-event', listener)
  },
  /** wxr 2026-12-06：退出应用。 */
  quit: () => ipcRenderer.send('cc-quit'),
  /**
   * v3.8.0 wxr：取拖入文件的真实路径。
   * Electron ≥32 起 File.path 被移除，必须走 webUtils.getPathForFile。
   */
  pathForFile: (file) => {
    try {
      return webUtils.getPathForFile(file)
    } catch {
      return ''
    }
  },
})
