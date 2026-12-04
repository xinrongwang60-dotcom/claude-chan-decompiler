/**
 * shot_cdp.mjs —— Vue 前端界面截图（Chrome DevTools Protocol，免 playwright 依赖）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 用法：node tools/shot_cdp.mjs <baseUrl> <outDir>
 * 原理：用 Edge 的 --headless=new --screenshot 或直接 CDP 协议。
 * 这里走 CDP：启动浏览器带 --remote-debugging-port，再用 WebSocket 驱动 Page.captureScreenshot。
 */
import { spawn } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import http from 'node:http'

const base = process.argv[2] || 'http://127.0.0.1:5180'
const outDir = path.resolve(process.argv[3] || 'shots')
fs.mkdirSync(outDir, { recursive: true })

const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9333

if (!fs.existsSync(EDGE)) {
  console.error('NO_EDGE')
  process.exit(2)
}

const profile = path.join(process.env.TEMP || 'C:\\Temp', 'cc-cdp-profile')
fs.mkdirSync(profile, { recursive: true })

const child = spawn(EDGE, [
  '--headless=new',
  '--disable-gpu',
  '--no-sandbox',
  '--no-first-run',
  '--disable-extensions',
  '--hide-scrollbars',
  '--window-size=1440,900',
  `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${profile}`,
  'about:blank',
], { stdio: 'ignore' })

function sleep(ms) {
  return new Promise((r) => setTimeout(r, ms))
}

async function getWsUrl() {
  for (let i = 0; i < 40; i++) {
    const url = await new Promise((resolve) => {
      http
        .get(`http://127.0.0.1:${PORT}/json/version`, (res) => {
          let d = ''
          res.on('data', (c) => (d += c))
          res.on('end', () => resolve(d))
        })
        .on('error', () => resolve(''))
    })
    if (url) {
      try {
        return JSON.parse(url).webSocketDebuggerUrl
      } catch {
        /* 继续等 */
      }
    }
    await sleep(500)
  }
  return ''
}

const wsUrl = await getWsUrl()
if (!wsUrl) {
  console.error('NO_CDP')
  child.kill()
  process.exit(3)
}
console.log('CDP=' + wsUrl)

// 极简 CDP 客户端（只用 Node 内置 WebSocket）
const ws = new WebSocket(wsUrl)
let msgId = 0
const pending = new Map()
const events = []

await new Promise((resolve, reject) => {
  ws.onopen = resolve
  ws.onerror = (e) => reject(new Error('ws error'))
})

ws.onmessage = (ev) => {
  const m = JSON.parse(ev.data)
  if (m.id && pending.has(m.id)) {
    const { resolve, reject } = pending.get(m.id)
    pending.delete(m.id)
    if (m.error) reject(new Error(JSON.stringify(m.error)))
    else resolve(m.result)
  } else if (m.method) {
    events.push(m)
  }
}

function send(method, params = {}, sessionId) {
  const id = ++msgId
  const payload = { id, method, params }
  if (sessionId) payload.sessionId = sessionId
  ws.send(JSON.stringify(payload))
  return new Promise((resolve, reject) => {
    pending.set(id, { resolve, reject })
    setTimeout(() => {
      if (pending.has(id)) {
        pending.delete(id)
        reject(new Error('timeout: ' + method))
      }
    }, 60000)
  })
}

// 开新标签页并 attach
const { targetId } = await send('Target.createTarget', { url: 'about:blank' })
const { sessionId } = await send('Target.attachToTarget', { targetId, flatten: true })

await send('Page.enable', {}, sessionId)
await send('Runtime.enable', {}, sessionId)
await send('Log.enable', {}, sessionId)
await send('Emulation.setDeviceMetricsOverride',
  { width: 1440, height: 900, deviceScaleFactor: 1, mobile: false }, sessionId)

async function goto(url, waitMs = 2500) {
  await send('Page.navigate', { url }, sessionId)
  await sleep(waitMs)
}

async function evalJs(expr) {
  const r = await send('Runtime.evaluate',
    { expression: expr, awaitPromise: true, returnByValue: true }, sessionId)
  return r?.result?.value
}

async function shot(name) {
  const r = await send('Page.captureScreenshot', { format: 'png' }, sessionId)
  const p = path.join(outDir, name + '.png')
  fs.writeFileSync(p, Buffer.from(r.data, 'base64'))
  console.log('SHOT ' + p)
}

await goto(base, 3500)
await shot('01-welcome')

// 打开工程
const token = await evalJs(`(async () => (await (await fetch('/api/bootstrap')).json()).token)()`)
console.log('TOKEN=' + token)
const jarPath = process.argv[4] || 'D:/wxr-tools/decompiler-cn/lib/cfr-bcv.jar'
const opened = await evalJs(
  `(async () => {
     const r = await fetch('/api/project/open', {
       method: 'POST',
       headers: {'Content-Type':'application/json','X-CC-Token':'${token}'},
       body: JSON.stringify({path:'${jarPath}'})
     });
     return await r.text();
   })()`,
)
console.log('OPEN=' + String(opened).slice(0, 200))

await goto(base, 3500)
await shot('02-project')

// 点开第一个文件：先展开目录找到 .java 节点
await evalJs(`(() => {
  const expand = document.querySelectorAll('.el-tree-node__expand-icon');
  for (let i = 0; i < Math.min(expand.length, 6); i++) expand[i].click();
  return expand.length;
})()`)
await sleep(1200)
const clicked = await evalJs(`(() => {
  const nodes = document.querySelectorAll('.el-tree-node__content');
  let n = 0;
  for (const el of nodes) {
    const t = el.textContent || '';
    if (t.includes('.class') || t.includes('.java') || t.includes('.MF')) {
      el.dispatchEvent(new MouseEvent('click', {bubbles:true}));
      n++;
      if (n >= 1) return t.trim().slice(0,80);
    }
  }
  return null;
})()`)
console.log('CLICKED=' + clicked)
await sleep(3500)
await shot('03-file')

// AI 面板
await evalJs(`(() => {
  const b = [...document.querySelectorAll('button')].find(x => x.textContent.includes('AI'));
  if (b) b.click();
  return !!b;
})()`)
await sleep(1500)
await shot('04-ai')

// 查找对话框
await evalJs(`(() => {
  document.dispatchEvent(new KeyboardEvent('keydown', {key:'f', ctrlKey:true, bubbles:true}));
  return true;
})()`)
await sleep(1200)
await shot('05-find')

// 菜单
await evalJs(`(() => {
  const b = [...document.querySelectorAll('button')].find(x => x.textContent.includes('菜单'));
  if (b) b.click();
  return !!b;
})()`)
await sleep(1000)
await shot('06-menu')

// 收集控制台错误
const errs = events.filter(
  (e) =>
    (e.method === 'Log.entryAdded' && e.params?.entry?.level === 'error') ||
    e.method === 'Runtime.exceptionThrown',
)
console.log('ERRORS=' + errs.length)
for (const e of errs.slice(0, 15)) {
  console.log('  ' + JSON.stringify(e.params).slice(0, 300))
}

ws.close()
child.kill()
console.log('DONE')
process.exit(0)
