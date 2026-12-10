/**
 * previewLang.test.ts —— 包内条目的高亮语言判定（v3.20.0）
 *
 * 起因：ArchiveViewer 以前用 <pre> 吐纯文本，application.yml / logback.xml /
 * 反编译出来的源码全是一片黑字。现在按扩展名给 Monaco 语言，这批用例保证
 * 常见配置文件不会再退回 plaintext。
 */
import { describe, it, expect } from 'vitest'
import { previewLang } from './previewLang'

describe('previewLang', () => {
  it('配置文件按扩展名命中语言', () => {
    expect(previewLang('BOOT-INF/classes/application.yml')).toBe('yaml')
    expect(previewLang('BOOT-INF/classes/application.yaml')).toBe('yaml')
    expect(previewLang('BOOT-INF/classes/logback.xml')).toBe('xml')
    expect(previewLang('META-INF/MANIFEST.MF')).toBe('ini')
    expect(previewLang('WEB-INF/classes/jdbc.properties')).toBe('ini')
  })

  it('源码与脚本按扩展名命中语言', () => {
    expect(previewLang('com/lims/Constants.java')).toBe('java')
    expect(previewLang('static/app.js')).toBe('javascript')
    expect(previewLang('static/style.css')).toBe('css')
    expect(previewLang('WEB-INF/web.xml')).toBe('xml')
  })

  it('无扩展名 / 生僻扩展名退回内容嗅探', () => {
    expect(previewLang('Dockerfile')).toBe('dockerfile')
    expect(previewLang('unknown.bin', 'server:\n  port: 8091\n')).toBeTruthy()
  })

  it('Windows 反斜杠路径也能取到扩展名', () => {
    expect(previewLang('BOOT-INF\\classes\\application.yml')).toBe('yaml')
  })
})
