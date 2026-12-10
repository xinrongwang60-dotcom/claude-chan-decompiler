<script setup lang="ts">
/**
 * PrintDialog.vue —— v3.11.0 WPS 式打印中心
 *
 * 左侧是打印配置（打印机、份数、页范围、纸张、方向、边距、缩放、颜色、双面等）；
 * 右侧用 pdf.js 预览 Electron 按同一套配置生成的 PDF，做到「所见即所打」。
 */
import { computed, onBeforeUnmount, ref, watch, useTemplateRef } from 'vue'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'
import type { TabItem } from '@/stores/app'
import {
  buildPrintPayload,
  plainPrintConfig,
  DEFAULT_PRINT_CONFIG,
  type PrintConfig,
  type PrintPayload,
} from '@/utils/printContent'

const props = defineProps<{
  tab: TabItem | null | undefined
}>()
/** v-model:visible —— Vue 3.4+ 的 defineModel，省掉 props/emit/computed 三件套 */
const visible = defineModel<boolean>({ required: true })

const CONFIG_KEY = 'cc.print.config.v1'
const config = ref<PrintConfig>({ ...DEFAULT_PRINT_CONFIG })
const printers = ref<any[]>([])
const printerHint = ref('')
const busy = ref(false)
const rendering = ref(false)
const error = ref('')
const payload = ref<PrintPayload | null>(null)

const canvasRef = ref<HTMLCanvasElement | null>(null)
const previewRef = useTemplateRef<HTMLDivElement>('previewRef')
const page = ref(1)
const pageCount = ref(0)
const previewScale = ref(1)
const fitScale = ref(1)

let pdfjsLib: any = null
let loadPromise: Promise<any> | null = null
let pdfDoc: any = null
let renderSeq = 0
let previewTimer = 0

const assetsBase = (() => {
  try {
    return new URL('./pdfjs/', document.baseURI).href
  } catch {
    return './pdfjs/'
  }
})()

function loadScript(src: string): Promise<void> {
  return new Promise((resolve, reject) => {
    const s = document.createElement('script')
    s.src = src
    s.onload = () => resolve()
    s.onerror = () => reject(new Error('无法加载 pdf.js：' + src))
    document.head.appendChild(s)
  })
}

function ensurePdf(): Promise<any> {
  if (pdfjsLib) return Promise.resolve(pdfjsLib)
  if (loadPromise) return loadPromise
  loadPromise = loadScript(assetsBase + 'pdf.min.js')
    .then(() => {
      const w = window as any
      if (!w.pdfjsLib) throw new Error('pdf.js 未正确初始化')
      pdfjsLib = w.pdfjsLib
      pdfjsLib.GlobalWorkerOptions.workerSrc = assetsBase + 'pdf.worker.min.js'
      return pdfjsLib
    })
    .catch((e) => {
      loadPromise = null
      throw e
    })
  return loadPromise
}

function loadConfig() {
  try {
    const raw = localStorage.getItem(CONFIG_KEY)
    if (!raw) return
    const saved = JSON.parse(raw)
    config.value = { ...DEFAULT_PRINT_CONFIG, ...saved }
  } catch {
    config.value = { ...DEFAULT_PRINT_CONFIG }
  }
}
loadConfig()

watch(
  config,
  (v) => {
    try {
      localStorage.setItem(CONFIG_KEY, JSON.stringify(v))
    } catch {
      /* ignore */
    }
  },
  { deep: true },
)

watch(visible, (open) => {
  if (!open) {
    clearTimeout(previewTimer)
    closeDoc()
    return
  }
  error.value = ''
  page.value = 1
  void refreshPrinters()
  void schedulePreview()
})

watch(
  () => props.tab?.key,
  () => {
    page.value = 1
    void schedulePreview()
  },
)

watch(config, () => void schedulePreview(), { deep: true })

function closeDoc() {
  renderSeq++
  const old = pdfDoc
  pdfDoc = null
  try {
    if (old && old.destroy) old.destroy()
  } catch {
    /* ignore */
  }
}

async function refreshPrinters() {
  const w = window as any
  if (!w.ccElectron || !w.ccElectron.printPrinters) {
    printerHint.value = '浏览器模式无法枚举打印机，可在系统打印对话框中选择。'
    return
  }
  try {
    const r = await w.ccElectron.printPrinters()
    printers.value = r.printers || []
    printerHint.value = r.warning || ''
    if (!config.value.printer) {
      const def = printers.value.find((p) => p.isDefault) || printers.value[0]
      if (def) config.value.printer = def.name
    }
  } catch (e: any) {
    printerHint.value = e?.message || String(e)
  }
}

function base64Bytes(b64: string): Uint8Array {
  const bin = atob(b64 || '')
  const out = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i)
  return out
}

async function schedulePreview() {
  clearTimeout(previewTimer)
  previewTimer = window.setTimeout(() => void rebuildPreview(), 260)
}

async function rebuildPreview() {
  if (!visible.value || !props.tab) return
  closeDoc()
  pageCount.value = 0
  error.value = ''
  rendering.value = true
  try {
    const p = buildPrintPayload(props.tab, config.value)
    payload.value = p
    const lib = await ensurePdf()
    if (p.mode === 'pdf') {
      pdfDoc = await lib.getDocument({
        url: p.url,
        cMapUrl: assetsBase + 'cmaps/',
        cMapPacked: true,
        standardFontDataUrl: assetsBase + 'standard_fonts/',
        useSystemFonts: true,
        stopAtErrors: false,
        isEvalSupported: false,
      }).promise
    } else {
      const w = window as any
      if (!w.ccElectron || !w.ccElectron.printRender) throw new Error('当前环境不支持打印预览')
      const r = await w.ccElectron.printRender({
        html: p.html,
        // v3.19.1：必须送普通对象，reactive Proxy 过不了 IPC 结构化克隆
        config: plainPrintConfig(config.value),
        title: p.title,
      })
      if (!r || !r.ok) throw new Error((r && r.message) || '生成打印预览失败')
      pdfDoc = await lib.getDocument({
        data: base64Bytes(r.pdf),
        cMapUrl: assetsBase + 'cmaps/',
        cMapPacked: true,
        standardFontDataUrl: assetsBase + 'standard_fonts/',
        useSystemFonts: true,
        stopAtErrors: false,
        isEvalSupported: false,
      }).promise
    }
    pageCount.value = pdfDoc.numPages
    page.value = 1
    await fitWidth()
    await renderPage()
  } catch (e: any) {
    error.value = '打印预览失败：' + (e?.message || String(e))
  } finally {
    rendering.value = false
  }
}

async function renderPage() {
  const canvas = canvasRef.value
  if (!pdfDoc || !canvas || !pageCount.value) return
  const seq = renderSeq
  try {
    const pg = await pdfDoc.getPage(page.value)
    if (seq !== renderSeq || !pdfDoc) return
    const viewport = pg.getViewport({ scale: previewScale.value * fitScale.value })
    const dpr = Math.min(window.devicePixelRatio || 1, 2)
    canvas.width = Math.max(1, Math.floor(viewport.width * dpr))
    canvas.height = Math.max(1, Math.floor(viewport.height * dpr))
    canvas.style.width = Math.floor(viewport.width) + 'px'
    canvas.style.height = Math.floor(viewport.height) + 'px'
    const ctx = canvas.getContext('2d')
    if (!ctx) return
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    ctx.imageSmoothingEnabled = true
    ctx.imageSmoothingQuality = 'high'
    await pg.render({ canvasContext: ctx, viewport }).promise
    if (typeof pg.cleanup === 'function') pg.cleanup()
  } catch (e: any) {
    if (seq === renderSeq) error.value = '页渲染失败：' + (e?.message || String(e))
  }
}

async function fitWidth() {
  if (!pdfDoc) return
  const pg = await pdfDoc.getPage(page.value || 1)
  const vp = pg.getViewport({ scale: 1 })
  const box = previewRef.value
  const available = Math.max(320, (box ? box.clientWidth : 800) - 48)
  fitScale.value = Math.max(0.25, Math.min(2.5, available / vp.width))
  await renderPage()
}

function changePage(n: number) {
  if (!pageCount.value) return
  page.value = Math.max(1, Math.min(pageCount.value, n))
}

function zoom(delta: number) {
  previewScale.value = Math.max(0.4, Math.min(3, Math.round((previewScale.value + delta) * 100) / 100))
}

const totalLabel = computed(() => (pageCount.value ? ` / ${pageCount.value}` : ' / —'))

function close() {
  visible.value = false
}

async function doPrint() {
  const p = payload.value
  const w = window as any
  if (!p || !w.ccElectron) return
  if (!w.ccElectron.printDo || !w.ccElectron.printUrl) {
    toast.warning('当前环境不支持系统打印，请导出 PDF 后打印')
    return
  }
  busy.value = true
  const cfg = plainPrintConfig(config.value)
  try {
    const r =
      p.mode === 'pdf'
        ? await w.ccElectron.printUrl({ url: p.url, config: cfg, title: p.title })
        : await w.ccElectron.printDo({ html: p.html, config: cfg, title: p.title })
    if (!r || !r.ok) throw new Error((r && r.message) || '打印失败')
    toast.success('已发送到打印机')
  } catch (e: any) {
    // 用户取消系统打印对话框也是 reject，这里不弹红字，避免打扰。
    const msg = String(e?.message || e)
    if (!/取消|cancel/i.test(msg)) ElMessage.error('打印失败：' + msg)
  } finally {
    busy.value = false
  }
}

async function savePdf() {
  const p = payload.value
  const w = window as any
  if (!p || !w.ccElectron) return
  busy.value = true
  const cfg = plainPrintConfig(config.value)
  try {
    const r =
      p.mode === 'pdf' && w.ccElectron.printSaveUrl
        ? await w.ccElectron.printSaveUrl({ url: p.url, title: p.title })
        : await w.ccElectron.printSavePdf({ html: p.html, config: cfg, title: p.title })
    if (!r || !r.ok) {
      if (r && r.canceled) return
      throw new Error((r && r.message) || '导出 PDF 失败')
    }
    toast.success('PDF 已导出：' + r.path)
  } catch (e: any) {
    ElMessage.error('导出 PDF 失败：' + (e?.message || String(e)))
  } finally {
    busy.value = false
  }
}

watch([page, previewScale], () => void renderPage())
onBeforeUnmount(() => {
  clearTimeout(previewTimer)
  closeDoc()
})
</script>

<template>
  <el-dialog v-model="visible" fullscreen :show-footer="false" class="cc-print-dialog">
    <template #header>
      <div class="cc-print-head">
        <strong>打印中心</strong>
        <span class="cc-print-head-sub">{{ tab?.title || '未打开文件' }}</span>
      </div>
    </template>

    <div class="cc-print-layout">
      <aside class="cc-print-side">
        <div class="cc-print-side-scroll">
          <div class="cc-print-section">
            <div class="cc-print-section-title">打印机</div>
            <el-select v-model="config.printer" size="small" filterable style="width: 100%">
              <el-option v-for="p in printers" :key="p.name" :label="p.displayName || p.name" :value="p.name" />
            </el-select>
            <div class="cc-print-row">
              <el-button size="small" @click="refreshPrinters">刷新打印机</el-button>
            </div>
            <div v-if="printerHint || !printers.length" class="cc-print-hint">
              {{ printerHint || '未检测到系统打印机。可先在 Windows 设置中添加，或直接使用「导出 PDF」。' }}
            </div>
          </div>

          <div class="cc-print-section">
            <div class="cc-print-section-title">副本与范围</div>
            <label class="cc-print-field">份数</label>
            <el-input-number v-model="config.copies" :min="1" :max="999" size="small" controls-position="right" />
            <label class="cc-print-field">页码范围（如 1-3,5,8-）</label>
            <el-input v-model="config.pageRanges" size="small" placeholder="留空打印全部页" />
            <label class="cc-print-field">逐份打印</label>
            <el-checkbox v-model="config.collate">启用</el-checkbox>
          </div>

          <div class="cc-print-section">
            <div class="cc-print-section-title">页面设置</div>
            <label class="cc-print-field">纸张</label>
            <el-select v-model="config.paperSize" size="small" style="width: 100%">
              <el-option label="A4" value="A4" />
              <el-option label="A5" value="A5" />
              <el-option label="A3" value="A3" />
              <el-option label="Letter" value="Letter" />
              <el-option label="Legal" value="Legal" />
              <el-option label="Tabloid" value="Tabloid" />
              <el-option label="Ledger" value="Ledger" />
              <el-option label="自定义" value="custom" />
            </el-select>
            <template v-if="config.paperSize === 'custom'">
              <label class="cc-print-field">自定义宽 / 高（mm）</label>
              <div class="cc-print-pair">
                <el-input-number v-model="config.customWidth" :min="50" :max="1200" size="small" />
                <el-input-number v-model="config.customHeight" :min="50" :max="1200" size="small" />
              </div>
            </template>
            <label class="cc-print-field">方向</label>
            <el-radio-group v-model="config.orientation" size="small">
              <el-radio-button value="portrait">纵向</el-radio-button>
              <el-radio-button value="landscape">横向</el-radio-button>
            </el-radio-group>
            <label class="cc-print-field">缩放 {{ config.scale }}%</label>
            <el-slider v-model="config.scale" :min="50" :max="150" :step="5" />
          </div>

          <div class="cc-print-section">
            <div class="cc-print-section-title">页边距（mm）</div>
            <div class="cc-print-margins">
              <label>
                上
                <el-input-number v-model="config.marginTop" :min="0" :max="100" size="small" />
              </label>
              <label>
                下
                <el-input-number v-model="config.marginBottom" :min="0" :max="100" size="small" />
              </label>
              <label>
                左
                <el-input-number v-model="config.marginLeft" :min="0" :max="100" size="small" />
              </label>
              <label>
                右
                <el-input-number v-model="config.marginRight" :min="0" :max="100" size="small" />
              </label>
            </div>
          </div>

          <div class="cc-print-section">
            <div class="cc-print-section-title">打印内容</div>
            <el-checkbox v-model="config.printBackground">打印背景图形</el-checkbox>
            <el-checkbox v-model="config.color">彩色打印（关闭为灰度）</el-checkbox>
            <label class="cc-print-field">双面</label>
            <el-select v-model="config.duplex" size="small" style="width: 100%">
              <el-option label="单面" value="simplex" />
              <el-option label="长边翻转" value="longEdge" />
              <el-option label="短边翻转" value="shortEdge" />
            </el-select>
            <label class="cc-print-field">每张纸页数</label>
            <el-select v-model="config.pagesPerSheet" size="small" style="width: 100%">
              <el-option label="1 页" :value="1" />
              <el-option label="2 页" :value="2" />
              <el-option label="4 页" :value="4" />
            </el-select>
            <label class="cc-print-field">页眉</label>
            <el-input v-model="config.header" size="small" placeholder="可留空" />
            <label class="cc-print-field">页脚</label>
            <el-input v-model="config.footer" size="small" placeholder="默认显示页码" />
            <el-checkbox v-model="config.silent">使用所选打印机直接打印（不再弹系统确认）</el-checkbox>
          </div>
        </div>
      </aside>

      <section class="cc-print-main">
        <div class="cc-print-toolbar">
          <el-button size="small" :disabled="page <= 1" @click="changePage(page - 1)">上一页</el-button>
          <span class="cc-print-page">{{ page }}{{ totalLabel }}</span>
          <el-button size="small" :disabled="page >= pageCount" @click="changePage(page + 1)">下一页</el-button>
          <span class="cc-print-sep" />
          <el-button size="small" @click="zoom(-0.1)">−</el-button>
          <el-button size="small" @click="zoom(0.1)">＋</el-button>
          <el-button size="small" @click="fitWidth">适合宽度</el-button>
          <span class="cc-print-status">
            {{ rendering ? '正在生成预览…' : payload?.mode === 'pdf' ? 'PDF 原文件打印' : '结构化排版打印' }}
          </span>
        </div>
        <div ref="previewRef" class="cc-print-preview">
          <div v-if="error" class="cc-print-error">{{ error }}</div>
          <canvas v-show="!error" ref="canvasRef" class="cc-print-canvas" />
        </div>
      </section>
    </div>

    <template #footer>
      <div class="cc-print-footer">
        <span class="cc-print-footer-hint">预览按当前页设置生成，实际打印由系统打印对话框完成。</span>
        <el-button :loading="busy" @click="close">取消</el-button>
        <el-button :loading="busy" @click="savePdf">导出 PDF</el-button>
        <el-button type="primary" :loading="busy" :disabled="!payload" @click="doPrint">打印</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.cc-print-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
}
.cc-print-head-sub {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.cc-print-layout {
  display: flex;
  height: calc(100vh - 110px);
  min-height: 0;
}
.cc-print-side {
  width: 300px;
  flex: none;
  border-right: 1px solid var(--el-border-color-light);
  background: var(--el-bg-color);
  overflow: hidden;
}
.cc-print-side-scroll {
  height: 100%;
  overflow-y: auto;
  padding: 12px;
}
.cc-print-section {
  padding: 10px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.cc-print-section:last-child {
  border-bottom: 0;
}
.cc-print-section-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 8px;
}
.cc-print-field {
  display: block;
  font-size: 12px;
  color: var(--el-text-color-regular);
  margin: 8px 0 4px;
}
.cc-print-row {
  margin-top: 8px;
}
.cc-print-hint {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  margin-top: 6px;
  line-height: 1.5;
}
.cc-print-pair {
  display: flex;
  gap: 8px;
}
.cc-print-margins {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}
.cc-print-margins label {
  font-size: 12px;
  display: flex;
  align-items: center;
  gap: 6px;
}
.cc-print-margins :deep(.el-input-number) {
  width: 100px;
}
.cc-print-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
  background: var(--el-fill-color-lighter);
}
.cc-print-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: var(--el-bg-color);
  border-bottom: 1px solid var(--el-border-color-light);
}
.cc-print-page {
  font-size: 12px;
  min-width: 60px;
  text-align: center;
}
.cc-print-sep {
  width: 1px;
  height: 18px;
  background: var(--el-border-color);
  margin: 0 4px;
}
.cc-print-status {
  margin-left: auto;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.cc-print-preview {
  flex: 1;
  overflow: auto;
  padding: 24px;
  text-align: center;
}
.cc-print-canvas {
  display: inline-block;
  max-width: none;
  background: #fff;
  box-shadow: 0 6px 24px rgba(0, 0, 0, 0.18);
}
.cc-print-error {
  display: inline-block;
  max-width: 720px;
  padding: 16px;
  text-align: left;
  color: var(--el-color-danger);
  background: var(--el-bg-color);
  border-radius: 6px;
}
.cc-print-footer {
  display: flex;
  align-items: center;
  gap: 8px;
}
.cc-print-footer-hint {
  margin-right: auto;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
