<script setup lang="ts">
/**
 * OfficeViewer.vue —— 办公文档结构化预览（v3.9.0 / v3.10.0 增强）
 *
 * - Word：按段落/标题/表格/页眉脚注分块
 * - Excel：工作表切换 + 公式栏 + fx 标记 + 合并单元格 + 分片加载；XLSX 可写回基础单元格
 * - PPT：幻灯片列表 + 当前页正文 + 备注
 * - ODF/EPUB：章节列表 + 正文
 */
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'
import { api } from '@/api/client'
import { useAppStore } from '@/stores/app'
import type { OfficeCell, OfficeMergedRange, OfficeSheet } from '@/stores/app'
import OfficeChartView from './OfficeChartView.vue'

const store = useAppStore()

const doc = computed<any>(() => store.activeTab?.office || null)
const tab = computed(() => store.activeTab)

const sheetIdx = ref(0)
const slideIdx = ref(0)
const chapterIdx = ref(0)
const excelLimit = ref(200)
const selected = ref<{ r: number; c: number; ref: string } | null>(null)
const cellInput = ref('')
const asFormula = ref(false)
const saving = ref(false)
const validating = ref(false)

watch(
  () => store.activeTabKey,
  () => {
    sheetIdx.value = 0
    slideIdx.value = 0
    chapterIdx.value = 0
    excelLimit.value = 200
    selected.value = null
    cellInput.value = ''
    asFormula.value = false
  },
)

watch([sheetIdx, () => store.activeTabKey], () => {
  selected.value = null
  cellInput.value = ''
  asFormula.value = false
})

const kindLabel = computed(() => {
  const k = doc.value?.kind
  if (k === 'word') return 'Word 文档'
  if (k === 'excel') return 'Excel 工作簿'
  if (k === 'ppt') return 'PowerPoint 演示'
  if (k === 'odf') return (doc.value?.sheets || []).length ? 'ODF 表格' : 'ODF 文档'
  if (k === 'epub') return 'EPUB 电子书'
  return '办公文档'
})

const sheet = computed<any>(() => doc.value?.sheets?.[sheetIdx.value] || null)
const colCount = computed(() => {
  const rows = sheet.value?.rows
  if (!Array.isArray(rows)) return 0
  let n = 0
  for (const row of rows) if (Array.isArray(row)) n = Math.max(n, row.length)
  return n
})
const columns = computed(() => Array.from({ length: colCount.value }, (_, i) => colName(i)))
const visibleRows = computed<any[]>(() => {
  const rows = sheet.value?.rows
  return Array.isArray(rows) ? rows.slice(0, excelLimit.value) : []
})
const hasMoreRows = computed(() => {
  const rows = sheet.value?.rows
  return Array.isArray(rows) && rows.length > excelLimit.value
})

const mergedMap = computed(() => {
  const m = new Map<string, { rowspan: number; colspan: number; owner: boolean }>()
  const ranges: OfficeMergedRange[] = sheet.value?.merged || []
  for (const g of ranges) {
    const rowspan = Math.max(1, (g.r2 ?? g.r1) - (g.r1 ?? 0) + 1)
    const colspan = Math.max(1, (g.c2 ?? g.c1) - (g.c1 ?? 0) + 1)
    for (let r = g.r1; r <= (g.r2 ?? g.r1); r++) {
      for (let c = g.c1; c <= (g.c2 ?? g.c1); c++) {
        m.set(`${r}:${c}`, { rowspan, colspan, owner: r === g.r1 && c === g.c1 })
      }
    }
  }
  return m
})

interface GridCell {
  text: string
  cell: OfficeCell | null
  rowspan: number
  colspan: number
}
const gridRows = computed<GridCell[][]>(() =>
  visibleRows.value.map((row, ri) =>
    columns.value.map((_, ci) => {
      const cell: OfficeCell | null = sheet.value?.cells?.[ri]?.[ci] || null
      const span = mergedMap.value.get(`${ri}:${ci}`)
      return {
        text: row[ci] ?? '',
        cell,
        // 被合并覆盖的单元格不渲染 td，交给左上角的 owner 用 rowspan/colspan 占位
        rowspan: span ? (span.owner ? span.rowspan : 0) : 1,
        colspan: span ? (span.owner ? span.colspan : 0) : 1,
      }
    }),
  ),
)

const selectedCell = computed<OfficeCell | null>(() => {
  const s = selected.value
  if (!s) return null
  return sheet.value?.cells?.[s.r]?.[s.c] || null
})

const editable = computed(() => {
  const p = (tab.value?.sourcePath || '').toLowerCase()
  return /\.(xlsx|xlsm|xltx|xltm)$/.test(p)
})

function selectCell(r: number, c: number, cell: OfficeCell | null) {
  selected.value = { r, c, ref: (cell && cell.ref) || colName(c) + (r + 1) }
  cellInput.value = cell?.f || cell?.v || ''
  asFormula.value = !!cell?.f
}

async function saveCell() {
  if (!selected.value || !tab.value || saving.value) return
  saving.value = true
  try {
    const r: any = await store.editOfficeCell(
      tab.value.key,
      sheet.value?.name || '',
      selected.value.ref,
      cellInput.value,
      asFormula.value,
    )
    const backup = r?.backup ? `；已备份：${r.backup}` : ''
    ElMessage.success({
      message: `已写入 ${selected.value.ref}，结构校验通过${backup}`,
      duration: 7000,
    })
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    saving.value = false
  }
}

/** v3.10.4：主动结构校验，让用户确认文件仍能被 Word/Excel/WPS 正常打开。 */
async function validateFile() {
  if (!tab.value?.sourcePath) {
    toast.warning('该文档来自压缩包，请解压后校验')
    return
  }
  validating.value = true
  try {
    const r = await api.validateDocument(tab.value.sourcePath)
    if (r.valid) {
      toast.success('结构校验通过：ZIP / XML / 工作表引用均正常')
    } else {
      ElMessage.warning({
        message: `发现 ${r.problems.length} 个结构问题：${r.problems.slice(0, 3).join('；')}`,
        duration: 8000,
      })
    }
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    validating.value = false
  }
}

const slide = computed<any>(() => doc.value?.slides?.[slideIdx.value] || null)
const chapter = computed<any>(() => doc.value?.chapters?.[chapterIdx.value] || null)

function colName(i: number): string {
  let n = i + 1
  let s = ''
  while (n > 0) {
    const m = (n - 1) % 26
    s = String.fromCharCode(65 + m) + s
    n = Math.floor((n - 1) / 26)
  }
  return s
}

/** 内嵌部件必须来自独立打开的本地文档；压缩包内文档没有独立路径，只能提示。 */
function partUrl(part?: string): string {
  if (!part || !tab.value?.sourcePath) return ''
  return api.officePartUrl(tab.value.sourcePath, part)
}

function fmtSize(n?: number): string {
  if (!n || n < 0) return ''
  if (n >= 1048576) return (n / 1048576).toFixed(2) + ' MB'
  if (n >= 1024) return (n / 1024).toFixed(1) + ' KB'
  return n + ' B'
}
</script>

<template>
  <div v-if="tab && doc" class="cc-office">
    <div class="cc-office-bar">
      <span class="cc-office-tag">{{ kindLabel }}</span>
      <span class="cc-office-name" :title="tab.title">{{ tab.title }}</span>
      <span v-if="tab.sizeBytes" class="cc-office-size">{{ fmtSize(tab.sizeBytes) }}</span>
      <span v-if="editable" class="cc-office-note">XLSX 单元格写回：自动备份 + 结构校验</span>
      <span v-else class="cc-office-note">只读结构化预览 · 修改请回到原软件</span>
      <button class="cc-office-validate" :disabled="validating" @click="validateFile">
        {{ validating ? '校验中…' : '校验文件结构' }}
      </button>
    </div>

    <div v-if="doc.warnings && doc.warnings.length" class="cc-office-warn">
      <div v-for="(w, i) in doc.warnings" :key="i">⚠ {{ w }}</div>
    </div>

    <div v-if="doc.attachments && doc.attachments.length" class="cc-office-attach">
      <span class="cc-attach-title">内嵌附件（{{ doc.attachments.length }}）</span>
      <a v-for="(a, i) in doc.attachments" :key="i" :href="partUrl(a.path)" :title="a.path" download>
        {{ a.name }}
        <small>{{ fmtSize(a.size) }}</small>
      </a>
    </div>

    <!-- Word -->
    <div v-if="doc.kind === 'word'" class="cc-office-body cc-word">
      <template v-for="(b, i) in doc.blocks || []" :key="i">
        <div v-if="b.type === 'table'" class="cc-office-block">
          <div class="cc-block-label">表格 {{ i + 1 }}</div>
          <div class="cc-table-scroll">
            <table class="cc-grid">
              <tbody>
                <tr v-for="(row, ri) in b.rows || []" :key="ri">
                  <td v-for="(cell, ci) in row" :key="ci">{{ cell }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
        <div v-else-if="b.type === 'image'" class="cc-office-block">
          <div class="cc-block-label">内嵌图片 · {{ b.name || '' }}</div>
          <img v-if="partUrl(b.src)" :src="partUrl(b.src)" :alt="b.name || '内嵌图片'" class="cc-office-image" />
          <div v-else class="cc-office-hint">该文档来自压缩包，图片需在解压后打开</div>
        </div>
        <div v-else-if="b.type === 'chart'" class="cc-office-block">
          <div class="cc-block-label">内嵌图表</div>
          <OfficeChartView :chart="b.chart || null" />
        </div>
        <div v-else class="cc-office-block">
          <span v-if="b.label" class="cc-block-label">{{ b.label }}</span>
          <div :class="['cc-paragraph', b.type]" :title="b.style || ''">{{ b.text }}</div>
        </div>
      </template>
      <div v-if="!doc.blocks || !doc.blocks.length" class="cc-office-empty">未抽取到正文内容</div>
    </div>

    <!-- Excel / ODS 多工作表 -->
    <div v-else-if="doc.kind === 'excel' || (doc.kind === 'odf' && doc.sheets?.length)" class="cc-office-body cc-excel">
      <div class="cc-excel-side">
        <div class="cc-side-title">工作表（{{ (doc.sheets || []).length }}）</div>
        <button
          v-for="(s, i) in doc.sheets || []"
          :key="i"
          class="cc-side-item"
          :class="{ active: i === sheetIdx }"
          @click="sheetIdx = i"
        >
          <span>{{ s.name || 'Sheet ' + (i + 1) }}</span>
          <span v-if="s.state && s.state !== 'visible'" class="cc-sheet-hidden">{{ s.state }}</span>
        </button>
      </div>
      <div class="cc-excel-main">
        <template v-if="sheet">
          <div v-if="sheet.error" class="cc-sheet-error">{{ sheet.error }}</div>
          <div v-if="doc.kind === 'excel'" class="cc-formula-bar">
            <span class="cc-name-box">{{ selected?.ref || '—' }}</span>
            <span class="cc-fx">fx</span>
            <input
              v-model="cellInput"
              class="cc-formula-input"
              :placeholder="selected ? '单元格内容 / 公式' : '点击表格单元格查看公式与缓存值'"
              @keyup.enter="saveCell"
            />
            <label v-if="editable" class="cc-formula-mode" title="勾选后按公式写入并触发重算">
              <input v-model="asFormula" type="checkbox" />
              公式
            </label>
            <button v-if="editable && selected" class="cc-formula-save" :disabled="saving" @click="saveCell">
              {{ saving ? '写入中…' : '写入' }}
            </button>
            <span v-else-if="!editable" class="cc-formula-readonly">只读</span>
          </div>
          <div class="cc-formula-meta">
            <span v-if="sheet.dimension">区域 {{ sheet.dimension }}</span>
            <span v-if="sheet.formulaCount">公式 {{ sheet.formulaCount }}</span>
            <span v-if="(sheet.merged || []).length">合并 {{ sheet.merged.length }}</span>
            <span v-if="sheet.truncated">已截断（超出预览上限）</span>
          </div>
          <div class="cc-table-scroll">
            <table class="cc-grid cc-grid-excel">
              <thead>
                <tr>
                  <th class="cc-row-no">#</th>
                  <th v-for="c in columns" :key="c">{{ c }}</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(row, ri) in gridRows" :key="ri">
                  <td class="cc-row-no">{{ ri + 1 }}</td>
                  <template v-for="(gc, ci) in row" :key="ci">
                    <td
                      v-if="gc.rowspan > 0"
                      :class="{
                        'cc-cell-formula': !!gc.cell?.f,
                        'cc-cell-selected': selected?.r === ri && selected?.c === ci,
                        'cc-cell-merged': gc.rowspan > 1 || gc.colspan > 1,
                      }"
                      :rowspan="gc.rowspan"
                      :colspan="gc.colspan"
                      :title="gc.cell?.f ? '=' + gc.cell.f : gc.cell?.ref || ''"
                      @click="selectCell(ri, ci, gc.cell)"
                    >
                      <span v-if="gc.cell?.f" class="cc-fx-mark">fx</span>
                      {{ gc.text }}
                    </td>
                  </template>
                </tr>
              </tbody>
            </table>
          </div>
          <!-- v3.10.7：工作表内嵌图片（含只有 media 部件的兜底展示） -->
          <div
            v-if="(sheet.images && sheet.images.length) || (doc.images && doc.images.length)"
            class="cc-sheet-images"
          >
            <div class="cc-block-label">工作表图片</div>
            <template
              v-for="(img, i) in sheet.images && sheet.images.length ? sheet.images : doc.images || []"
              :key="'xi' + i"
            >
              <img v-if="partUrl(img)" :src="partUrl(img)" alt="工作表图片" class="cc-office-image" />
              <div v-else class="cc-office-hint">压缩包内文档的图片需在解压后打开</div>
            </template>
          </div>
          <div class="cc-excel-foot">
            <span>共 {{ (sheet.rows || []).length }} 行 · 当前显示 {{ visibleRows.length }} 行</span>
            <button v-if="hasMoreRows" class="cc-more" @click="excelLimit += 200">加载更多</button>
          </div>
        </template>
        <div v-else class="cc-office-empty">未抽取到工作表</div>
      </div>
    </div>

    <!-- PowerPoint -->
    <div v-else-if="doc.kind === 'ppt'" class="cc-office-body cc-ppt">
      <div class="cc-ppt-side">
        <div class="cc-side-title">幻灯片（{{ (doc.slides || []).length }}）</div>
        <button
          v-for="(s, i) in doc.slides || []"
          :key="i"
          class="cc-side-item"
          :class="{ active: i === slideIdx }"
          @click="slideIdx = i"
        >
          第 {{ s.index || i + 1 }} 页
        </button>
      </div>
      <div class="cc-ppt-main">
        <div v-if="slide" class="cc-slide">
          <div class="cc-slide-head">幻灯片 {{ slide.index || slideIdx + 1 }}</div>
          <div v-if="slide.error" class="cc-sheet-error">{{ slide.error }}</div>
          <div v-for="(line, i) in slide.lines || []" :key="i" class="cc-slide-line">{{ line }}</div>
          <div v-if="slide.images && slide.images.length" class="cc-slide-rich">
            <div class="cc-block-label">本页图片</div>
            <template v-for="(img, i) in slide.images" :key="'im' + i">
              <img v-if="partUrl(img)" :src="partUrl(img)" alt="幻灯片图片" class="cc-office-image" />
              <div v-else class="cc-office-hint">压缩包内文档的图片需在解压后打开</div>
            </template>
          </div>
          <div v-if="slide.charts && slide.charts.length" class="cc-slide-rich">
            <div class="cc-block-label">本页图表</div>
            <OfficeChartView v-for="(c, i) in slide.charts" :key="'ch' + i" :chart="c.chart" />
          </div>
          <div v-if="slide.notes && slide.notes.length" class="cc-slide-notes">
            <div class="cc-block-label">备注</div>
            <div v-for="(line, i) in slide.notes" :key="i" class="cc-slide-line">{{ line }}</div>
          </div>
        </div>
        <div v-else class="cc-office-empty">未抽取到幻灯片</div>
      </div>
    </div>

    <!-- ODF / EPUB -->
    <div v-else-if="doc.kind === 'odf' || doc.kind === 'epub'" class="cc-office-body cc-ppt">
      <div class="cc-ppt-side">
        <div class="cc-side-title">章节（{{ (doc.chapters || []).length }}）</div>
        <button
          v-for="(c, i) in doc.chapters || []"
          :key="i"
          class="cc-side-item"
          :class="{ active: i === chapterIdx }"
          @click="chapterIdx = i"
          :title="c.title"
        >
          {{ c.title }}
        </button>
      </div>
      <div class="cc-ppt-main">
        <div v-if="chapter" class="cc-slide">
          <div class="cc-slide-head">{{ chapter.title }}</div>
          <div v-for="(line, i) in chapter.lines || []" :key="i" class="cc-slide-line">{{ line }}</div>
        </div>
        <div v-else class="cc-office-empty">未抽取到章节内容</div>
      </div>
    </div>

    <!-- 兜底：结构缺失时至少还能看纯文本 -->
    <div v-else class="cc-office-body cc-fallback">
      <pre>{{ doc.text || '' }}</pre>
    </div>
  </div>
  <div v-else class="cc-office-idle">当前没有打开的办公文档</div>
</template>

<style scoped>
.cc-office {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--el-bg-color);
  color: var(--el-text-color-primary);
}
.cc-office-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
  height: 34px;
  padding: 0 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  font-size: 12px;
}
.cc-office-tag {
  padding: 2px 8px;
  border-radius: 10px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
  white-space: nowrap;
}
.cc-office-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 40%;
}
.cc-office-size,
.cc-office-note {
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.cc-office-note {
  margin-left: auto;
}
.cc-office-validate {
  margin-left: 8px;
  padding: 2px 9px;
  border: 1px solid var(--el-border-color);
  border-radius: 5px;
  background: var(--el-bg-color);
  color: var(--el-text-color-regular);
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
}
.cc-office-validate:hover:not(:disabled) {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary);
}
.cc-office-validate:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.cc-office-warn {
  flex: none;
  padding: 6px 12px;
  background: var(--el-color-warning-light-9);
  color: var(--el-color-warning-dark-2);
  font-size: 12px;
  line-height: 1.6;
}
.cc-office-attach {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  flex: none;
  padding: 6px 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  background: var(--el-fill-color-lighter);
  font-size: 12px;
}
.cc-attach-title {
  color: var(--el-text-color-secondary);
  font-weight: 600;
}
.cc-office-attach a {
  color: var(--el-color-primary);
  text-decoration: none;
}
.cc-office-attach small {
  color: var(--el-text-color-secondary);
}
.cc-office-image {
  display: block;
  max-width: min(100%, 720px);
  max-height: 520px;
  margin: 6px 0;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: #fff;
  object-fit: contain;
}
.cc-office-hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.cc-slide-rich {
  margin: 14px 0;
}
.cc-office-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
}
.cc-word {
  padding: 18px 24px 40px;
}
.cc-office-block {
  margin-bottom: 14px;
}
.cc-block-label {
  display: inline-block;
  margin-bottom: 4px;
  padding: 1px 7px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
.cc-paragraph {
  font-size: 13px;
  line-height: 1.85;
  white-space: pre-wrap;
  word-break: break-word;
}
.cc-paragraph.heading {
  font-size: 16px;
  font-weight: 600;
  color: var(--el-color-primary);
}
.cc-paragraph.section {
  padding: 8px 10px;
  border-left: 3px solid var(--el-color-primary-light-5);
  background: var(--el-fill-color-lighter);
}
.cc-excel,
.cc-ppt {
  display: flex;
  overflow: hidden;
}
.cc-excel-side,
.cc-ppt-side {
  width: 180px;
  flex: none;
  padding: 8px;
  border-right: 1px solid var(--el-border-color-lighter);
  overflow: auto;
  background: var(--el-fill-color-lighter);
}
.cc-side-title {
  padding: 4px 8px 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.cc-side-item {
  display: block;
  width: 100%;
  margin-bottom: 3px;
  padding: 7px 9px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--el-text-color-regular);
  font-size: 12px;
  text-align: left;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  cursor: pointer;
}
.cc-side-item:hover {
  background: var(--el-fill-color);
}
.cc-side-item.active {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}
.cc-side-item span:first-child {
  overflow: hidden;
  text-overflow: ellipsis;
}
.cc-sheet-hidden {
  float: right;
  margin-left: 6px;
  padding: 0 5px;
  border-radius: 6px;
  background: var(--el-fill-color);
  color: var(--el-text-color-secondary);
  font-size: 10px;
}
.cc-formula-bar {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: none;
  margin-bottom: 6px;
  padding: 5px 7px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
}
.cc-name-box {
  min-width: 64px;
  padding: 3px 7px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 4px;
  background: var(--el-bg-color);
  font-size: 12px;
  font-weight: 600;
  text-align: center;
}
.cc-fx {
  color: var(--el-color-primary);
  font-family: Georgia, serif;
  font-size: 14px;
  font-style: italic;
}
.cc-formula-input {
  flex: 1;
  min-width: 0;
  padding: 4px 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  background: var(--el-bg-color);
  color: var(--el-text-color-primary);
  font-family: var(--el-font-family-monospace, monospace);
  font-size: 12px;
  outline: none;
}
.cc-formula-input:focus {
  border-color: var(--el-color-primary);
}
.cc-formula-mode {
  display: flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  color: var(--el-text-color-regular);
  white-space: nowrap;
}
.cc-formula-save,
.cc-formula-readonly {
  padding: 3px 10px;
  border: 1px solid var(--el-color-primary);
  border-radius: 5px;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 12px;
  white-space: nowrap;
  cursor: pointer;
}
.cc-formula-save:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.cc-formula-readonly {
  border-color: var(--el-border-color-light);
  background: var(--el-fill-color);
  color: var(--el-text-color-secondary);
  cursor: default;
}
.cc-formula-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 6px;
  font-size: 11px;
  color: var(--el-text-color-secondary);
}
.cc-fx-mark {
  margin-right: 4px;
  padding: 0 3px;
  border-radius: 3px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-family: Georgia, serif;
  font-style: italic;
}
.cc-cell-formula {
  background: var(--el-color-primary-light-9);
}
.cc-cell-selected {
  outline: 2px solid var(--el-color-primary);
  outline-offset: -2px;
}
.cc-cell-merged {
  font-weight: 600;
}
.cc-excel-main,
.cc-ppt-main {
  flex: 1;
  min-width: 0;
  overflow: auto;
  padding: 10px 12px 24px;
}
.cc-table-scroll {
  overflow: auto;
  max-width: 100%;
}
.cc-grid {
  border-collapse: collapse;
  font-size: 12px;
  white-space: nowrap;
}
.cc-grid th,
.cc-grid td {
  padding: 5px 9px;
  border: 1px solid var(--el-border-color-lighter);
  text-align: left;
}
.cc-grid th {
  position: sticky;
  top: 0;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-regular);
  font-weight: 600;
}
.cc-grid-excel td {
  max-width: 280px;
  overflow: hidden;
  text-overflow: ellipsis;
}
.cc-row-no {
  min-width: 42px;
  color: var(--el-text-color-placeholder);
  text-align: right !important;
}
.cc-sheet-images {
  margin: 14px 0;
  padding: 8px 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
}
.cc-excel-foot {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.cc-more {
  padding: 3px 10px;
  border: 1px solid var(--el-border-color);
  border-radius: 5px;
  background: var(--el-bg-color);
  color: var(--el-color-primary);
  cursor: pointer;
}
.cc-slide {
  max-width: 860px;
  margin: 0 auto;
  padding: 28px 36px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
  background: var(--el-bg-color-overlay);
  min-height: 420px;
}
.cc-slide-head {
  margin-bottom: 18px;
  padding-bottom: 10px;
  border-bottom: 2px solid var(--el-color-primary);
  font-size: 18px;
  font-weight: 600;
}
.cc-slide-line {
  margin-bottom: 9px;
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
}
.cc-slide-notes {
  margin-top: 24px;
  padding-top: 12px;
  border-top: 1px dashed var(--el-border-color);
  color: var(--el-text-color-secondary);
}
.cc-sheet-error {
  margin-bottom: 10px;
  color: var(--el-color-danger);
  font-size: 12px;
}
.cc-office-empty,
.cc-office-idle {
  padding: 32px;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.cc-office-idle {
  height: 100%;
}
.cc-fallback pre {
  margin: 0;
  padding: 16px;
  font-family: var(--el-font-family-monospace, monospace);
  font-size: 12px;
  white-space: pre-wrap;
}
</style>
