/**
 * locales.test.ts —— 语言包一致性测试（v3.17.1）
 *
 * 为什么需要这个测试：
 * v3.17.0 新增的安全审计面板与多根工作区，界面文案一度是硬编码中文，
 * 英文用户会看到纯中文界面。补完 i18n 后必须有一道门禁，防止以后
 * 只改 zh.ts 忘了 en.ts（或反之），导致某语言下出现裸 key 或英文串。
 *
 * 约定：zh 为基准语言，en 必须与 zh 的键集完全一致；其余 10 种语言
 * 走回退（fallbackLocale=en），不参与键集比对。
 */
import { describe, expect, it } from 'vitest'
import zh from '@/locales/zh'
import en from '@/locales/en'

type Dict = Record<string, any>

/** 把嵌套字典拍平成 `a.b.c` 形式的键列表。 */
function flatten(obj: Dict, prefix = ''): string[] {
  const out: string[] = []
  for (const [k, v] of Object.entries(obj)) {
    const key = prefix ? `${prefix}.${k}` : k
    if (v && typeof v === 'object' && !Array.isArray(v)) out.push(...flatten(v as Dict, key))
    else out.push(key)
  }
  return out.sort()
}

const zhKeys = flatten(zh as Dict)
const enKeys = flatten(en as Dict)

describe('语言包 zh / en 一致性', () => {
  it('顶层分组一致', () => {
    expect(Object.keys(zh as Dict).sort()).toEqual(Object.keys(en as Dict).sort())
  })

  it('en 不缺 zh 的键', () => {
    const missing = zhKeys.filter((k) => !enKeys.includes(k))
    expect(missing, `en.ts 缺少：${missing.join(', ')}`).toEqual([])
  })

  it('en 没有多余键', () => {
    const extra = enKeys.filter((k) => !zhKeys.includes(k))
    expect(extra, `en.ts 多余：${extra.join(', ')}`).toEqual([])
  })

  it('每条文案都是非空字符串', () => {
    const bad: string[] = []
    for (const [name, dict] of [
      ['zh', zh],
      ['en', en],
    ] as const) {
      const walk = (o: Dict, p = '') => {
        for (const [k, v] of Object.entries(o)) {
          const key = p ? `${p}.${k}` : k
          if (v && typeof v === 'object') walk(v as Dict, key)
          else if (typeof v !== 'string' || !v.trim()) bad.push(`${name}:${key}`)
        }
      }
      walk(dict as Dict)
    }
    expect(bad, `空文案：${bad.join(', ')}`).toEqual([])
  })

  it('插值占位符两语言一致（防止翻译时漏掉 {n} 之类）', () => {
    const placeholders = (s: string) => (s.match(/\{[a-zA-Z0-9_]+\}/g) || []).sort()
    const bad: string[] = []
    for (const key of zhKeys) {
      const pick = (o: Dict) => key.split('.').reduce<any>((acc, part) => acc?.[part], o)
      const a = pick(zh as Dict)
      const b = pick(en as Dict)
      if (typeof a !== 'string' || typeof b !== 'string') continue
      if (placeholders(a).join() !== placeholders(b).join()) {
        bad.push(`${key} (zh=${placeholders(a).join('') || '-'} en=${placeholders(b).join('') || '-'})`)
      }
    }
    expect(bad, `占位符不一致：${bad.join('; ')}`).toEqual([])
  })

  it('v3.17.0 新增界面已全部国际化', () => {
    // 审计面板与多根工作区的关键键必须存在，否则就是回退成了硬编码中文
    for (const key of [
      'audit.title',
      'audit.scanning',
      'audit.failed',
      'audit.grade',
      'audit.sevCritical',
      'audit.sevHigh',
      'audit.sevMedium',
      'audit.sevLow',
      'audit.sevInfo',
      'audit.hits',
      'audit.moreHits',
      'audit.fix',
      'audit.libs',
      'audit.note',
      'audit.rescan',
      'audit.copyPrompt',
      'audit.copyMd',
      'audit.export',
      'tree.archiveTag',
      'tree.opened',
      'tree.add',
      'tree.addTitle',
      'tree.closeRoot',
      'tree.kindFolder',
      'tree.kindArchive',
      'tree.kindApk',
      'tree.kindDex',
      'tree.kindClass',
      'tree.kindFile',
      'app.menuAudit',
    ]) {
      expect(zhKeys, `zh 缺少 ${key}`).toContain(key)
      expect(enKeys, `en 缺少 ${key}`).toContain(key)
    }
  })
})
