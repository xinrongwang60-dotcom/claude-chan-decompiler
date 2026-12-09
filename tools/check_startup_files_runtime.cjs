/**
 * tools/check_startup_files_runtime.cjs —— v3.12.1 图标拖放启动运行时回归
 *
 * 不启动 Electron，注入假 app/ipcMain 驱动真实 startup-files.cjs：
 * 验证单实例锁、argv 解析（空格/中文/开关/目录）、second-instance、
 * open-file、队列去重与拉取清空、抢锁失败不再入队。
 */
const assert = require('assert')
const fs = require('fs')
const os = require('os')
const path = require('path')

const mod = require('../web/electron/startup-files.cjs')
const { extractOpenPaths, createOpenQueue, initStartupFiles } = mod

let pass = 0, fail = 0
function check(name, fn) {
  try { fn(); pass++; console.log('PASS ' + name) }
  catch (e) { fail++; console.log('FAIL ' + name + ' :: ' + (e && e.message)) }
}

// 真实临时文件（含空格 + 中文名），确保解析不靠扩展名/编码
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'cc-startup-'))
const fileSpace = path.join(tmp, 'report final.jar')
const fileCn = path.join(tmp, '报表 v2.docx')
fs.writeFileSync(fileSpace, 'x')
fs.writeFileSync(fileCn, 'y')
const subdir = path.join(tmp, 'subfolder')
fs.mkdirSync(subdir)

check('argv 解析：跳过程序自身/开关/相对点/不存在路径，保留空格与中文文件', () => {
  const args = [
    process.execPath,
    '-–flag', '--port=0', '--type=renderer', '.', '..',
    path.join(tmp, 'missing.txt'),
    fileSpace, fileCn,
  ]
  const got = extractOpenPaths(args, { cwd: tmp })
  assert.deepStrictEqual(got, [fileSpace, fileCn])
})

check('v3.13.1 argv 解析：拖文件夹到图标时目录也入队（不再空白）', () => {
  const args = [process.execPath, subdir, fileSpace, tmp]
  const got = extractOpenPaths(args, { cwd: tmp })
  assert.deepStrictEqual(got, [subdir, fileSpace, tmp])
})

check('v3.13.1 allowDirs=false 时仍可跳过目录（兼容旧行为）', () => {
  const args = [process.execPath, subdir, fileSpace]
  const got = extractOpenPaths(args, { cwd: tmp, allowDirs: false })
  assert.deepStrictEqual(got, [fileSpace])
})

check('argv 解析：重复路径去重', () => {
  const got = extractOpenPaths([process.execPath, fileSpace, fileSpace, fileCn], { cwd: tmp })
  assert.strictEqual(got.length, 2)
})

check('argv 解析：非数组安全返回空', () => {
  assert.deepStrictEqual(extractOpenPaths(null), [])
})

check('队列：入队去重 / 拉取后清空', () => {
  const q = createOpenQueue()
  assert.strictEqual(q.enqueue([fileSpace, fileSpace, fileCn]), 2)
  assert.strictEqual(q.size, 2)
  const drained = q.drain()
  assert.deepStrictEqual(drained, [fileSpace, fileCn])
  assert.strictEqual(q.size, 0)
  assert.deepStrictEqual(q.drain(), [])
})

function fakeElectron(lockResult) {
  const events = {}
  const handlers = {}
  return {
    events, handlers,
    app: {
      requestSingleInstanceLock: () => lockResult,
      on: (name, fn) => { (events[name] = events[name] || []).push(fn) },
    },
    ipcMain: {
      handle: (channel, fn) => { handlers[channel] = fn },
    },
  }
}

check('抢到锁：argv 入队 + 注册 second-instance/open-file/IPC', () => {
  const e = fakeElectron(true)
  let notified = 0
  const r = initStartupFiles(e, {
    argv: [process.execPath, '-x', fileSpace],
    existsSync: fs.existsSync, statSync: fs.statSync,
    onFiles: () => { notified++ },
  })
  assert.strictEqual(r.gotLock, true)
  assert.strictEqual(r.queue.size, 1)
  assert.strictEqual(notified, 1)
  assert.strictEqual(typeof e.handlers['cc-consume-open-files'], 'function')
  assert.ok(e.events['second-instance'] && e.events['second-instance'].length === 1)
  assert.ok(e.events['open-file'] && e.events['open-file'].length === 1)
})

check('second-instance：新 argv 追加到队列，并触发激活回调', () => {
  const e = fakeElectron(true)
  let activated = 0
  const r = initStartupFiles(e, {
    argv: [process.execPath, fileSpace],
    onSecondInstance: () => { activated++ },
  })
  e.events['second-instance'][0]({}, [process.execPath, fileCn])
  assert.strictEqual(r.queue.size, 2)
  assert.strictEqual(activated, 1)
})

check('open-file：preventDefault 后入队（macOS Finder）', () => {
  const e = fakeElectron(true)
  const r = initStartupFiles(e, { argv: [] })
  let prevented = 0
  e.events['open-file'][0]({ preventDefault: () => { prevented++ } }, fileCn)
  assert.strictEqual(prevented, 1)
  assert.deepStrictEqual(r.queue.drain(), [fileCn])
})

check('IPC 拉取：返回并清空队列，重复拉取为空', () => {
  const e = fakeElectron(true)
  initStartupFiles(e, { argv: [process.execPath, fileSpace, fileCn] })
  const first = e.handlers['cc-consume-open-files']()
  const second = e.handlers['cc-consume-open-files']()
  assert.deepStrictEqual(first, [fileSpace, fileCn])
  assert.deepStrictEqual(second, [])
})

check('抢锁失败：不入队、不注册事件（交已存在实例处理）', () => {
  const e = fakeElectron(false)
  const r = initStartupFiles(e, { argv: [process.execPath, fileSpace] })
  assert.strictEqual(r.gotLock, false)
  assert.strictEqual(r.queue.size, 0)
  assert.deepStrictEqual(e.events, {})
  assert.deepStrictEqual(e.handlers, {})
})

try { fs.rmSync(tmp, { recursive: true, force: true }) } catch { /* ignore */ }

console.log('\nstartup-files: ' + pass + ' passed, ' + fail + ' failed')
if (fail > 0) process.exit(1)
