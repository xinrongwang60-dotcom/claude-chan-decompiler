/**
 * printContent.test.ts —— 打印配置送 IPC 前的摊平逻辑（v3.19.1）
 *
 * 起因：打印中心一打开就红字「打印预览失败：An object could not be cloned.」。
 * 根因是 config 是 ref 包出来的 reactive Proxy，而 Electron 的 ipcRenderer.invoke
 * 走结构化克隆，遇到 Proxy 直接抛 DataCloneError。这组用例把这条约束钉住。
 */
import { describe, it, expect } from 'vitest'
import { reactive, ref } from 'vue'
import { DEFAULT_PRINT_CONFIG, plainPrintConfig, buildPrintPayload } from './printContent'
import type { TabItem } from '@/stores/app'

describe('plainPrintConfig', () => {
  it('把 reactive Proxy 摊平成普通对象', () => {
    const cfg = reactive({ ...DEFAULT_PRINT_CONFIG })
    const plain = plainPrintConfig(cfg)
    // 结构化克隆是 IPC 的真实约束：Proxy 过不去，普通对象能过
    expect(() => structuredClone(cfg)).toThrow()
    expect(() => structuredClone(plain)).not.toThrow()
  })

  it('ref 包出来的 .value 同样能摊平', () => {
    const cfg = ref({ ...DEFAULT_PRINT_CONFIG, copies: 3 })
    const plain = plainPrintConfig(cfg.value)
    expect(() => structuredClone(plain)).not.toThrow()
    expect(plain.copies).toBe(3)
  })

  it('字段值原样保留', () => {
    const cfg = reactive({
      ...DEFAULT_PRINT_CONFIG,
      paperSize: 'A3' as const,
      orientation: 'landscape' as const,
      marginLeft: 22,
      header: '内部资料',
    })
    expect(plainPrintConfig(cfg)).toEqual({ ...cfg })
  })

  it('是深拷贝，改副本不影响原配置', () => {
    const cfg = reactive({ ...DEFAULT_PRINT_CONFIG })
    const plain = plainPrintConfig(cfg)
    plain.copies = 99
    plain.marginTop = 0
    expect(cfg.copies).toBe(1)
    expect(cfg.marginTop).toBe(15)
  })

  it('返回值不带响应式标记（set 后不触发依赖）', () => {
    const cfg = reactive({ ...DEFAULT_PRINT_CONFIG })
    const plain = plainPrintConfig(cfg)
    expect(Object.keys(plain).sort()).toEqual(Object.keys(DEFAULT_PRINT_CONFIG).sort())
  })
})

describe('buildPrintPayload', () => {
  const tab = {
    key: 'doc:1',
    title: '说明.md',
    kind: 'text',
    sourcePath: 'D:/proj/说明.md',
    text: '# 标题\n\n正文',
  } as unknown as TabItem

  it('纯文本走 html 模式，且 payload 可结构化克隆', () => {
    const p = buildPrintPayload(tab, { ...DEFAULT_PRINT_CONFIG })
    expect(p.mode).toBe('html')
    expect(p.html).toContain('正文')
    expect(() => structuredClone(p)).not.toThrow()
  })

  it('reactive 配置也能直接生成 payload（本地调用不受 Proxy 影响）', () => {
    const cfg = reactive({ ...DEFAULT_PRINT_CONFIG, color: false })
    const p = buildPrintPayload(tab, cfg)
    // 关掉彩色打印 → body 挂灰度类
    expect(p.html).toContain('cc-print-gray')
  })

  it('PDF 文件走 pdf 模式，直接复用原文件 URL', () => {
    const pdf = { ...tab, kind: 'pdf', mediaUrl: 'http://127.0.0.1:1/api/media?p=x.pdf' } as unknown as TabItem
    const p = buildPrintPayload(pdf, { ...DEFAULT_PRINT_CONFIG })
    expect(p.mode).toBe('pdf')
    expect(p.url).toContain('.pdf')
    expect(p.html).toBe('')
  })
})
