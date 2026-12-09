<script setup lang="ts">
/**
 * SearchPanel.vue —— Claude 大小姐反编译工坊 · 全文搜索面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代 Swing 侧 SearchPanel.java。
 * 支持正则 / 忽略大小写 / 模糊关键字 / 模糊文件名 / 按类型过滤。
 */
import { nextTick, ref } from 'vue'
import { useAppStore } from '@/stores/app'
import { api, type SearchHit } from '@/api/client'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'

const emit = defineEmits<{ close: [] }>()
const store = useAppStore()

const keyword = ref('')
const ignoreCase = ref(true)
const regex = ref(false)
const fuzzy = ref(false)
const typeFilter = ref(0)
const hits = ref<SearchHit[]>([])
const running = ref(false)

const TYPES = [
  { v: 0, t: '全部' },
  { v: 1, t: '类声明' },
  { v: 2, t: '方法' },
  { v: 3, t: '字段' },
  { v: 4, t: '字符串' },
  { v: 5, t: '注释' },
]

async function doSearch() {
  if (!keyword.value.trim()) return
  running.value = true
  try {
    const r = await api.search(keyword.value, {
      ignoreCase: ignoreCase.value,
      regex: regex.value,
      type: typeFilter.value,
      fuzzy: fuzzy.value,
    })
    hits.value = r.hits || []
    toast.success(`命中 ${r.count} 处`)
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    running.value = false
  }
}

async function openHit(h: SearchHit) {
  try {
    await store.openFile(h.rel)
    await nextTick()
    window.dispatchEvent(new CustomEvent('cc-goto-line', { detail: { line: h.line } }))
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}
</script>

<template>
  <div class="cc-search">
    <div class="cc-search-head">
      <el-input v-model="keyword" size="small" placeholder="全文搜索…" @keyup.enter="doSearch">
        <template #append>
          <el-button :loading="running" @click="doSearch">搜索</el-button>
        </template>
      </el-input>
      <el-select v-model="typeFilter" size="small" class="cc-search-type">
        <el-option v-for="t in TYPES" :key="t.v" :label="t.t" :value="t.v" />
      </el-select>
      <el-button size="small" text @click="emit('close')">收起</el-button>
    </div>
    <div class="cc-search-opts">
      <el-checkbox v-model="ignoreCase" size="small">忽略大小写</el-checkbox>
      <el-checkbox v-model="regex" size="small">正则</el-checkbox>
      <el-checkbox v-model="fuzzy" size="small">模糊</el-checkbox>
    </div>
    <div class="cc-search-list">
      <el-empty v-if="!hits.length" description="没有结果" :image-size="50" />
      <div v-for="(h, i) in hits" :key="i" class="cc-search-row" @click="openHit(h)">
        <span class="cc-search-rel">{{ h.rel }}</span>
        <span class="cc-search-line">{{ h.line }}</span>
        <span class="cc-search-text">{{ h.text?.trim() }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.cc-search {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.cc-search-head {
  display: flex;
  gap: 4px;
  padding: 8px;
  flex: none;
}

.cc-search-type {
  width: 92px;
  flex: none;
}

.cc-search-opts {
  display: flex;
  gap: 10px;
  padding: 0 8px 6px;
  flex: none;
}

.cc-search-list {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.cc-search-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 3px 8px;
  font-size: 12px;
  cursor: pointer;
  font-family: var(--el-font-family-monospace, monospace);
}

.cc-search-row:hover {
  background: var(--el-fill-color-light);
}

.cc-search-rel {
  color: var(--el-color-primary);
  flex: none;
  max-width: 40%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cc-search-line {
  color: var(--el-text-color-secondary);
  flex: none;
}

.cc-search-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
