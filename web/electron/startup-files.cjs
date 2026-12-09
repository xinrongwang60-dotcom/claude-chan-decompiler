/**
 * electron/startup-files.cjs —— 开机/图标拖放打开文件（v3.12.1）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08
 *
 * 场景：用户把文件拖到桌面/任务栏的软件图标上启动（或 macOS  Finder 打开方式），
 * 操作系统把文件路径作为命令行参数传给 Electron。此前主进程完全不读 argv，
 * 所以窗口起来了、文件却没打开。本模块负责：
 *   1) 单实例锁——已运行时再拖文件，交给已存在实例处理，而不是开第二个窗口；
 *   2) 解析启动 argv / second-instance argv / open-file 事件里的文件路径；
 *   3) 缓存到队列，等主窗口 + 后端就绪后由渲染进程拉取打开。
 * 路径含空格/中文都按 Node argv 已解码的原样处理，只做「存在且是文件」校验。
 */
'use strict'

const path = require('path')
const fs = require('fs')

/**
 * 从 argv 中挑出要打开的真实文件/文件夹路径。
 * argv[0] 是程序本身；跳过开关（-开头）、Electron/dev 伪参数与不存在的路径。
 * v3.13.1 修复：此前用 isFile() 把目录过滤掉了——把文件夹拖到图标启动时
 * 队列为空，软件开了却一片空白。现在文件与目录都收（目录交给 openProject）。
 * @param {string[]} argv
 * @param {{existsSync?:Function,statSync?:Function,cwd?:string,allowDirs?:boolean}} deps 便于测试注入
 * @returns {string[]} 绝对路径，去重
 */
function extractOpenPaths(argv, deps) {
  const existsSync = (deps && deps.existsSync) || fs.existsSync
  const statSync = (deps && deps.statSync) || fs.statSync
  const cwd = (deps && deps.cwd) || process.cwd()
  const allowDirs = !deps || deps.allowDirs !== false
  const out = []
  if (!Array.isArray(argv)) return out
  // argv[0] 永远是程序自身（真实存在的文件），必须跳过，否则会把自己打开
  for (let i = 1; i < argv.length; i++) {
    const raw = argv[i]
    if (typeof raw !== 'string') continue
    const arg = raw.trim()
    if (!arg) continue
    // 跳过开关与 Electron 内部参数（--serve / --port=0 / --type=renderer 等）
    if (arg.startsWith('-')) continue
    if (arg === '.' || arg === '..' || /^[A-Za-z]:[\\/]?$/.test(arg)) continue
    let abs = arg
    try { if (!path.isAbsolute(abs)) abs = path.resolve(cwd, abs) } catch { /* ignore */ }
    if (out.indexOf(abs) >= 0) continue
    try {
      if (!existsSync(abs)) continue
      const st = statSync(abs)
      if (!st.isFile() && !(allowDirs && st.isDirectory())) continue
    } catch { continue }
    out.push(abs)
  }
  return out
}

/**
 * 待打开文件队列：主进程持有，渲染进程就绪后一次性拉取。
 * 去重按绝对路径，防止重复拖同一文件堆叠。
 */
function createOpenQueue() {
  let files = []
  return {
    enqueue(paths) {
      let added = 0
      for (const p of paths || []) {
        if (typeof p !== 'string' || !p) continue
        if (files.indexOf(p) >= 0) continue
        files.push(p)
        added++
      }
      return added
    },
    drain() {
      const out = files
      files = []
      return out
    },
    get size() { return files.length },
  }
}

/**
 * 安装单实例锁 + 启动参数/事件监听 + 拉取 IPC。
 * @param {{app:object,ipcMain:object}} electron
 * @param {{argv?:string[], onFiles?:Function, onSecondInstance?:Function,
 *          existsSync?:Function, statSync?:Function, cwd?:string}} opts
 * @returns {{gotLock:boolean, queue:object}}
 */
function initStartupFiles(electron, opts) {
  const app = electron && electron.app
  const ipcMain = electron && electron.ipcMain
  const options = opts || {}
  const queue = createOpenQueue()

  const notify = (n) => {
    if (n > 0 && typeof options.onFiles === 'function') {
      try { options.onFiles(n, queue.size) } catch { /* ignore */ }
    }
  }
  const add = (paths) => notify(queue.enqueue(extractOpenPaths(paths, options)))

  if (!app || typeof app.requestSingleInstanceLock !== 'function') {
    // 测试桩/非 Electron 环境：退化为仅解析 argv，不注册事件
    add(options.argv || [])
    return { gotLock: true, queue }
  }

  const gotLock = app.requestSingleInstanceLock()
  if (!gotLock) {
    // 第二个实例：退出即可，argv 会由 Electron 通过已存在实例的 second-instance 事件送达
    return { gotLock: false, queue }
  }

  // 冷启动：argv 里的文件路径先入队，等前端就绪来取
  add(options.argv || process.argv)

  // 已运行时再拖文件到图标：Windows 会启动新进程并把 argv 交给已存在实例
  app.on('second-instance', (_event, argv) => {
    add(argv)
    if (typeof options.onSecondInstance === 'function') {
      try { options.onSecondInstance() } catch { /* ignore */ }
    }
  })

  // macOS：Finder 双击/拖到 Dock 图标走 open-file
  app.on('open-file', (event, filePath) => {
    if (event && typeof event.preventDefault === 'function') event.preventDefault()
    notify(queue.enqueue([filePath]))
    if (typeof options.onSecondInstance === 'function') {
      try { options.onSecondInstance() } catch { /* ignore */ }
    }
  })

  // 渲染进程就绪后拉取（比主动 push 更稳，避免首屏竞态丢文件）
  if (ipcMain && typeof ipcMain.handle === 'function') {
    ipcMain.handle('cc-consume-open-files', () => queue.drain())
  }

  return { gotLock: true, queue }
}

module.exports = { extractOpenPaths, createOpenQueue, initStartupFiles }
