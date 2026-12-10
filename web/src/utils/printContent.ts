/**
 * printContent.ts —— v3.11.0 统一打印内容生成
 *
 * 目标：把当前标签页转成一份适合打印的独立 HTML。
 * 这份 HTML 会先被 Electron 渲染成 PDF 供打印预览使用，
 * 再用同一份 HTML + 同一套页设置发给系统打印机，保证「预览=输出」。
 */
import { api } from '@/api/client'
import type { OfficeChart, TabItem } from '@/stores/app'

export type PaperSize = 'A4' | 'A5' | 'A3' | 'Letter' | 'Legal' | 'Tabloid' | 'Ledger' | 'custom'

export interface PrintConfig {
  printer: string
  copies: number
  pageRanges: string
  paperSize: PaperSize
  customWidth: number
  customHeight: number
  orientation: 'portrait' | 'landscape'
  marginTop: number
  marginBottom: number
  marginLeft: number
  marginRight: number
  scale: number
  printBackground: boolean
  color: boolean
  duplex: 'simplex' | 'longEdge' | 'shortEdge'
  collate: boolean
  pagesPerSheet: number
  silent: boolean
  header: string
  footer: string
}

export const DEFAULT_PRINT_CONFIG: PrintConfig = {
  printer: '',
  copies: 1,
  pageRanges: '',
  paperSize: 'A4',
  customWidth: 210,
  customHeight: 297,
  orientation: 'portrait',
  marginTop: 15,
  marginBottom: 15,
  marginLeft: 15,
  marginRight: 15,
  scale: 100,
  printBackground: true,
  color: true,
  duplex: 'simplex',
  collate: false,
  pagesPerSheet: 1,
  silent: false,
  header: '',
  footer: '',
}

/**
 * v3.19.1：把打印配置摊平成普通对象。
 *
 * 打印中心的 config 是 `ref()` 包出来的 reactive Proxy，而 Electron 的
 * `ipcRenderer.invoke` 走结构化克隆——**结构化克隆不认 Proxy**，会直接抛
 * `An object could not be cloned.`，表现为打印预览一片空白 + 红字报错。
 * 送 IPC 前必须先过这一道（JSON 序列化只读属性，不触发任何响应式副作用）。
 */
export function plainPrintConfig(config: PrintConfig): PrintConfig {
  return JSON.parse(JSON.stringify(config)) as PrintConfig
}

export interface PrintPayload {
  /** pdf：直接用原 PDF 预览/打印；html：走本模块生成的打印 HTML */
  mode: 'html' | 'pdf'
  html: string
  title: string
  /** PDF 模式下的流式 URL */
  url: string
}

export function escapeHtml(s: unknown): string {
  return String(s == null ? '' : s)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

function partUrl(tab: TabItem, part?: string): string {
  if (!part || !tab.sourcePath) return ''
  return api.officePartUrl(tab.sourcePath, part)
}

function imageTag(tab: TabItem, src: string | undefined, alt: string): string {
  const u = partUrl(tab, src)
  if (!u) return ''
  return '<img class="cc-print-image" src="' + escapeHtml(u) + '" alt="' + escapeHtml(alt) + '" />'
}

function chartHtml(chart?: OfficeChart | null): string {
  if (!chart) return ''
  const series = chart.series || []
  const cats = series[0]?.categories || []
  let h = '<div class="cc-print-chart"><h4>' + escapeHtml(chart.title || '内嵌图表') + '</h4><table>'
  h += '<thead><tr><th>类别</th>'
  for (const s of series) h += '<th>' + escapeHtml(s.name) + '</th>'
  h += '</tr></thead><tbody>'
  for (let i = 0; i < cats.length; i++) {
    h += '<tr><td>' + escapeHtml(cats[i]) + '</td>'
    for (const s of series) h += '<td>' + escapeHtml(s.values?.[i] ?? '') + '</td>'
    h += '</tr>'
  }
  h += '</tbody></table></div>'
  return h
}

function wordHtml(tab: TabItem): string {
  const doc = tab.office
  if (!doc) return '<p>没有可打印的文档内容。</p>'
  let h = ''
  for (const b of doc.blocks || []) {
    if (b.type === 'table') {
      h += '<table class="cc-print-grid"><tbody>'
      for (const row of b.rows || []) {
        h += '<tr>' + row.map((c) => '<td>' + escapeHtml(c) + '</td>').join('') + '</tr>'
      }
      h += '</tbody></table>'
    } else if (b.type === 'image') {
      h += '<div class="cc-print-block">' + imageTag(tab, b.src, b.name || '内嵌图片') + '</div>'
    } else if (b.type === 'chart') {
      h += '<div class="cc-print-block">' + chartHtml(b.chart) + '</div>'
    } else {
      const cls = ['cc-print-para', b.type].filter(Boolean).join(' ')
      h +=
        '<div class="' +
        escapeHtml(cls) +
        '">' +
        (b.label ? '<span class="cc-print-label">' + escapeHtml(b.label) + '</span>' : '') +
        escapeHtml(b.text || '') +
        '</div>'
    }
  }
  if ((doc.attachments || []).length) {
    h += '<h3>内嵌附件</h3><ul>'
    for (const a of doc.attachments || []) {
      h += '<li>' + escapeHtml(a.name) + '（' + escapeHtml(a.size) + ' 字节，' + escapeHtml(a.kind) + '）</li>'
    }
    h += '</ul>'
  }
  if (!h) h = '<p>未抽取到正文内容。</p>'
  return h
}

function excelHtml(tab: TabItem): string {
  const doc = tab.office
  if (!doc) return ''
  let h = ''
  for (const s of doc.sheets || []) {
    h += '<section class="cc-print-sheet">'
    h +=
      '<h2>' +
      escapeHtml(s.name || '工作表') +
      (s.state && s.state !== 'visible' ? ' <small>[' + escapeHtml(s.state) + ']</small>' : '') +
      '</h2>'
    if (s.dimension) h += '<p class="cc-print-meta">区域 ' + escapeHtml(s.dimension) + '</p>'
    if (s.error) h += '<p class="cc-print-warn">' + escapeHtml(s.error) + '</p>'
    h += '<table class="cc-print-grid cc-print-excel"><tbody>'
    ;(s.rows || []).forEach((row, ri) => {
      h +=
        '<tr>' +
        row
          .map((cell, ci) => {
            const c = s.cells && s.cells[ri] ? s.cells[ri][ci] : null
            const f = c && c.f ? ' title="=' + escapeHtml(c.f) + '"' : ''
            return (
              '<td' + f + '>' + (c && c.f ? '<span class="cc-print-fx">fx</span>' : '') + escapeHtml(cell) + '</td>'
            )
          })
          .join('') +
        '</tr>'
    })
    h += '</tbody></table>'
    const imgs = s.images && s.images.length ? s.images : doc.images || []
    for (const img of imgs) h += imageTag(tab, img, '工作表图片')
    h += '</section>'
  }
  if ((doc.warnings || []).length) {
    h += '<p class="cc-print-warn">' + escapeHtml(doc.warnings!.join('；')) + '</p>'
  }
  return h || '<p>没有可打印的工作表。</p>'
}

function pptHtml(tab: TabItem): string {
  const doc = tab.office
  if (!doc) return ''
  let h = ''
  for (const s of doc.slides || []) {
    h += '<section class="cc-print-slide"><h2>幻灯片 ' + (s.index || 0) + '</h2>'
    for (const line of s.lines || []) h += '<p>' + escapeHtml(line) + '</p>'
    for (const img of s.images || []) h += imageTag(tab, img, '幻灯片图片')
    for (const c of s.charts || []) h += chartHtml(c.chart)
    if ((s.notes || []).length) {
      h +=
        '<div class="cc-print-notes"><h4>备注</h4>' +
        (s.notes || []).map((n) => '<p>' + escapeHtml(n) + '</p>').join('') +
        '</div>'
    }
    if (s.error) h += '<p class="cc-print-warn">' + escapeHtml(s.error) + '</p>'
    h += '</section>'
  }
  return h || '<p>没有可打印的幻灯片。</p>'
}

function chapterHtml(tab: TabItem): string {
  const doc = tab.office
  if (!doc) return ''
  let h = ''
  for (const c of doc.chapters || []) {
    h +=
      '<section class="cc-print-chapter"><h2>' +
      escapeHtml(c.title) +
      '</h2>' +
      (c.lines || []).map((l) => '<p>' + escapeHtml(l) + '</p>').join('') +
      '</section>'
  }
  if ((doc.attachments || []).length) {
    h +=
      '<h3>内嵌文件</h3><ul>' +
      (doc.attachments || []).map((a) => '<li>' + escapeHtml(a.name) + '</li>').join('') +
      '</ul>'
  }
  return h || '<p>' + escapeHtml(doc.text || '') + '</p>'
}

function officeHtml(tab: TabItem): string {
  const doc = tab.office
  if (!doc) return textHtml(tab.text || '', tab.detectedLang || '')
  if (doc.kind === 'word') return wordHtml(tab)
  if (doc.kind === 'excel' || (doc.kind === 'odf' && (doc.sheets || []).length)) return excelHtml(tab)
  if (doc.kind === 'ppt') return pptHtml(tab)
  return chapterHtml(tab)
}

function textHtml(text: string, lang: string): string {
  const maxLines = 20000
  const all = String(text || '').split(/\r?\n/)
  const cut = all.length > maxLines
  const lines = cut ? all.slice(0, maxLines) : all
  let h = '<div class="cc-print-code" data-lang="' + escapeHtml(lang || 'text') + '">'
  for (let i = 0; i < lines.length; i++) {
    h +=
      '<div class="cc-print-line"><span class="cc-print-ln">' +
      (i + 1) +
      '</span><span class="cc-print-txt">' +
      escapeHtml(lines[i]) +
      '</span></div>'
  }
  h += '</div>'
  if (cut) h += '<p class="cc-print-warn">内容超过 ' + maxLines + ' 行，打印预览仅包含前 ' + maxLines + ' 行。</p>'
  return h
}

function archiveHtml(tab: TabItem): string {
  const a = tab.archive
  if (!a) return '<p>没有可打印的压缩包目录。</p>'
  let h = '<h2>' + escapeHtml(a.name || a.path) + '</h2>'
  if (a.chain && a.chain.length) h += '<p class="cc-print-meta">路径：' + escapeHtml(a.chain.join(' / ')) + '</p>'
  h += '<table class="cc-print-grid"><thead><tr><th>名称</th><th>大小</th><th>类型</th></tr></thead><tbody>'
  for (const e of a.entries || []) {
    h +=
      '<tr><td>' +
      (e.dir ? '[目录] ' : '') +
      escapeHtml(e.name) +
      '</td><td>' +
      escapeHtml(e.size) +
      '</td><td>' +
      escapeHtml(e.kind) +
      '</td></tr>'
  }
  h += '</tbody></table>'
  if (a.truncated) h += '<p class="cc-print-warn">条目过多，仅列出前 ' + a.total + ' 项。</p>'
  return h
}

function mediaHtml(tab: TabItem): string {
  if (tab.kind === 'image') {
    return (
      '<div class="cc-print-media">' +
      (tab.mediaUrl
        ? '<img class="cc-print-image" src="' + escapeHtml(tab.mediaUrl) + '" alt="' + escapeHtml(tab.title) + '" />'
        : '') +
      '</div>'
    )
  }
  return (
    '<div class="cc-print-info"><h2>' +
    escapeHtml(tab.title) +
    '</h2>' +
    '<p>该格式以播放 / 流式预览为主，打印时输出文件信息卡片。</p>' +
    '<p>路径：' +
    escapeHtml(tab.sourcePath || tabPath(tab)) +
    '</p>' +
    '<p>类型：' +
    escapeHtml(tab.mime || tab.kind) +
    '</p></div>'
  )
}

function tabPath(tab: TabItem): string {
  return tab.sourcePath || tab.rel || ''
}

function bodyOf(tab: TabItem): string {
  if (tab.kind === 'office') return officeHtml(tab)
  if (tab.kind === 'archive') return archiveHtml(tab)
  if (tab.kind === 'image' || tab.kind === 'audio' || tab.kind === 'video') return mediaHtml(tab)
  if (tab.kind === 'pdf') return '<p>PDF 直接打印模式。</p>'
  return textHtml(tab.text || '', tab.detectedLang || '')
}

/**
 * 生成打印 HTML。PDF 使用原文档流式 URL 直接打印，页数与质量由 PDF 自身保证。
 */
export function buildPrintPayload(tab: TabItem, config: PrintConfig): PrintPayload {
  const title = tab.title || tabPath(tab) || '未命名文件'
  if (tab.kind === 'pdf' && tab.mediaUrl) {
    return { mode: 'pdf', html: '', title, url: tab.mediaUrl }
  }
  const gray = config.color ? '' : 'cc-print-gray'
  const html =
    '<!doctype html><html lang="zh-CN"><head><meta charset="utf-8" />' +
    '<title>' +
    escapeHtml(title) +
    '</title>' +
    '<style>' +
    printCss() +
    '</style></head>' +
    '<body class="' +
    gray +
    '"><header class="cc-print-doc-head"><h1>' +
    escapeHtml(title) +
    '</h1><p class="cc-print-meta">' +
    escapeHtml(tabPath(tab)) +
    '</p></header>' +
    '<main class="cc-print-body">' +
    bodyOf(tab) +
    '</main></body></html>'
  return { mode: 'html', html, title, url: '' }
}

function printCss(): string {
  return `
    * { box-sizing: border-box; }
    html, body { margin: 0; padding: 0; }
    body {
      font-family: "Microsoft YaHei", "PingFang SC", "Noto Sans CJK SC", sans-serif;
      font-size: 11pt; line-height: 1.55; color: #1b1b1b; background: #fff;
    }
    body.cc-print-gray { filter: grayscale(100%); }
    .cc-print-doc-head { border-bottom: 1px solid #bbb; padding-bottom: 8px; margin-bottom: 14px; }
    .cc-print-doc-head h1 { font-size: 17pt; margin: 0 0 4px; font-weight: 600; }
    .cc-print-meta { color: #666; font-size: 9pt; margin: 2px 0; word-break: break-all; }
    .cc-print-warn { color: #a33; font-size: 9pt; }
    .cc-print-label, .cc-print-fx { color: #2a5db0; font-size: 9pt; margin-right: 6px; }
    .cc-print-block { margin: 8px 0 14px; break-inside: avoid; }
    .cc-print-image { display: block; max-width: 100%; max-height: 420px; object-fit: contain; margin: 6px 0 12px; }
    .cc-print-para { margin: 3px 0; white-space: pre-wrap; word-break: break-word; break-inside: avoid; }
    .cc-print-para.heading1, .cc-print-para.heading2, .cc-print-para.heading3 { font-weight: 600; font-size: 13pt; margin-top: 12px; }
    .cc-print-grid { width: 100%; border-collapse: collapse; font-size: 9pt; table-layout: fixed; margin: 8px 0 14px; }
    .cc-print-grid th, .cc-print-grid td { border: 1px solid #999; padding: 3px 5px; vertical-align: top; word-break: break-all; }
    .cc-print-grid th { background: #f2f2f2; font-weight: 600; }
    .cc-print-excel td { font-size: 8.5pt; }
    .cc-print-chart { border: 1px solid #ccc; padding: 8px; margin: 8px 0 14px; break-inside: avoid; }
    .cc-print-chart h4 { margin: 0 0 6px; }
    .cc-print-chart table { width: 100%; border-collapse: collapse; font-size: 8.5pt; }
    .cc-print-chart th, .cc-print-chart td { border: 1px solid #aaa; padding: 2px 4px; }
    .cc-print-code { font-family: Consolas, "Courier New", monospace; font-size: 8.5pt; line-height: 1.35; }
    .cc-print-line { display: flex; align-items: flex-start; break-inside: avoid; }
    .cc-print-ln { flex: 0 0 42px; color: #888; text-align: right; padding-right: 8px; user-select: none; }
    .cc-print-txt { flex: 1; white-space: pre-wrap; word-break: break-all; }
    .cc-print-sheet, .cc-print-slide, .cc-print-chapter { break-before: page; page-break-before: always; }
    .cc-print-sheet:first-child, .cc-print-slide:first-child, .cc-print-chapter:first-child { break-before: auto; page-break-before: auto; }
    .cc-print-slide { border-bottom: 1px dashed #bbb; padding-bottom: 12px; }
    .cc-print-notes { background: #fafafa; border-left: 3px solid #bbb; padding: 6px 10px; margin-top: 10px; }
    .cc-print-info { padding: 20px; border: 1px solid #ccc; }
    @media print { body { -webkit-print-color-adjust: exact; print-color-adjust: exact; } }
  `
}
