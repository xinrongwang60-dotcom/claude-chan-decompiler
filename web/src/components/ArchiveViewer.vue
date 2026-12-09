<script setup lang="ts">
/**
 * ArchiveViewer.vue —— 压缩包左侧树逐级浏览（v3.10.0）
 *
 * 压缩包不再走"解包成反编译工程"，而是保留原有层级：
 * - 左侧树按目录折叠展开，支持逐级进入嵌套压缩包；
 * - 右侧按条目类型预览：文本 / 图片 / 音视频 / 办公文档 / 下一级压缩包；
 * - 文本与办公文档点"打开"转成独立标签；媒体直接用 Range 流式 URL。
 */
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'
import { api } from '@/api/client'
import { useAppStore } from '@/stores/app'
import type { ArchiveEntry } from '@/stores/app'

const store = useAppStore()
const tab = computed(() => store.activeTab)
const arc = computed(() => tab.value?.archive || null)

interface Node {
  path: string
  name: string
  dir: boolean
  entry?: ArchiveEntry
  depth: number
}

const expanded = ref<Record<string, boolean>>({})
const selectedPath = ref('')
const previewText = ref('')
const previewEncoding = ref('')
const previewError = ref('')
const loading = ref(false)

watch(() => store.activeTabKey, () => {
  expanded.value = {}
  selectedPath.value = ''
  previewText.value = ''
  previewEncoding.value = ''
  previewError.value = ''
})

watch(() => arc.value?.current, () => {
  selectedPath.value = ''
  previewText.value = ''
  previewError.value = ''
})

const nodes = computed<Node[]>(() => {
  const entries: ArchiveEntry[] = arc.value?.entries || []
  const dirs = new Map<string, ArchiveEntry>()
  for (const e of entries) {
    if (!e.dir) continue
    const p = e.path.replace(/\/$/, '')
    dirs.set(p, e)
  }
  // 为没有显式目录条目的路径补出目录节点
  for (const e of entries) {
    const parts = e.path.split('/')
    for (let i = 1; i < parts.length; i++) {
      const p = parts.slice(0, i).join('/')
      if (!dirs.has(p)) dirs.set(p, { path: p, name: parts[i - 1], dir: true, size: 0, kind: 'dir' })
    }
  }
  const children = new Map<string, Node[]>()
  const ensure = (parent: string) => {
    if (!children.has(parent)) children.set(parent, [])
    return children.get(parent)!
  }
  for (const d of dirs.values()) {
    const parent = d.path.includes('/') ? d.path.slice(0, d.path.lastIndexOf('/')) : ''
    ensure(parent).push({ path: d.path, name: d.name, dir: true, depth: 0 })
  }
  for (const e of entries) {
    if (e.dir) continue
    const parent = e.path.includes('/') ? e.path.slice(0, e.path.lastIndexOf('/')) : ''
    ensure(parent).push({ path: e.path, name: e.name, dir: false, entry: e, depth: 0 })
  }
  const sort = (list: Node[]) => {
    list.sort((a, b) => a.dir !== b.dir ? (a.dir ? -1 : 1)
      : a.name.localeCompare(b.name, 'zh-CN', { numeric: true }))
  }
  for (const list of children.values()) sort(list)
  const flat: Node[] = []
  const walk = (parent: string, depth: number) => {
    for (const n of children.get(parent) || []) {
      n.depth = depth
      flat.push(n)
      if (n.dir && expanded.value[n.path]) walk(n.path, depth + 1)
    }
  }
  walk('', 0)
  return flat
})

const selected = computed<ArchiveEntry | null>(() =>
  (arc.value?.entries || []).find((e) => !e.dir && e.path === selectedPath.value) || null)

const kindLabel = computed(() => {
  const k = selected.value?.kind || ''
  const map: Record<string, string> = {
    dir: '目录', archive: '压缩包', office: '办公文档', text: '文本',
    image: '图片', audio: '音频', video: '视频', binary: '二进制',
  }
  return map[k] || '文件'
})

function toggle(path: string) {
  expanded.value = { ...expanded.value, [path]: !expanded.value[path] }
}

async function choose(n: Node) {
  if (n.dir) { toggle(n.path); return }
  selectedPath.value = n.path
  previewText.value = ''
  previewEncoding.value = ''
  previewError.value = ''
  if (n.entry?.kind === 'text') await loadText()
}

async function loadText() {
  if (!tab.value?.archive || !selectedPath.value) return
  loading.value = true
  try {
    const r = await api.archiveRead(tab.value.archive.path, tab.value.archive.chain, selectedPath.value)
    previewText.value = r.text || ''
    previewEncoding.value = r.encoding || ''
  } catch (e: any) {
    previewError.value = e?.message || String(e)
  } finally {
    loading.value = false
  }
}

async function openEntry() {
  if (!tab.value || !selected.value) return
  const k = selected.value.kind
  try {
    if (k === 'archive') await store.enterArchive(tab.value.key, selected.value.path)
    else if (k === 'office') await store.openArchiveOffice(tab.value.key, selected.value.path)
    else if (k === 'text') await store.openArchiveText(tab.value.key, selected.value.path)
    else if (k === 'image' || k === 'audio' || k === 'video') {
      // 媒体已在右侧预览，这里给出明确反馈而不是静默失败
      toast.success('媒体已在右侧预览')
    } else {
      toast.warning('二进制条目仅支持预览元信息，请先解压到磁盘')
    }
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

async function back() {
  if (!tab.value) return
  try {
    await store.leaveArchive(tab.value.key)
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

function fmtSize(n?: number): string {
  if (!n || n < 0) return ''
  if (n >= 1048576) return (n / 1048576).toFixed(2) + ' MB'
  if (n >= 1024) return (n / 1024).toFixed(1) + ' KB'
  return n + ' B'
}

const mediaUrl = computed(() => {
  const a = tab.value?.archive
  const e = selected.value
  if (!a || !e) return ''
  if (e.kind === 'image' || e.kind === 'audio' || e.kind === 'video')
    return api.archiveFileUrl(a.path, a.chain, e.path)
  return ''
})
</script>

<template>
  <div v-if="tab && arc" class="cc-archive">
    <div class="cc-archive-bar">
      <span class="cc-archive-tag">压缩包</span>
      <span class="cc-archive-name">{{ arc.name }}</span>
      <span class="cc-archive-count">{{ arc.total }} 项</span>
      <button v-if="arc.chain.length" class="cc-archive-back" @click="back">← 上一级</button>
      <span class="cc-archive-crumb">{{ arc.chain.length ? arc.chain.join(' / ') + ' / ' : '' }}{{ arc.current }}</span>
      <button class="cc-archive-link" @click="store.closeTab(tab.key)">关闭</button>
    </div>
    <div v-if="arc.truncated" class="cc-archive-warn">条目超过预览上限，已截断显示</div>

    <div class="cc-archive-body">
      <div class="cc-archive-tree">
        <div class="cc-archive-tree-title">目录树</div>
        <div v-for="n in nodes" :key="n.path" class="cc-tree-row" :style="{ paddingLeft: (8 + n.depth * 14) + 'px' }">
          <button v-if="n.dir" class="cc-tree-node" @click="choose(n)">
            <span class="cc-tree-icon">{{ expanded[n.path] ? '▾' : '▸' }}</span>
            <span class="cc-tree-label">{{ n.name }}</span>
          </button>
          <button v-else class="cc-tree-node" :class="{ active: selectedPath === n.path }" @click="choose(n)">
            <span class="cc-tree-icon">{{ n.entry?.kind === 'archive' ? '▣' : '·' }}</span>
            <span class="cc-tree-label">{{ n.name }}</span>
          </button>
        </div>
        <div v-if="!nodes.length" class="cc-archive-empty">压缩包为空</div>
      </div>

      <div class="cc-archive-preview">
        <template v-if="selected">
          <div class="cc-preview-head">
            <span class="cc-preview-kind">{{ kindLabel }}</span>
            <span class="cc-preview-name" :title="selected.path">{{ selected.name }}</span>
            <span v-if="selected.size" class="cc-preview-size">{{ fmtSize(selected.size) }}</span>
            <button class="cc-preview-open" @click="openEntry">
              {{ selected.kind === 'archive' ? '进入压缩包' : '打开到编辑器' }}
            </button>
          </div>
          <div class="cc-preview-path">{{ selected.path }}</div>

          <div v-if="previewError" class="cc-preview-error">{{ previewError }}</div>

          <img v-else-if="mediaUrl && selected.kind === 'image'" :src="mediaUrl" :alt="selected.name" class="cc-preview-image" />
          <video v-else-if="mediaUrl && selected.kind === 'video'" :src="mediaUrl" controls preload="metadata" playsinline class="cc-preview-video" />
          <audio v-else-if="mediaUrl && selected.kind === 'audio'" :src="mediaUrl" controls preload="metadata" class="cc-preview-audio" />

          <div v-else-if="selected.kind === 'office'" class="cc-preview-card">
            办公文档结构化预览需要打开到独立标签；点击右上角"打开到编辑器"。
          </div>
          <div v-else-if="selected.kind === 'archive'" class="cc-preview-card">
            这是一个嵌套压缩包。点击"进入压缩包"继续逐级浏览。
          </div>
          <div v-else-if="loading" class="cc-preview-card">读取中…</div>
          <pre v-else-if="selected.kind === 'text'" class="cc-preview-text">{{ previewText }}</pre>
          <div v-else class="cc-preview-card">
            二进制条目（{{ fmtSize(selected.size) }}）。如需编辑请先解压到磁盘。
          </div>
          <div v-if="previewEncoding" class="cc-preview-foot">编码 {{ previewEncoding }}</div>
        </template>
        <div v-else class="cc-archive-empty">← 点击左侧文件开始预览</div>
      </div>
    </div>
  </div>
  <div v-else class="cc-archive-empty">当前没有打开的压缩包</div>
</template>

<style scoped>
.cc-archive {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--el-bg-color);
  color: var(--el-text-color-primary);
}
.cc-archive-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
  height: 34px;
  padding: 0 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  font-size: 12px;
}
.cc-archive-tag {
  padding: 2px 8px;
  border-radius: 10px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}
.cc-archive-name, .cc-archive-crumb {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cc-archive-count, .cc-archive-crumb { color: var(--el-text-color-secondary); }
.cc-archive-crumb { flex: 1; }
.cc-archive-back, .cc-preview-open {
  padding: 3px 10px;
  border: 1px solid var(--el-border-color);
  border-radius: 5px;
  background: var(--el-bg-color);
  color: var(--el-color-primary);
  font-size: 12px;
  white-space: nowrap;
  cursor: pointer;
}
.cc-archive-link {
  border: 0;
  background: transparent;
  color: var(--el-color-primary);
  font-size: 12px;
  cursor: pointer;
}
.cc-archive-warn {
  flex: none;
  padding: 6px 12px;
  background: var(--el-color-warning-light-9);
  color: var(--el-color-warning-dark-2);
  font-size: 12px;
}
.cc-archive-body { display: flex; flex: 1; min-height: 0; overflow: hidden; }
.cc-archive-tree {
  width: 240px;
  flex: none;
  overflow: auto;
  padding: 8px 0;
  border-right: 1px solid var(--el-border-color-lighter);
  background: var(--el-fill-color-lighter);
}
.cc-archive-tree-title {
  padding: 2px 12px 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.cc-tree-row { display: flex; align-items: center; }
.cc-tree-node {
  display: flex;
  align-items: center;
  gap: 5px;
  width: 100%;
  padding: 4px 8px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--el-text-color-regular);
  font-size: 12px;
  text-align: left;
  cursor: pointer;
}
.cc-tree-node:hover { background: var(--el-fill-color); }
.cc-tree-node.active {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}
.cc-tree-icon { width: 14px; flex: none; color: var(--el-text-color-placeholder); }
.cc-tree-label { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.cc-archive-preview { flex: 1; min-width: 0; overflow: auto; padding: 12px 16px 24px; }
.cc-preview-head { display: flex; align-items: center; gap: 10px; }
.cc-preview-kind {
  padding: 2px 8px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
.cc-preview-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-weight: 600; }
.cc-preview-size { color: var(--el-text-color-secondary); font-size: 12px; }
.cc-preview-open { margin-left: auto; }
.cc-preview-path {
  margin: 6px 0 12px;
  color: var(--el-text-color-placeholder);
  font-family: var(--el-font-family-monospace, monospace);
  font-size: 11px;
  word-break: break-all;
}
.cc-preview-text {
  margin: 0;
  padding: 14px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
  font-family: var(--el-font-family-monospace, monospace);
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}
.cc-preview-card {
  padding: 28px;
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  line-height: 1.8;
}
.cc-preview-image, .cc-preview-video { max-width: 100%; max-height: 70vh; display: block; }
.cc-preview-audio { width: min(560px, 100%); }
.cc-preview-error {
  margin-bottom: 10px;
  padding: 8px;
  border-radius: 6px;
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
  font-size: 12px;
}
.cc-preview-foot { margin-top: 10px; color: var(--el-text-color-secondary); font-size: 11px; }
.cc-archive-empty { padding: 28px; color: var(--el-text-color-secondary); font-size: 13px; text-align: center; }
</style>
