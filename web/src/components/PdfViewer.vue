<script setup lang="ts">
/**
 * PdfViewer.vue —— PDF 分页预览（v3.10.1）
 *
 * 关键设计：
 * - 字节流走 /api/media/file（Range），pdf.js 按页请求，不把整本 PDF 读进内存；
 * - worker 用 Vite ?worker&inline 打包成 blob，file:// 下也能启动；
 * - cmaps / standard_fonts 随应用离线打包，中文 PDF 不依赖 CDN；
 * - 单页 canvas 渲染 + 切页令牌，快速翻页不会竞态；另有纯文本视图便于复制检索。
 */
import { computed, onBeforeUnmount, ref, watch, useTemplateRef } from 'vue'
import { useAppStore } from '@/stores/app'

/**
 * pdf.js 用 public/pdfjs 下的经典脚本（UMD）按需注入，不让 Vite/esbuild 转译：
 *  - 避开本机 esbuild 处理超大 PDF 源码时的偶发崩溃；
 *  - 经典脚本在 Electron 的 file:// 页面下也能加载，不受 ES module 的 file:// 限制。
 */
let pdfjsLib: any = null
let pdfLoadPromise: Promise<any> | null = null
function loadScript(src: string): Promise<void> {
  return new Promise((resolve, reject) => {
    const s = document.createElement('script')
    s.src = src
    s.onload = () => resolve()
    s.onerror = () => reject(new Error('无法加载 pdf.js: ' + src))
    document.head.appendChild(s)
  })
}
function ensurePdfLib(): Promise<any> {
  if (pdfjsLib) return Promise.resolve(pdfjsLib)
  if (pdfLoadPromise) return pdfLoadPromise
  const base = assetsBase
  pdfLoadPromise = loadScript(base + 'pdf.min.js')
    .then(() => {
      const w = window as any
      if (!w.pdfjsLib) throw new Error('pdf.js 未正确初始化')
      pdfjsLib = w.pdfjsLib
      pdfjsLib.GlobalWorkerOptions.workerSrc = base + 'pdf.worker.min.js'
      return pdfjsLib
    })
    .catch((e) => {
      pdfLoadPromise = null
      throw e
    })
  return pdfLoadPromise
}

const store = useAppStore()
const tab = computed(() => store.activeTab)
const url = computed(() => tab.value?.mediaUrl || '')
const mime = computed(() => tab.value?.mime || 'application/pdf')

const containerRef = useTemplateRef<HTMLDivElement>('containerRef')
const canvasRef = ref<HTMLCanvasElement | null>(null)
const page = ref(1)
const pageCount = ref(0)
const scale = ref(1)
const mode = ref<'page' | 'text'>('page')
const text = ref('')
const error = ref('')
const loading = ref(false)

let doc: any = null
let loadSeq = 0
let textLoaded = false
let loadedUrl = ''

function fmtSize(n?: number): string {
  if (!n || n < 0) return ''
  if (n >= 1048576) return (n / 1048576).toFixed(2) + ' MB'
  if (n >= 1024) return (n / 1024).toFixed(1) + ' KB'
  return n + ' B'
}

const assetsBase = (() => {
  try {
    return new URL('./pdfjs/', document.baseURI).href
  } catch {
    return './pdfjs/'
  }
})()

watch(
  () => store.activeTabKey,
  () => {
    closeDoc()
    page.value = 1
    pageCount.value = 0
    scale.value = 1
    mode.value = 'page'
    text.value = ''
    textLoaded = false
    error.value = ''
    if (url.value) void openDoc()
  },
)

watch(url, (v) => {
  if (v) void openDoc()
})

async function openDoc() {
  if (!url.value || url.value === loadedUrl) return
  loadedUrl = url.value
  const seq = ++loadSeq
  loading.value = true
  error.value = ''
  try {
    const lib = await ensurePdfLib()
    doc = await lib.getDocument({
      url: url.value,
      cMapUrl: assetsBase + 'cmaps/',
      cMapPacked: true,
      standardFontDataUrl: assetsBase + 'standard_fonts/',
      disableFontFace: false,
      // v3.10.7：扫描件/图文混排 PDF 更依赖系统字体与容错渲染。
      useSystemFonts: true,
      stopAtErrors: false,
      isEvalSupported: false,
    }).promise
    if (seq !== loadSeq) return
    pageCount.value = doc.numPages
    page.value = 1
    await fitWidth()
  } catch (e: any) {
    if (seq !== loadSeq) return
    error.value = 'PDF 加载失败：' + (e?.message || String(e)) + '（文件可能加密、损坏，或不是 PDF）'
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function closeDoc() {
  loadSeq++
  loadedUrl = ''
  const old = doc
  doc = null
  if (old && typeof old.destroy === 'function') {
    try {
      old.destroy()
    } catch {
      /* 忽略卸载期异常 */
    }
  }
}

async function render() {
  const canvas = canvasRef.value
  if (!doc || !canvas || mode.value !== 'page') return
  const seq = loadSeq
  error.value = ''
  try {
    const pg = await doc.getPage(page.value)
    if (seq !== loadSeq || !doc) return
    const viewport = pg.getViewport({ scale: scale.value })
    const dpr = Math.min(window.devicePixelRatio || 1, 2)
    canvas.width = Math.max(1, Math.floor(viewport.width * dpr))
    canvas.height = Math.max(1, Math.floor(viewport.height * dpr))
    canvas.style.width = Math.floor(viewport.width) + 'px'
    canvas.style.height = Math.floor(viewport.height) + 'px'
    const ctx = canvas.getContext('2d')
    if (!ctx) return
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    // 扫描件 / 内嵌位图放大时更清晰
    ctx.imageSmoothingEnabled = true
    ctx.imageSmoothingQuality = 'high'
    await pg.render({ canvasContext: ctx, viewport }).promise
    if (typeof pg.cleanup === 'function') pg.cleanup()
  } catch (e: any) {
    if (seq === loadSeq) error.value = '页码渲染失败：' + (e?.message || String(e))
  }
}

watch([page, scale, mode], () => {
  if (mode.value === 'page') void render()
})

async function changePage(n: number) {
  if (!pageCount.value) return
  page.value = Math.max(1, Math.min(pageCount.value, n))
}

function zoom(delta: number) {
  scale.value = Math.max(0.25, Math.min(4, Math.round((scale.value + delta) * 100) / 100))
}

async function baseViewport() {
  if (!doc) return null
  const pg = await doc.getPage(page.value)
  return pg.getViewport({ scale: 1 })
}

async function fitWidth() {
  const vp = await baseViewport()
  if (!vp) return
  const width = Math.max(240, (containerRef.value?.clientWidth || 900) - 36)
  scale.value = Math.max(0.25, Math.min(4, Math.round((width / vp.width) * 100) / 100))
}

async function fitPage() {
  const vp = await baseViewport()
  if (!vp) return
  const height = Math.max(240, (containerRef.value?.clientHeight || 700) - 36)
  scale.value = Math.max(0.25, Math.min(4, Math.round((height / vp.height) * 100) / 100))
}

async function switchMode(next: 'page' | 'text') {
  mode.value = next
  if (next === 'text' && !textLoaded) await loadText()
}

async function loadText() {
  if (!doc || textLoaded) return
  loading.value = true
  try {
    const parts: string[] = []
    for (let i = 1; i <= doc.numPages; i++) {
      const pg = await doc.getPage(i)
      const c = await pg.getTextContent()
      let lastY: number | null = null
      let line = ''
      const lines: string[] = []
      for (const item of c.items) {
        const y = item.transform ? Math.round(item.transform[5]) : 0
        if (lastY !== null && Math.abs(y - lastY) > 3) {
          lines.push(line)
          line = ''
        }
        line += item.str || ''
        if (item.hasEOL) {
          lines.push(line)
          line = ''
        }
        lastY = y
      }
      if (line) lines.push(line)
      parts.push('===== 第 ' + i + ' 页 =====\n' + lines.join('\n'))
    }
    text.value = parts.join('\n\n')
    textLoaded = true
  } catch (e: any) {
    error.value = '文本提取失败：' + (e?.message || String(e))
  } finally {
    loading.value = false
  }
}

onBeforeUnmount(closeDoc)

// 首屏打开：组件挂载时 activeTab 可能已经切好
if (url.value) void openDoc()
</script>

<template>
  <div v-if="tab && url" class="cc-pdf">
    <div class="cc-pdf-bar">
      <span class="cc-pdf-tag">PDF</span>
      <span class="cc-pdf-name" :title="tab.title">{{ tab.title }}</span>
      <span v-if="tab.sizeBytes" class="cc-pdf-meta">{{ fmtSize(tab.sizeBytes) }}</span>
      <span class="cc-pdf-meta">第 {{ page }} / {{ pageCount || '?' }} 页</span>
      <button class="cc-pdf-btn" :disabled="page <= 1" @click="changePage(page - 1)">上一页</button>
      <button class="cc-pdf-btn" :disabled="page >= pageCount" @click="changePage(page + 1)">下一页</button>
      <button class="cc-pdf-btn" @click="zoom(-0.2)">−</button>
      <span class="cc-pdf-zoom">{{ Math.round(scale * 100) }}%</span>
      <button class="cc-pdf-btn" @click="zoom(0.2)">＋</button>
      <button class="cc-pdf-btn" @click="fitWidth">适应宽度</button>
      <button class="cc-pdf-btn" @click="fitPage">适应窗口</button>
      <button class="cc-pdf-btn" :class="{ on: mode === 'page' }" @click="switchMode('page')">页面</button>
      <button class="cc-pdf-btn" :class="{ on: mode === 'text' }" @click="switchMode('text')">文本</button>
      <a class="cc-pdf-link" :href="url" target="_blank" rel="noreferrer">新窗口打开</a>
    </div>

    <div v-if="error" class="cc-pdf-error">{{ error }}</div>
    <div v-if="loading" class="cc-pdf-loading">正在加载 PDF…</div>

    <div v-show="mode === 'page' && !error" ref="containerRef" class="cc-pdf-stage">
      <canvas ref="canvasRef" class="cc-pdf-canvas" />
    </div>
    <pre v-show="mode === 'text' && !error" class="cc-pdf-text">{{ text || '点击「文本」页提取文字' }}</pre>

    <div v-if="pageCount > 1 && mode === 'page'" class="cc-pdf-pages">
      <button v-for="n in Math.min(pageCount, 200)" :key="n" :class="{ active: n === page }" @click="changePage(n)">
        {{ n }}
      </button>
      <span v-if="pageCount > 200">… 共 {{ pageCount }} 页</span>
    </div>
  </div>
  <div v-else class="cc-pdf-idle">当前没有打开的 PDF</div>
</template>

<style scoped>
.cc-pdf {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--el-bg-color);
  color: var(--el-text-color-primary);
}
.cc-pdf-bar {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: none;
  min-height: 36px;
  padding: 0 10px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  font-size: 12px;
  flex-wrap: wrap;
}
.cc-pdf-tag {
  padding: 2px 8px;
  border-radius: 10px;
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
  font-weight: 600;
}
.cc-pdf-name {
  max-width: 24%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
}
.cc-pdf-meta {
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.cc-pdf-btn {
  padding: 3px 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 5px;
  background: var(--el-bg-color);
  color: var(--el-text-color-regular);
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
}
.cc-pdf-btn:hover:not(:disabled) {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary);
}
.cc-pdf-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.cc-pdf-btn.on {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary);
  font-weight: 600;
}
.cc-pdf-zoom {
  min-width: 42px;
  text-align: center;
  font-variant-numeric: tabular-nums;
}
.cc-pdf-link {
  margin-left: auto;
  color: var(--el-color-primary);
  text-decoration: none;
  white-space: nowrap;
}
.cc-pdf-stage {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  justify-content: center;
  align-items: flex-start;
  padding: 18px;
  background: var(--el-fill-color-darker, #525659);
}
.cc-pdf-canvas {
  display: block;
  background: #fff;
  box-shadow: 0 4px 22px rgba(0, 0, 0, 0.35);
}
.cc-pdf-text {
  flex: 1;
  min-height: 0;
  overflow: auto;
  margin: 0;
  padding: 18px 24px;
  font-family: var(--el-font-family-monospace, monospace);
  font-size: 12px;
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
}
.cc-pdf-pages {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: none;
  max-height: 46px;
  overflow-x: auto;
  padding: 6px 10px;
  border-top: 1px solid var(--el-border-color-lighter);
  background: var(--el-fill-color-lighter);
}
.cc-pdf-pages button {
  min-width: 28px;
  height: 24px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  background: var(--el-bg-color);
  color: var(--el-text-color-regular);
  font-size: 11px;
  cursor: pointer;
}
.cc-pdf-pages button.active {
  background: var(--el-color-primary);
  color: #fff;
  border-color: var(--el-color-primary);
}
.cc-pdf-pages span {
  color: var(--el-text-color-secondary);
  font-size: 11px;
  white-space: nowrap;
}
.cc-pdf-error {
  flex: none;
  padding: 8px 12px;
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
  font-size: 12px;
}
.cc-pdf-loading {
  flex: none;
  padding: 8px 12px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.cc-pdf-idle {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
</style>
