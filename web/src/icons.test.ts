/**
 * icons.test.ts —— 模板里用到的图标必须真的注册过（v3.19.1）
 *
 * 踩过的坑：`<el-icon><warning /></el-icon>` 写了，但 `Warning` 从没进过 main.ts
 * 的 ICONS 表。Vue 找不到组件不报错、不崩溃，只是**渲染成空白**——顶栏审计按钮
 * 因此一直是个空圆圈，肉眼看着像「按钮没做完」，实际上线好几个版本没人发现。
 * 这条用例把「模板 ⊂ 注册表」变成硬约束。
 */
import { describe, it, expect } from 'vitest'
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'

const SRC = dirname(fileURLToPath(import.meta.url))

/** 从 main.ts 的 `const ICONS = { ... }` 里读出注册名（支持 `A,` 与 `K: V,` 两种写法）。 */
function registeredIcons(): Set<string> {
  const text = readFileSync(join(SRC, 'main.ts'), 'utf8')
  const block = text.split('const ICONS = {')[1].split('}')[0]
  const out = new Set<string>()
  for (const raw of block.split('\n')) {
    const line = raw.split('//')[0].trim().replace(/,$/, '')
    if (!line) continue
    out.add((line.includes(':') ? line.split(':')[0] : line).trim())
  }
  return out
}

/** 递归收集 .vue 文件。 */
function vueFiles(dir: string): string[] {
  const out: string[] = []
  for (const name of readdirSync(dir)) {
    const full = join(dir, name)
    if (statSync(full).isDirectory()) out.push(...vueFiles(full))
    else if (name.endsWith('.vue')) out.push(full)
  }
  return out
}

/** kebab-case → PascalCase，例如 `document-copy` → `DocumentCopy`。 */
function pascal(name: string): string {
  return name
    .split('-')
    .map((s) => s.charAt(0).toUpperCase() + s.slice(1))
    .join('')
}

describe('图标注册', () => {
  const registered = registeredIcons()

  it('main.ts 里注册了图标', () => {
    expect(registered.size).toBeGreaterThan(10)
    expect(registered.has('Setting')).toBe(true)
  })

  it('模板中 <el-icon><xxx /></el-icon> 用到的图标全部已注册', () => {
    const missing: string[] = []
    for (const file of vueFiles(SRC)) {
      const text = readFileSync(file, 'utf8')
      const re = /<el-icon[^>]*>\s*<([a-z][a-z0-9]*(?:-[a-z0-9]+)*)\s*\/>\s*<\/el-icon>/g
      for (const m of text.matchAll(re)) {
        const name = pascal(m[1])
        if (!registered.has(name)) missing.push(`${name}（${file.slice(SRC.length + 1)}）`)
      }
    }
    expect([...new Set(missing)]).toEqual([])
  })

  it('审计按钮的告警图标已注册（v3.19.1 修复：以前渲染成空白圆）', () => {
    expect(registered.has('Warning')).toBe(true)
  })

  it('复制完整路径图标已注册（顶栏快捷操作）', () => {
    expect(registered.has('DocumentCopy')).toBe(true)
  })
})
