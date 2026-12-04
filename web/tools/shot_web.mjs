/**
 * shot_web.mjs —— Vue 前端界面截图验证
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 用法：node tools/shot_web.mjs <baseUrl> <outDir>
 * 截图内容：欢迎页 / 打开工程后 / 查找对话框 / AI 面板 / 设置中心
 */
import { chromium } from 'playwright-core'
import fs from 'node:fs'
import path from 'node:path'

const base = process.argv[2] || 'http://127.0.0.1:5180'
const outDir = process.argv[3] || path.resolve('shots')
fs.mkdirSync(outDir, { recursive: true })

const exeCandidates = [
  process.env.LOCALAPPDATA + '\\ms-playwright\\chromium-1255\\chrome-win\\chrome.exe',
  process.env.LOCALAPPDATA + '\\ms-playwright\\chromium_headless_shell-1255\\chrome-win\\headless_shell.exe',
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
]

function findExe() {
  for (const p of exeCandidates) {
    if (p && fs.existsSync(p)) return p
  }
  return null
}

const exe = findExe()
if (!exe) {
  console.error('NO_BROWSER')
  process.exit(2)
}
console.log('BROWSER=' + exe)

const browser = await chromium.launch({
  executablePath: exe,
  args: ['--no-sandbox', '--disable-gpu'],
})
const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 } })
const page = await ctx.newPage()

const errors = []
page.on('console', (m) => {
  if (m.type() === 'error') errors.push('[console] ' + m.text())
})
page.on('pageerror', (e) => errors.push('[pageerror] ' + e.message))

async function shot(name) {
  const p = path.join(outDir, name + '.png')
  await page.screenshot({ path: p })
  console.log('SHOT ' + p)
}

await page.goto(base, { waitUntil: 'networkidle', timeout: 30000 })
await page.waitForTimeout(1500)
await shot('01-welcome')

// 打开工程：用后端接口直接打开一个 jar，再刷新
const token = await page.evaluate(async () => {
  const r = await fetch('/api/bootstrap')
  const j = await r.json()
  return j.token
})
console.log('TOKEN=' + token)

const jarPath = process.argv[4] || 'D:/wxr-tools/decompiler-cn/lib/cfr-bcv.jar'
const opened = await page.evaluate(
  async ([tk, p]) => {
    const r = await fetch('/api/project/open', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-CC-Token': tk },
      body: JSON.stringify({ path: p }),
    })
    return await r.text()
  },
  [token, jarPath],
)
console.log('OPEN=' + opened.slice(0, 200))

await page.reload({ waitUntil: 'networkidle' })
await page.waitForTimeout(1500)
await shot('02-project')

// 打开第一个文件
const clicked = await page.evaluate(() => {
  const el = document.querySelector('.cc-tree-file, .cc-tree-item, [class*="tree"] [class*="file"]')
  if (el) {
    el.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    return el.textContent
  }
  return null
})
console.log('CLICKED=' + clicked)
await page.waitForTimeout(2000)
await shot('03-file')

// 查找对话框
try {
  await page.keyboard.press('Control+f')
  await page.waitForTimeout(800)
  await shot('04-find')
  await page.keyboard.press('Escape')
} catch (e) {
  console.log('FIND_ERR=' + e.message)
}

// AI 面板
try {
  const aiBtn = page.locator('button:has-text("AI 助手")').first()
  if (await aiBtn.count()) {
    await aiBtn.click()
    await page.waitForTimeout(1000)
    await shot('05-ai')
  }
} catch (e) {
  console.log('AI_ERR=' + e.message)
}

// 设置中心
try {
  await page.locator('button:has-text("菜单")').first().click()
  await page.waitForTimeout(500)
  await page.locator('text=设置').first().click()
  await page.waitForTimeout(1000)
  await shot('06-settings')
} catch (e) {
  console.log('SET_ERR=' + e.message)
}

console.log('ERRORS=' + errors.length)
for (const e of errors.slice(0, 20)) console.log('  ' + e)

await browser.close()
