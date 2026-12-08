/**
 * electron/print.cjs —— Claude 大小姐反编译工坊 · 统一打印服务
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.11.0）
 *
 * 设计：
 *  1) 前端把当前文件转成独立打印 HTML；
 *  2) 主进程用隐藏窗口渲染，先 printToPDF 给「打印预览」用，保证预览页数=输出页数；
 *  3) 点打印时用同一份 HTML + 同一套页设置调用 webContents.print()，
 *     由系统打印对话框 finish，兼容各种打印机驱动；
 *  4) PDF 原文件走 loadURL + print，保留 PDF 自身文字/矢量质量。
 */
const {
  app, BrowserWindow, ipcMain, dialog,
} = require('electron')
const fs = require('fs')
const os = require('os')
const path = require('path')
const crypto = require('crypto')

let inited = false

function esc(s) {
  return String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&#39;')
}

function num(v, fallback) {
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}

function mm(v) {
  return Math.max(0, num(v, 0)) / 25.4
}

function pageSizeOf(c) {
  if (c.paperSize === 'custom') {
    return {
      width: mm(num(c.customWidth, 210)),
      height: mm(num(c.customHeight, 297)),
    }
  }
  const allowed = ['A0', 'A1', 'A2', 'A3', 'A4', 'A5', 'A6', 'Legal', 'Letter', 'Tabloid', 'Ledger']
  return allowed.indexOf(c.paperSize) >= 0 ? c.paperSize : 'A4'
}

function parseRanges(text) {
  const out = []
  for (const part of String(text || '').split(',')) {
    const s = part.trim()
    if (!s) continue
    const m = s.match(/^(\d+)\s*-\s*(\d*)$/)
    if (m) {
      const from = parseInt(m[1], 10)
      const to = m[2] ? parseInt(m[2], 10) : 9999
      if (from > 0 && to >= from) out.push({ from, to })
      continue
    }
    if (/^\d+$/.test(s)) {
      const n = parseInt(s, 10)
      if (n > 0) out.push({ from: n, to: n })
    }
  }
  return out
}

function marginsOf(c) {
  return {
    top: mm(c.marginTop),
    bottom: mm(c.marginBottom),
    left: mm(c.marginLeft),
    right: mm(c.marginRight),
  }
}

function headerTemplate(c) {
  const text = String(c.header || '')
  if (!text) return ''
  return '<div style="font-size:9px;color:#666;width:100%;text-align:center;">' + esc(text) + '</div>'
}

function footerTemplate(c) {
  const text = String(c.footer || '')
  const page = '&nbsp; 第 <span class="pageNumber"></span> / <span class="totalPages"></span> 页'
  return '<div style="font-size:9px;color:#666;width:100%;text-align:center;">'
    + esc(text) + page + '</div>'
}

function pdfOptions(c, title) {
  const scale = Math.max(0.25, Math.min(4, num(c.scale, 100) / 100))
  return {
    landscape: c.orientation === 'landscape',
    printBackground: c.printBackground !== false,
    pageSize: pageSizeOf(c),
    margins: marginsOf(c),
    scale,
    pageRanges: String(c.pageRanges || ''),
    displayHeaderFooter: !!(c.header || c.footer),
    headerTemplate: headerTemplate(c),
    footerTemplate: footerTemplate(c),
    preferCSSPageSize: false,
  }
}

function printOptions(c, title) {
  const scale = Math.max(0.25, Math.min(4, num(c.scale, 100) / 100))
  const ranges = parseRanges(c.pageRanges)
  const o = {
    silent: !!c.silent,
    printBackground: c.printBackground !== false,
    color: c.color !== false,
    deviceName: c.printer || undefined,
    landscape: c.orientation === 'landscape',
    scaleFactor: scale,
    copies: Math.max(1, Math.min(999, Math.floor(num(c.copies, 1)))),
    collate: !!c.collate,
    duplexMode: ['simplex', 'shortEdge', 'longEdge'].indexOf(c.duplex) >= 0 ? c.duplex : 'simplex',
    pagesPerSheet: [1, 2, 4].indexOf(num(c.pagesPerSheet, 1)) >= 0 ? num(c.pagesPerSheet, 1) : 1,
    pageSize: pageSizeOf(c),
    margins: marginsOf(c),
    header: String(c.header || ''),
    footer: String(c.footer || (title ? title + ' · 第 &P 页 / 共 &N 页' : '')),
  }
  if (ranges.length) o.pageRanges = ranges
  return o
}

async function waitForPaint(win) {
  await win.webContents.executeJavaScript(`(async () => {
    if (document.fonts && document.fonts.ready) await document.fonts.ready;
    const imgs = Array.from(document.images || []);
    await Promise.all(imgs.map(img => img.complete ? null : new Promise(resolve => {
      img.onload = img.onerror = resolve;
      setTimeout(resolve, 8000);
    })));
    return true;
  })()`)
}

async function openHtmlWindow(html) {
  const name = 'cc-print-' + crypto.randomBytes(8).toString('hex') + '.html'
  const file = path.join(os.tmpdir(), name)
  await fs.promises.writeFile(file, String(html || ''), 'utf8')
  const win = new BrowserWindow({
    show: false,
    width: 1200,
    height: 900,
    webPreferences: {
      nodeIntegration: false,
      contextIsolation: true,
      sandbox: true,
    },
  })
  win.setMenu(null)
  try {
    await win.loadFile(file)
    await waitForPaint(win)
    return { win, file }
  } catch (e) {
    try { win.destroy() } catch { /* ignore */ }
    try { await fs.promises.unlink(file) } catch { /* ignore */ }
    throw e
  }
}

async function closeHtmlWindow(ctx) {
  if (!ctx) return
  try { ctx.win && ctx.win.destroy() } catch { /* ignore */ }
  if (ctx.file) {
    try { await fs.promises.unlink(ctx.file) } catch { /* ignore */ }
  }
}

async function withHtml(html, fn) {
  const ctx = await openHtmlWindow(html)
  try {
    return await fn(ctx.win)
  } finally {
    await closeHtmlWindow(ctx)
  }
}

function fail(e) {
  return { ok: false, message: (e && e.message) || String(e) }
}

function initPrinting(getMainWindow) {
  if (inited) return
  inited = true

  ipcMain.handle('cc-print-printers', async () => {
    try {
      const win = getMainWindow && getMainWindow()
      const wc = win && !win.isDestroyed() ? win.webContents : BrowserWindow.getFocusedWindow()?.webContents
      const list = wc && wc.getPrintersAsync ? await wc.getPrintersAsync() : []
      return {
        ok: true,
        printers: list.map((p) => ({
          name: p.name,
          displayName: p.displayName || p.name,
          description: p.description || '',
          isDefault: !!p.isDefault,
          status: p.status,
        })),
      }
    } catch (e) {
      // 打印机服务未启动时不能让打印中心整个崩掉，返回空列表并提示导出 PDF。
      return { ok: true, printers: [], warning: (e && e.message) || String(e) }
    }
  })

  ipcMain.handle('cc-print-render', async (_e, payload) => {
    try {
      const c = (payload && payload.config) || {}
      const html = (payload && payload.html) || ''
      const data = await withHtml(html, async (win) =>
        win.webContents.printToPDF(pdfOptions(c, (payload && payload.title) || '')))
      return { ok: true, pdf: data.toString('base64'), bytes: data.length }
    } catch (e) {
      return fail(e)
    }
  })

  ipcMain.handle('cc-print-do', async (_e, payload) => {
    try {
      const c = (payload && payload.config) || {}
      const html = (payload && payload.html) || ''
      await withHtml(html, (win) => new Promise((resolve, reject) => {
        win.webContents.print(printOptions(c, (payload && payload.title) || ''), (success, reason) => {
          if (success) resolve()
          else reject(new Error(reason || '用户取消打印或打印机不可用'))
        })
      }))
      return { ok: true }
    } catch (e) {
      return fail(e)
    }
  })

  ipcMain.handle('cc-print-url', async (_e, payload) => {
    try {
      const c = (payload && payload.config) || {}
      const url = (payload && payload.url) || ''
      if (!/^https?:\/\//i.test(url)) throw new Error('打印链接无效：' + url)
      const title = (payload && payload.title) || ''
      const win = new BrowserWindow({
        show: false,
        width: 1200,
        height: 900,
        webPreferences: { nodeIntegration: false, contextIsolation: true, sandbox: true },
      })
      win.setMenu(null)
      try {
        await win.loadURL(url)
        // Chromium 内置 PDF 插件是异步挂载，给一帧缓冲再发打印。
        await new Promise((r) => setTimeout(r, 800))
        await new Promise((resolve, reject) => {
          win.webContents.print(printOptions(c, title), (success, reason) => {
            if (success) resolve()
            else reject(new Error(reason || '用户取消打印或打印机不可用'))
          })
        })
        return { ok: true }
      } finally {
        try { win.destroy() } catch { /* ignore */ }
      }
    } catch (e) {
      return fail(e)
    }
  })

  ipcMain.handle('cc-print-save-url', async (_e, payload) => {
    try {
      const url = (payload && payload.url) || ''
      if (!/^https?:\/\//i.test(url)) throw new Error('PDF 链接无效：' + url)
      const title = (payload && payload.title) || '打印文档'
      const r = await dialog.showSaveDialog({
        title: '导出 PDF',
        defaultPath: path.join(app.getPath('documents'), title.replace(/[\\/:*?"<>|]/g, '_') + '.pdf'),
        filters: [{ name: 'PDF 文档', extensions: ['pdf'] }],
      })
      if (r.canceled || !r.filePath) return { ok: false, canceled: true }
      const resp = await fetch(url)
      if (!resp.ok) throw new Error('读取 PDF 失败：HTTP ' + resp.status)
      const buf = Buffer.from(await resp.arrayBuffer())
      await fs.promises.writeFile(r.filePath, buf)
      return { ok: true, path: r.filePath }
    } catch (e) {
      return fail(e)
    }
  })

  ipcMain.handle('cc-print-save-pdf', async (_e, payload) => {
    try {
      const c = (payload && payload.config) || {}
      const html = (payload && payload.html) || ''
      const title = (payload && payload.title) || '打印文档'
      const r = await dialog.showSaveDialog({
        title: '导出 PDF',
        defaultPath: path.join(app.getPath('documents'), title.replace(/[\\/:*?"<>|]/g, '_') + '.pdf'),
        filters: [{ name: 'PDF 文档', extensions: ['pdf'] }],
      })
      if (r.canceled || !r.filePath) return { ok: false, canceled: true }
      const data = await withHtml(html, async (win) =>
        win.webContents.printToPDF(pdfOptions(c, title)))
      await fs.promises.writeFile(r.filePath, data)
      return { ok: true, path: r.filePath }
    } catch (e) {
      return fail(e)
    }
  })
}

module.exports = {
  initPrinting,
  parseRanges,
  pageSizeOf,
  printOptions,
  pdfOptions,
}
