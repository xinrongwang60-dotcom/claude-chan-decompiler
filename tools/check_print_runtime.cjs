/**
 * tools/check_print_runtime.cjs —— v3.11.0 打印中心运行时回归
 *
 * 不启动 Electron、不连接真实打印机。注入假 electron 后驱动真实 print.cjs，
 * 验证 IPC 注册、打印机枚举、页设置转换和页码范围解析。
 */
const Module = require('module')
const path = require('path')

const originalLoad = Module._load
const handlers = {}

const fakePrinter = {
  name: 'FAKE_PRINTER',
  displayName: 'Fake Printer',
  description: 'Regression printer',
  isDefault: true,
  status: 0,
  options: { 'kDemo': 'value' },
}

const fakeElectron = {
  app: {
    getPath: () => process.cwd(),
  },
  BrowserWindow: {
    getFocusedWindow: () => ({
      isDestroyed: () => false,
      webContents: {
        async getPrintersAsync() { return [fakePrinter] },
      },
    }),
  },
  ipcMain: {
    handle(channel, fn) { handlers[channel] = fn },
  },
  dialog: {
    async showSaveDialog() { return { canceled: true } },
  },
}

Module._load = function (request) {
  if (request === 'electron') return fakeElectron
  return originalLoad.apply(this, arguments)
}

let printing
try {
  printing = require(path.join(__dirname, '..', 'web', 'electron', 'print.cjs'))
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
    printing.initPrinting(() => null)
    passed += ok(!!handlers['cc-print-printers'], '注册打印机枚举 IPC')
    passed += ok(!!handlers['cc-print-render'], '注册打印预览 IPC')
    passed += ok(!!handlers['cc-print-do'], '注册系统打印 IPC')
    passed += ok(!!handlers['cc-print-url'], '注册 PDF 打印 IPC')
    passed += ok(!!handlers['cc-print-save-pdf'], '注册 PDF 导出 IPC')
    passed += ok(!!handlers['cc-print-save-url'], '注册原 PDF 导出 IPC')

    const r = await handlers['cc-print-printers']({})
    passed += ok(r && r.ok && r.printers.length === 1, '枚举系统打印机')
    passed += ok(r.printers[0].name === 'FAKE_PRINTER', '返回系统打印机设备名')

    const ranges = printing.parseRanges('1-3,5,8-')
    passed += ok(ranges.length === 3, '解析多段页码范围')
    passed += ok(ranges[0].from === 1 && ranges[0].to === 3, '解析闭合页码段')
    passed += ok(ranges[1].from === 5 && ranges[1].to === 5, '解析单页页码')
    passed += ok(ranges[2].from === 8 && ranges[2].to > 8, '解析开放页码段')

    const custom = printing.pageSizeOf({ paperSize: 'custom', customWidth: 210, customHeight: 297 })
    passed += ok(custom.width > 8.2 && custom.width < 8.3, '自定义纸张宽度转英寸')
    passed += ok(custom.height > 11.6 && custom.height < 11.8, '自定义纸张高度转英寸')
    passed += ok(printing.pageSizeOf({ paperSize: 'unknown' }) === 'A4', '非法纸张回落 A4')

    const o = printing.printOptions({
      printer: 'FAKE_PRINTER',
      copies: 3,
      pageRanges: '2-4',
      orientation: 'landscape',
      scale: 120,
      color: false,
      duplex: 'longEdge',
      collate: true,
      pagesPerSheet: 2,
      marginTop: 10,
      printBackground: true,
    }, '回归文档')
    passed += ok(o.deviceName === 'FAKE_PRINTER', '打印配置传入系统打印机')
    passed += ok(o.copies === 3 && o.landscape === true, '份数与方向配置')
    passed += ok(Math.abs(o.scaleFactor - 1.2) < 0.001, '缩放百分比转换')
    passed += ok(o.color === false, '灰度打印配置')
    passed += ok(o.duplexMode === 'longEdge' && o.collate === true, '双面与逐份配置')
    passed += ok(o.pagesPerSheet === 2, '每张纸页数配置')
    passed += ok(o.pageRanges.length === 1 && o.pageRanges[0].from === 2, '页码范围传给打印 API')
    passed += ok(Math.abs(o.margins.top - 10 / 25.4) < 0.001, '页边距毫米转英寸')

    const pdf = printing.pdfOptions({
      paperSize: 'A4',
      pageRanges: '1-2,5',
      scale: 150,
      header: '标题',
      footer: '页脚',
    })
    passed += ok(pdf.pageRanges === '1-2,5', 'PDF 预览页码范围')
    passed += ok(Math.abs(pdf.scale - 1.5) < 0.001, 'PDF 预览缩放')
    passed += ok(pdf.displayHeaderFooter === true && pdf.headerTemplate.includes('标题'), 'PDF 页眉配置')

    console.log('printRuntime: ' + passed + ' passed, 0 failed')
    return 0
  } catch (e) {
    console.error('printRuntime FAILED: ' + (e && e.message ? e.message : String(e)))
    return 1
  }
}

main().then((code) => process.exit(code))
