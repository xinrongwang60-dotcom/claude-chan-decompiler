<script setup lang="ts">
/**
 * HistoryPanel.vue —— Claude 大小姐反编译工坊 · 历史备份面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0：替代 Swing 侧左侧树形历史页（v3.9.5 引入的 HistoryStore）。
 * 列出本工程被编辑过的文件，可跳转到对应文件。
 */
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api/client'
import { useAppStore } from '@/stores/app'

const emit = defineEmits<{ (e: 'close'): void }>()
const store = useAppStore()

const items = ref<{ rel: string }[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const r = await api.editedFiles()
    items.value = r.edited || []
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    loading.value = false
  }
}

/** 点击条目打开该文件。 */
async function open(rel: string) {
  try {
    await store.openFile(rel)
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

onMounted(load)
</script>

<template>
  <div class="cc-history">
    <header class="cc-panel-head">
      <span class="cc-panel-title">{{ $t('history.title') }}</span>
      <el-button size="small" text @click="load">{{ $t('history.refresh') }}</el-button>
      <el-button size="small" text @click="emit('close')">{{ $t('ai.collapse') }}</el-button>
    </header>

    <div class="cc-history-body">
      <div v-if="loading" class="cc-history-empty">加载中…</div>
      <div v-else-if="!items.length" class="cc-history-empty">
        <div class="cc-history-mark">🗂</div>
        <p>{{ $t('history.empty') }}</p>
        <p class="cc-history-sub">{{ $t('history.emptySub') }}</p>
      </div>
      <div
        v-for="it in items"
        :key="it.rel"
        class="cc-history-item"
        @click="open(it.rel)"
      >
        <span class="cc-history-dot">●</span>
        <span class="cc-history-rel">{{ it.rel }}</span>
      </div>
    </div>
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

.cc-history-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  font-size: 12px;
  cursor: pointer;
}

.cc-history-item:hover {
  background: var(--el-fill-color-light);
}

.cc-history-dot {
  color: var(--el-color-warning);
  font-size: 8px;
  flex: none;
}

.cc-history-rel {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: var(--el-font-family-monospace, monospace);
}
</style>
