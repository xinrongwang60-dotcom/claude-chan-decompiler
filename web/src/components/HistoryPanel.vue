<script setup lang="ts">
/**
 * HistoryPanel.vue —— Claude 大小姐反编译工坊 · 文件版本历史面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.12.0）
 *
 * v3.12.0：接上后端 HistoryStore，展示真实文件版本——
 *   打开即备份原版、保存前留版、关闭落成编辑版本、原版不可变、拖入按内容指纹识别历史。
 *   可预览任一版本内容、还原、清空；原版带「不可变」标记。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { toast } from '@/composables/toast'
import { api, type HistoryGroup, type HistoryVersion, type HistoryView } from '@/api/client'

const props = defineProps<{ path?: string }>()
const emit = defineEmits<{ (e: 'close'): void }>()

const loading = ref(false)
const mode = ref<'current' | 'all'>('current')
const view = ref<HistoryView | null>(null)
const groups = ref<HistoryGroup[]>([])
const selectedGroup = ref('')
const versions = ref<HistoryVersion[]>([])
const previewText = ref('')
const previewTitle = ref('')
const showPreview = ref(false)

const hasPath = computed(() => !!props.path)

async function loadCurrent() {
  if (!props.path) {
    view.value = null
    versions.value = []
    return
  }
  loading.value = true
  try {
    const r = await api.historyVersions(props.path)
    view.value = r
    selectedGroup.value = r.group || ''
    versions.value = r.versions || []
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
    view.value = null
    versions.value = []
  } finally {
    loading.value = false
  }
}

async function loadAll() {
  loading.value = true
  try {
    const r = await api.historyGroups()
    groups.value = r.groups || []
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
    groups.value = []
  } finally {
    loading.value = false
  }
}

async function load() {
  if (mode.value === 'current') await loadCurrent()
  else await loadAll()
}

function pickGroup(g: HistoryGroup) {
  selectedGroup.value = g.group
  versions.value = g.versions || []
}

/** 预览版本内容（只读）。 */
async function preview(v: HistoryVersion) {
  if (!selectedGroup.value || v.file === '-') return
  try {
    const r = await api.historyContent(selectedGroup.value, v.file)
    previewText.value = r.text
    previewTitle.value = `${v.label} · ${v.ts}`
    showPreview.value = true
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 还原版本。原版不可变——还原的是把它写回源文件，不是改动历史本身。 */
async function restore(v: HistoryVersion) {
  if (!selectedGroup.value) return
  if (v.file === '-') {
    toast.warning('该条目只是操作记录，没有可还原内容')
    return
  }
  try {
    await ElMessageBox.confirm(`把「${v.label} · ${v.ts}」还原到原文件？当前内容会先自动留存一个版本。`, '还原版本', {
      type: 'warning',
      confirmButtonText: '还原',
      cancelButtonText: '取消',
    })
    const r = await api.historyRestore(selectedGroup.value, v.ts)
    toast.success('已还原：' + r.source)
    await load()
  } catch (e: any) {
    if (e !== 'cancel' && e?.message) ElMessage.error(e.message)
  }
}

/** 清空当前组历史（不可变原版保险库永不删除）。 */
async function wipe() {
  if (!selectedGroup.value) return
  try {
    await ElMessageBox.confirm('清空该文件的版本历史？原版会永久保留在不可变保险库中。', '清空历史', {
      type: 'warning',
      confirmButtonText: '清空',
      cancelButtonText: '取消',
    })
    await api.historyWipe(selectedGroup.value)
    toast.success('已清空（原版保留）')
    await load()
  } catch (e: any) {
    if (e !== 'cancel' && e?.message) ElMessage.error(e.message)
  }
}

watch(
  () => props.path,
  () => {
    if (mode.value === 'current') void loadCurrent()
  },
)
watch(mode, () => {
  void load()
})
onMounted(load)

function fmtSize(n: number): string {
  if (n < 1024) return n + 'B'
  if (n < 1024 * 1024) return Math.round(n / 1024) + 'KB'
  return (n / 1024 / 1024).toFixed(1) + 'MB'
}
</script>

<template>
  <div class="cc-history">
    <header class="cc-panel-head">
      <span class="cc-panel-title">{{ $t('history.title') }}</span>
      <el-button size="small" text @click="load">{{ $t('history.refresh') }}</el-button>
      <el-button size="small" text @click="emit('close')">{{ $t('ai.collapse') }}</el-button>
    </header>

    <div class="cc-history-tabs">
      <el-button size="small" :type="mode === 'current' ? 'primary' : ''" text @click="mode = 'current'">
        {{ $t('history.current') }}
      </el-button>
      <el-button size="small" :type="mode === 'all' ? 'primary' : ''" text @click="mode = 'all'">
        {{ $t('history.all') }}
      </el-button>
    </div>

    <div class="cc-history-body">
      <div v-if="loading" class="cc-history-empty">加载中…</div>

      <template v-else-if="mode === 'current'">
        <div v-if="!hasPath" class="cc-history-empty">
          <div class="cc-history-mark">🗂</div>
          <p>{{ $t('history.noFile') }}</p>
        </div>
        <div v-else-if="!versions.length" class="cc-history-empty">
          <div class="cc-history-mark">📝</div>
          <p>{{ $t('history.empty') }}</p>
          <p class="cc-history-sub">{{ $t('history.emptySub') }}</p>
        </div>
        <template v-else>
          <div class="cc-history-src" :title="view?.source || path">
            {{ view?.source || path }}
          </div>
          <div v-if="view && !view.matched" class="cc-history-hint">{{ $t('history.noMatch') }}</div>
          <div v-for="v in versions" :key="v.ts" class="cc-ver">
            <div class="cc-ver-head">
              <span class="cc-ver-label">{{ v.label }}</span>
              <span v-if="v.immutable" class="cc-ver-lock" :title="$t('history.immutableTip')">
                🔒 {{ $t('history.immutable') }}
              </span>
              <span class="cc-ver-ts">{{ v.ts }}</span>
            </div>
            <div class="cc-ver-meta">
              <span v-if="v.size >= 0">{{ fmtSize(v.size) }}</span>
              <span v-if="v.note">{{ v.note }}</span>
            </div>
            <div class="cc-ver-actions">
              <el-button v-if="v.file !== '-'" size="small" text @click="preview(v)">
                {{ $t('history.preview') }}
              </el-button>
              <el-button v-if="v.file !== '-'" size="small" text type="primary" @click="restore(v)">
                {{ $t('history.restore') }}
              </el-button>
            </div>
          </div>
          <el-button class="cc-history-wipe" size="small" text @click="wipe">{{ $t('history.clear') }}</el-button>
        </template>
      </template>

      <template v-else>
        <div v-if="!groups.length" class="cc-history-empty">
          <div class="cc-history-mark">🗂</div>
          <p>{{ $t('history.empty') }}</p>
        </div>
        <div v-for="g in groups" :key="g.group" class="cc-grp" @click="pickGroup(g)">
          <div class="cc-grp-name">{{ g.source || g.group }}</div>
          <div class="cc-grp-count">{{ g.versions.length }} {{ $t('history.versions') }}</div>
        </div>
        <div v-if="selectedGroup && versions.length" class="cc-grp-detail">
          <div class="cc-history-src">{{ $t('history.of') }} {{ selectedGroup }}</div>
          <div v-for="v in versions" :key="v.ts" class="cc-ver">
            <div class="cc-ver-head">
              <span class="cc-ver-label">{{ v.label }}</span>
              <span v-if="v.immutable" class="cc-ver-lock">🔒</span>
              <span class="cc-ver-ts">{{ v.ts }}</span>
            </div>
            <div class="cc-ver-actions">
              <el-button v-if="v.file !== '-'" size="small" text @click="preview(v)">
                {{ $t('history.preview') }}
              </el-button>
              <el-button v-if="v.file !== '-'" size="small" text type="primary" @click="restore(v)">
                {{ $t('history.restore') }}
              </el-button>
            </div>
          </div>
        </div>
      </template>
    </div>

    <el-dialog v-model="showPreview" :title="previewTitle" width="60%" class="cc-ver-preview">
      <pre class="cc-ver-code">{{ previewText }}</pre>
    </el-dialog>
  </div>
</template>

<style scoped>
.cc-history {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}
.cc-panel-head {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 6px 10px;
  border-bottom: 1px solid var(--el-border-color-light);
  flex: none;
}
.cc-panel-title {
  font-weight: 500;
  font-size: 13px;
  margin-right: auto;
}
.cc-history-tabs {
  display: flex;
  gap: 4px;
  padding: 4px 8px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  flex: none;
}
.cc-history-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 4px 0;
}
.cc-history-empty {
  padding: 24px 12px;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.cc-history-mark {
  font-size: 22px;
  margin-bottom: 6px;
}
.cc-history-sub {
  font-size: 11px;
  opacity: 0.75;
}
.cc-history-src {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  padding: 4px 10px;
  word-break: break-all;
  font-family: var(--el-font-family-monospace, monospace);
}
.cc-history-hint {
  font-size: 11px;
  color: var(--el-color-warning);
  padding: 2px 10px 6px;
}
.cc-history-wipe {
  margin: 6px 10px;
  color: var(--el-color-danger);
}
.cc-grp {
  padding: 5px 10px;
  cursor: pointer;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.cc-grp:hover {
  background: var(--el-fill-color-light);
}
.cc-grp-name {
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cc-grp-count {
  font-size: 10px;
  color: var(--el-text-color-secondary);
}
.cc-grp-detail {
  border-top: 1px solid var(--el-border-color);
  margin-top: 4px;
}
.cc-ver {
  padding: 5px 10px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.cc-ver-head {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.cc-ver-label {
  font-size: 12px;
  font-weight: 500;
}
.cc-ver-lock {
  font-size: 10px;
  color: var(--el-color-success);
}
.cc-ver-ts {
  font-size: 10px;
  color: var(--el-text-color-secondary);
  margin-left: auto;
  font-family: var(--el-font-family-monospace, monospace);
}
.cc-ver-meta {
  display: flex;
  gap: 8px;
  font-size: 10px;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
}
.cc-ver-actions {
  display: flex;
  gap: 2px;
  margin-top: 2px;
}
.cc-ver-actions .el-button {
  padding: 2px 4px;
  height: auto;
  font-size: 11px;
}
.cc-ver-code {
  max-height: 60vh;
  overflow: auto;
  font-size: 12px;
  font-family: var(--el-font-family-monospace, monospace);
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
