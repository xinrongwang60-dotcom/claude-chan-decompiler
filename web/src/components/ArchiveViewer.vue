<script setup lang="ts">
/**
 * ArchiveViewer.vue —— 压缩包内容预览（v3.15.0 重构）
 *
 * v3.10.0 起压缩包不走"解包成反编译工程"。v3.15.0 把目录树移到左侧
 * FileTree 面板统一显示，本组件只负责右侧内容预览：文本 / 图片 / 音视频 /
 * 办公文档 / 下一级压缩包；文本与办公文档点"打开"转成独立标签。
 * 选中的条目通过 store.archive.selected 与左侧树共享。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'
import { api } from '@/api/client'
import { useAppStore } from '@/stores/app'
import type { ArchiveEntry } from '@/stores/app'
import CodePreview from './CodePreview.vue'
import { previewLang } from '@/utils/previewLang'

const store = useAppStore()
const tab = computed(() => store.activeTab)
const arc = computed(() => tab.value?.archive || null)

/** v3.15.0：选中条目路径存 store，左侧树与右侧预览共享。 */
const selectedPath = computed({
  get: () => arc.value?.selected || '',
  set: (v: string) => {
    if (tab.value) store.selectArchiveEntry(tab.value.key, v)
  },
})
const previewText = ref('')
const previewEncoding = ref('')
const previewError = ref('')
const loading = ref(false)

/** v3.20.0：包内 .class 直接反编译出的源码，不再要求用户先「作为工程打开」。 */
const decompiledSource = ref('')
const decompileEngine = ref('')
const decompileError = ref('')
const decompiling = ref(false)

/** 切换标签 / 目录 / 选中条目时，把两种预览状态一起清掉。 */
function clearPreview() {
  previewText.value = ''
  previewEncoding.value = ''
  previewError.value = ''
  decompiledSource.value = ''
  decompileEngine.value = ''
  decompileError.value = ''
  decompiling.value = false
}

// 切标签/切目录时清空预览（选中状态随 tab 的 archive 独立保存）
watch(() => store.activeTabKey, clearPreview)
watch(() => arc.value?.current, clearPreview)
// v3.15.0：左侧树选中条目变化后，自动加载文本预览
// v3.20.0：.class 条目改为自动反编译，不再只显示「二进制条目」
watch(selectedPath, (p) => {
  clearPreview()
  const e = (arc.value?.entries || []).find((x) => !x.dir && x.path === p)
  if (e?.kind === 'text') void loadText()
  else if (e && isClassEntry(e.path)) void loadDecompiled()
})

const selected = computed<ArchiveEntry | null>(
  () => (arc.value?.entries || []).find((e) => !e.dir && e.path === selectedPath.value) || null,
)

const kindLabel = computed(() => {
  if (selected.value && isClassEntry(selected.value.path)) return 'Java 类'
  const k = selected.value?.kind || ''
  const map: Record<string, string> = {
    dir: '目录',
    archive: '压缩包',
    office: '办公文档',
    text: '文本',
    image: '图片',
    audio: '音频',
    video: '视频',
    binary: '二进制',
  }
  return map[k] || '文件'
})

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

/** .class / .dex 在表里都可能被标成 binary，但只有 .class 能单条反编译。 */
function isClassEntry(path: string): boolean {
  return /\.class$/i.test(String(path || '').replace(/\\/g, '/'))
}

async function loadDecompiled() {
  if (!tab.value?.archive || !selectedPath.value) return
  decompiling.value = true
  try {
    const r = await api.archiveDecompile(tab.value.archive.path, tab.value.archive.chain, selectedPath.value)
    decompiledSource.value = r.source || ''
    decompileEngine.value = r.engine || ''
  } catch (e: any) {
    decompileError.value = e?.message || String(e)
  } finally {
    decompiling.value = false
  }
}

/** 预览区用什么语言高亮：反编译源码固定 java，其余按扩展名 / 内容嗅探。 */
const previewLanguage = computed(() => {
  if (decompiledSource.value) return 'java'
  return previewLang(selectedPath.value, previewText.value)
})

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
    } else if (isClassEntry(selected.value.path)) {
      toast.info('源码已在下方显示', 'class 条目默认只读；要修改请点顶部「作为工程打开」')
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
  if (e.kind === 'image' || e.kind === 'audio' || e.kind === 'video') return api.archiveFileUrl(a.path, a.chain, e.path)
  return ''
})

/**
 * v3.18.0：包内条目被保存回写后，立刻同步三处显示——
 * 列表里的条目大小、右侧预览正文、以及选中行的「已保存」反馈。
 * 不做这个的话用户会看到「明明存了，大小还是旧的」，以为没生效。
 */
function onArchiveChanged(e: Event) {
  const d = (e as CustomEvent).detail || {}
  const cur = tab.value?.archive
  if (!cur || !d.entry) return
  if (String(d.path).toLowerCase() !== String(cur.path).toLowerCase()) return
  const hit = (cur.entries || []).find((x) => x.path === d.entry)
  if (hit) hit.size = Number(d.size) || 0
  if (selectedPath.value === d.entry && selected.value?.kind === 'text') void loadText()
}

onMounted(() => window.addEventListener('cc-archive-changed', onArchiveChanged))
onBeforeUnmount(() => window.removeEventListener('cc-archive-changed', onArchiveChanged))

/** v3.18.0：二进制条目导出到磁盘，交给外部工具处理（比"请先解压"有用得多）。 */
async function exportEntry() {
  if (!tab.value?.archive || !selected.value) return
  const w = window as any
  if (!w.ccElectron?.saveFile) {
    toast.info('当前环境不支持导出', '请在桌面版中使用')
    return
  }
  const dest = await w.ccElectron.saveFile(selected.value.name || 'entry.bin')
  if (!dest) return
  try {
    const r = await api.archiveExport(tab.value.archive.path, tab.value.archive.chain, selected.value.path, dest)
    toast.success('已导出', r.dest, { duration: 3000, copyable: true })
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/**
 * v3.18.0：把当前压缩包"升级"成可反编译的工程。
 * 压缩包浏览模式只能看资源和文本；要看 class、改代码、回写补丁，必须走工程链路。
 * 以前用户得关掉标签再从菜单重新打开同一个包，等于让他在两个视图之间来回找。
 */
async function openAsProject() {
  if (!tab.value?.archive) return
  const p = tab.value.archive.path
  try {
    await store.openProject(p)
    toast.success('已作为工程打开', '左侧树可浏览 class 并反编译', { duration: 2800 })
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}
</script>

<template>
  <div v-if="tab && arc" class="cc-archive">
    <div class="cc-archive-bar">
      <span class="cc-archive-tag">压缩包</span>
      <span class="cc-archive-name">{{ arc.name }}</span>
      <span class="cc-archive-count">{{ arc.total }} 项</span>
      <button v-if="arc.chain.length" class="cc-archive-back" @click="back">← 上一级</button>
      <span class="cc-archive-crumb">{{ arc.chain.length ? arc.chain.join(' / ') + ' / ' : '' }}{{ arc.current }}</span>
      <button class="cc-archive-link" @click="openAsProject">作为工程打开（可反编译 / 回写）</button>
      <button class="cc-archive-link" @click="store.closeTab(tab.key)">关闭</button>
    </div>
    <div v-if="arc.truncated" class="cc-archive-warn">条目超过预览上限，已截断显示</div>

    <div class="cc-archive-body">
      <!-- v3.15.0：目录树已移到左侧 FileTree 面板，这里只做内容预览 -->
      <div class="cc-archive-preview">
        <template v-if="selected">
          <div class="cc-preview-head">
            <span class="cc-preview-kind">{{ kindLabel }}</span>
            <span class="cc-preview-name" :title="selected.path">{{ selected.name }}</span>
            <span v-if="selected.size" class="cc-preview-size">{{ fmtSize(selected.size) }}</span>
            <button class="cc-preview-open" @click="openEntry">
              {{ selected.kind === 'archive' ? '进入压缩包' : '打开到编辑器' }}
            </button>
            <button v-if="selected.kind !== 'dir'" class="cc-preview-open cc-preview-export" @click="exportEntry">
              导出到磁盘
            </button>
          </div>
          <div class="cc-preview-path">{{ selected.path }}</div>

          <div v-if="previewError" class="cc-preview-error">{{ previewError }}</div>

          <img
            v-else-if="mediaUrl && selected.kind === 'image'"
            :src="mediaUrl"
            :alt="selected.name"
            class="cc-preview-image"
          />
          <video
            v-else-if="mediaUrl && selected.kind === 'video'"
            :src="mediaUrl"
            controls
            preload="metadata"
            playsinline
            class="cc-preview-video"
          />
          <audio
            v-else-if="mediaUrl && selected.kind === 'audio'"
            :src="mediaUrl"
            controls
            preload="metadata"
            class="cc-preview-audio"
          />

          <div v-else-if="selected.kind === 'office'" class="cc-preview-card">
            办公文档结构化预览需要打开到独立标签；点击右上角"打开到编辑器"。
          </div>
          <div v-else-if="selected.kind === 'archive'" class="cc-preview-card">
            这是一个嵌套压缩包。点击"进入压缩包"继续逐级浏览。
          </div>
          <div v-else-if="loading" class="cc-preview-card">读取中…</div>
          <!-- v3.20.0：配置文本与反编译源码都走只读 Monaco，按语言高亮 -->
          <div v-else-if="selected.kind === 'text'" class="cc-preview-code">
            <CodePreview :text="previewText" :language="previewLanguage" />
          </div>
          <div v-else-if="isClassEntry(selected.path)" class="cc-preview-code">
            <div v-if="decompiling" class="cc-preview-card">正在反编译（{{ decompileEngine || '选择引擎' }}）…</div>
            <div v-else-if="decompileError" class="cc-preview-error">{{ decompileError }}</div>
            <CodePreview v-else-if="decompiledSource" :text="decompiledSource" language="java" />
            <div v-else class="cc-preview-card">该条目没有可显示的源码。</div>
          </div>
          <div v-else class="cc-preview-card">
            二进制条目（{{ fmtSize(selected.size) }}）。点「导出到磁盘」用外部工具修改。
          </div>
          <div v-if="previewEncoding" class="cc-preview-foot">编码 {{ previewEncoding }}</div>
          <div v-else-if="decompileEngine && decompiledSource" class="cc-preview-foot">
            反编译引擎 {{ decompileEngine }} · Java 源码（只读）
          </div>
        </template>
        <div v-else class="cc-archive-empty">← 点击左侧目录树中的文件开始预览</div>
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
.cc-archive-name,
.cc-archive-crumb {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cc-archive-count,
.cc-archive-crumb {
  color: var(--el-text-color-secondary);
}
.cc-archive-crumb {
  flex: 1;
}
.cc-archive-back,
.cc-preview-open {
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
.cc-archive-body {
  display: flex;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}
.cc-archive-preview {
  flex: 1;
  min-width: 0;
  overflow: auto;
  padding: 12px 16px 24px;
}
.cc-preview-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.cc-preview-kind {
  padding: 2px 8px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
.cc-preview-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
}
.cc-preview-size {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.cc-preview-open {
  margin-left: auto;
}
/* v3.18.0：导出按钮跟在「打开」后面，不再抢右侧留白 */
.cc-preview-export {
  margin-left: 0;
  color: var(--el-text-color-regular);
}
.cc-preview-path {
  margin: 6px 0 12px;
  color: var(--el-text-color-placeholder);
  font-family: var(--el-font-family-monospace, monospace);
  font-size: 11px;
  word-break: break-all;
}
/* v3.20.0：只读 Monaco 预览区。父容器是 cc-archive-preview（可滚动），
   这里给一个固定高度，Monaco 的 automaticLayout 才能正确算行高。 */
.cc-preview-code {
  height: calc(100vh - 210px);
  min-height: 260px;
}
.cc-preview-card {
  padding: 28px;
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  line-height: 1.8;
}
.cc-preview-image,
.cc-preview-video {
  max-width: 100%;
  max-height: 70vh;
  display: block;
}
.cc-preview-audio {
  width: min(560px, 100%);
}
.cc-preview-error {
  margin-bottom: 10px;
  padding: 8px;
  border-radius: 6px;
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
  font-size: 12px;
}
.cc-preview-foot {
  margin-top: 10px;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
.cc-archive-empty {
  padding: 28px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  text-align: center;
}
</style>
