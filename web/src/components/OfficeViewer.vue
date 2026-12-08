<script setup lang="ts">
/**
 * OfficeViewer.vue —— 办公文档结构化只读预览（v3.9.0）
 *
 * 不再把 docx/xlsx/pptx 抽成纯文本塞 Monaco：
 * - Word：按段落/标题/表格/页眉脚注分块
 * - Excel：工作表切换 + 表格预览（分片加载，默认 200 行）
 * - PPT：幻灯片列表 + 当前页正文 + 备注
 * - ODF/EPUB：章节列表 + 正文
 */
import { computed, ref, watch } from 'vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()

const doc = computed<any>(() => store.activeTab?.office || null)
const tab = computed(() => store.activeTab)

const sheetIdx = ref(0)
const slideIdx = ref(0)
const chapterIdx = ref(0)
const excelLimit = ref(200)

watch(() => store.activeTabKey, () => {
  sheetIdx.value = 0
  slideIdx.value = 0
  chapterIdx.value = 0
  excelLimit.value = 200
})

const kindLabel = computed(() => {
  const k = doc.value?.kind
  if (k === 'word') return 'Word 文档'
  if (k === 'excel') return 'Excel 工作簿'
  if (k === 'ppt') return 'PowerPoint 演示'
  if (k === 'odf') return 'ODF 文档'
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
      <span class="cc-office-note">只读结构化预览 · 修改请回到原软件</span>
    </div>

    <div v-if="doc.warnings && doc.warnings.length" class="cc-office-warn">
      <div v-for="(w, i) in doc.warnings" :key="i">⚠ {{ w }}</div>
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
        <div v-else class="cc-office-block">
          <span v-if="b.label" class="cc-block-label">{{ b.label }}</span>
          <div :class="['cc-paragraph', b.type]" :title="b.style || ''">{{ b.text }}</div>
        </div>
      </template>
      <div v-if="!doc.blocks || !doc.blocks.length" class="cc-office-empty">未抽取到正文内容</div>
    </div>

    <!-- Excel -->
    <div v-else-if="doc.kind === 'excel'" class="cc-office-body cc-excel">
      <div class="cc-excel-side">
        <div class="cc-side-title">工作表（{{ (doc.sheets || []).length }}）</div>
        <button
          v-for="(s, i) in doc.sheets || []"
          :key="i"
          class="cc-side-item"
          :class="{ active: i === sheetIdx }"
          @click="sheetIdx = i"
        >{{ s.name || ('Sheet ' + (i + 1)) }}</button>
      </div>
      <div class="cc-excel-main">
        <template v-if="sheet">
          <div v-if="sheet.error" class="cc-sheet-error">{{ sheet.error }}</div>
          <div class="cc-table-scroll">
            <table class="cc-grid cc-grid-excel">
              <thead>
                <tr>
                  <th class="cc-row-no">#</th>
                  <th v-for="c in columns" :key="c">{{ c }}</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(row, ri) in visibleRows" :key="ri">
                  <td class="cc-row-no">{{ ri + 1 }}</td>
                  <td v-for="c in columns" :key="c">{{ row[columns.indexOf(c)] ?? '' }}</td>
                </tr>
              </tbody>
            </table>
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
        >第 {{ s.index || i + 1 }} 页</button>
      </div>
      <div class="cc-ppt-main">
        <div v-if="slide" class="cc-slide">
          <div class="cc-slide-head">幻灯片 {{ slide.index || slideIdx + 1 }}</div>
          <div v-if="slide.error" class="cc-sheet-error">{{ slide.error }}</div>
          <div v-for="(line, i) in slide.lines || []" :key="i" class="cc-slide-line">{{ line }}</div>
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
        >{{ c.title }}</button>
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
.cc-office-size, .cc-office-note {
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.cc-office-note { margin-left: auto; }
.cc-office-warn {
  flex: none;
  padding: 6px 12px;
  background: var(--el-color-warning-light-9);
  color: var(--el-color-warning-dark-2);
  font-size: 12px;
  line-height: 1.6;
}
.cc-office-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
}
.cc-word {
  padding: 18px 24px 40px;
}
.cc-office-block { margin-bottom: 14px; }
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
.cc-excel, .cc-ppt {
  display: flex;
  overflow: hidden;
}
.cc-excel-side, .cc-ppt-side {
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
.cc-side-item:hover { background: var(--el-fill-color); }
.cc-side-item.active {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}
.cc-excel-main, .cc-ppt-main {
  flex: 1;
  min-width: 0;
  overflow: auto;
  padding: 10px 12px 24px;
}
.cc-table-scroll { overflow: auto; max-width: 100%; }
.cc-grid {
  border-collapse: collapse;
  font-size: 12px;
  white-space: nowrap;
}
.cc-grid th, .cc-grid td {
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
.cc-grid-excel td { max-width: 280px; overflow: hidden; text-overflow: ellipsis; }
.cc-row-no {
  min-width: 42px;
  color: var(--el-text-color-placeholder);
  text-align: right !important;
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
.cc-office-empty, .cc-office-idle {
  padding: 32px;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.cc-office-idle { height: 100%; }
.cc-fallback pre {
  margin: 0;
  padding: 16px;
  font-family: var(--el-font-family-monospace, monospace);
  font-size: 12px;
  white-space: pre-wrap;
}
</style>
