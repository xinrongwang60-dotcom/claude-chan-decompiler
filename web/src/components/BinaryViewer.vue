<script setup lang="ts">
/**
 * BinaryViewer.vue —— 原生二进制十六进制查看器（v3.13.0）
 *
 * dll / exe / so / dylib / o / lib 等此前被当文本读成空白编辑器。
 * 这里按页读取字节，展示 offset / hex / ASCII 三列 + 可打印字符串 +
 * PE/ELF/Mach-O 头信息。分页加载，大文件也不会卡死。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'
import { api } from '@/api/client'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
const tab = computed(() => store.activeTab)

/** 定位参数：独立文件用 path，工程树内文件用 rel。 */
const loc = computed(() => {
  const t = tab.value
  if (!t) return {}
  if (t.sourcePath) return { path: t.sourcePath }
  return { rel: t.rel }
})

interface HexRow {
  offset: string
  hex: string
  ascii: string
}
interface Header {
  format: string
  label: string
  arch: string
  detail: string
  size: number
}

const header = ref<Header | null>(null)
const rows = ref<HexRow[]>([])
const offset = ref(0)
const count = ref(0)
const total = ref(0)
const PAGE = 512
const loading = ref(false)

const strings = ref<string[]>([])
const stringFilter = ref('')
const showStrings = ref(false)

const filteredStrings = computed(() => {
  const kw = stringFilter.value.trim().toLowerCase()
  const list = kw ? strings.value.filter((s) => s.toLowerCase().includes(kw)) : strings.value
  return list.slice(0, 400)
})

const pageStart = computed(() => offset.value)
const pageEnd = computed(() => offset.value + count.value)
const hasPrev = computed(() => offset.value > 0)
const hasNext = computed(() => pageEnd.value < total.value)
const jumpInput = ref('')

async function loadInfo() {
  try {
    header.value = await api.binaryInfo(loc.value)
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

async function loadPage(nextOffset = offset.value) {
  loading.value = true
  try {
    const r = await api.binaryDump(loc.value, nextOffset, PAGE)
    rows.value = r.rows || []
    offset.value = r.offset
    count.value = r.count
    total.value = r.total
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    loading.value = false
  }
}

async function loadStrings() {
  if (strings.value.length) return
  try {
    const r = await api.binaryStrings(loc.value, 5)
    strings.value = r.strings || []
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

function fmtSize(n: number): string {
  if (n < 1024) return n + ' B'
  if (n < 1024 * 1024) return (n / 1024).toFixed(1) + ' KB'
  return (n / 1024 / 1024).toFixed(2) + ' MB'
}

function prevPage() {
  const target = Math.max(0, offset.value - PAGE * 8)
  void loadPage(target)
}
function nextPage() {
  if (hasNext.value) void loadPage(offset.value + count.value)
}
function jump() {
  const raw = jumpInput.value.trim()
  let n = -1
  if (/^0x/i.test(raw)) n = parseInt(raw, 16)
  else if (/^\d+$/.test(raw)) n = parseInt(raw, 10)
  if (!isNaN(n) && n >= 0) void loadPage(n)
  else toast.warning('输入十进制或 0x 开头的十六进制偏移')
}
function switchView(val: string) {
  showStrings.value = val === 'strings'
  if (showStrings.value) void loadStrings()
}

watch(
  () => store.activeTabKey,
  () => {
    header.value = null
    rows.value = []
    strings.value = []
    stringFilter.value = ''
    offset.value = 0
    count.value = 0
    total.value = 0
    void loadInfo()
    void loadPage(0)
  },
)

/** v3.14.0：文件被外部改动并重新加载后，刷新头信息与当前页。 */
function onReloadBinary() {
  offset.value = 0
  void loadInfo()
  void loadPage(0)
}

onMounted(() => {
  void loadInfo()
  void loadPage(0)
  window.addEventListener('cc-reload-binary', onReloadBinary)
})
onBeforeUnmount(() => {
  window.removeEventListener('cc-reload-binary', onReloadBinary)
})
</script>

<template>
  <div class="cc-bin">
    <div class="cc-bin-bar">
      <span v-if="header" class="cc-bin-badge">{{ header.label }}</span>
      <span v-if="header?.arch" class="cc-bin-tag">{{ header.arch }}</span>
      <span v-if="header?.detail" class="cc-bin-tag">{{ header.detail }}</span>
      <span class="cc-bin-size">{{ header ? fmtSize(header.size) : '' }}</span>
      <el-radio-group size="small" :model-value="showStrings ? 'strings' : 'hex'" @change="switchView">
        <el-radio-button value="hex">十六进制</el-radio-button>
        <el-radio-button value="strings">字符串</el-radio-button>
      </el-radio-group>
    </div>

    <template v-if="!showStrings">
      <div class="cc-bin-nav">
        <el-button size="small" :disabled="!hasPrev || loading" @click="prevPage">← 上一页</el-button>
        <span class="cc-bin-pos">{{ pageStart }} – {{ pageEnd }} / {{ total }}</span>
        <el-button size="small" :disabled="!hasNext || loading" @click="nextPage">下一页 →</el-button>
        <el-input v-model="jumpInput" size="small" class="cc-bin-jump" placeholder="偏移(0x…)" @keyup.enter="jump" />
        <el-button size="small" @click="jump">跳转</el-button>
      </div>
      <div class="cc-bin-body">
        <div v-if="loading" class="cc-bin-empty">加载中…</div>
        <div v-else-if="!rows.length" class="cc-bin-empty">空文件</div>
        <div v-for="r in rows" :key="r.offset" class="cc-bin-row">
          <span class="cc-bin-off">{{ r.offset }}</span>
          <span class="cc-bin-hex">{{ r.hex }}</span>
          <span class="cc-bin-ascii">{{ r.ascii }}</span>
        </div>
      </div>
    </template>

    <template v-else>
      <div class="cc-bin-nav">
        <el-input v-model="stringFilter" size="small" class="cc-bin-jump" placeholder="过滤字符串…" clearable />
        <span class="cc-bin-pos">{{ filteredStrings.length }} 条</span>
      </div>
      <div class="cc-bin-body">
        <div v-if="!filteredStrings.length" class="cc-bin-empty">没有可打印字符串</div>
        <div v-for="(s, i) in filteredStrings" :key="i" class="cc-bin-str">{{ s }}</div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.cc-bin {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  font-family: var(--el-font-family-monospace, monospace);
}
.cc-bin-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-bottom: 1px solid var(--el-border-color-light);
  flex: none;
  flex-wrap: wrap;
}
.cc-bin-badge {
  font-size: 12px;
  font-weight: 600;
  color: var(--el-color-primary);
}
.cc-bin-tag {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 3px;
  padding: 1px 6px;
}
.cc-bin-size {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  margin-left: auto;
}
.cc-bin-nav {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  flex: none;
}
.cc-bin-pos {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.cc-bin-jump {
  width: 150px;
}
.cc-bin-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 4px 10px;
  font-size: 12px;
  line-height: 1.5;
}
.cc-bin-row {
  display: flex;
  gap: 14px;
  white-space: pre;
}
.cc-bin-row:hover {
  background: var(--el-fill-color-light);
}
.cc-bin-off {
  color: var(--el-text-color-secondary);
  flex: none;
}
.cc-bin-hex {
  color: var(--el-text-color-primary);
  letter-spacing: 1px;
}
.cc-bin-ascii {
  color: var(--el-color-success);
}
.cc-bin-str {
  padding: 1px 4px;
  white-space: pre-wrap;
  word-break: break-all;
}
.cc-bin-str:hover {
  background: var(--el-fill-color-light);
}
.cc-bin-empty {
  padding: 20px;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
