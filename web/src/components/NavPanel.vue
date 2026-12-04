<script setup lang="ts">
/**
 * NavPanel.vue —— Claude 大小姐反编译工坊 · 代码导航面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代 Swing 侧 NavDialog.java。
 * 对应后端 core/NavIndex：方法定义查找 / 调用者 / 继承层级。
 */
import { ref } from 'vue'
import { useAppStore } from '@/stores/app'
import { api, type NavTarget } from '@/api/client'
import { ElMessage } from 'element-plus'

const emit = defineEmits<{ close: [] }>()
const store = useAppStore()

const symbol = ref('')
const kind = ref<'methods' | 'classes'>('methods')
const targets = ref<NavTarget[]>([])
const running = ref(false)

async function lookup() {
  const s = symbol.value.trim()
  if (!s) return
  running.value = true
  try {
    const r = kind.value === 'methods'
      ? await api.navMethods(s)
      : await api.navClasses(s)
    targets.value = r.targets || []
    if (!targets.value.length) ElMessage.info('没有找到导航结果')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    running.value = false
  }
}

async function jump(t: NavTarget) {
  try {
    await store.openFile(t.javaRel)
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}
</script>

<template>
  <div class="cc-nav">
    <div class="cc-nav-head">
      <el-input v-model="symbol" size="small" placeholder="符号名…" @keyup.enter="lookup" />
      <el-select v-model="kind" size="small" class="cc-nav-kind">
        <el-option label="方法" value="methods" />
        <el-option label="类" value="classes" />
      </el-select>
      <el-button size="small" text @click="emit('close')">收起</el-button>
    </div>
    <div class="cc-nav-list">
      <el-empty v-if="!targets.length" description="输入符号名查找" :image-size="50" />
      <div v-for="(t, i) in targets" :key="i" class="cc-nav-row" @click="jump(t)">
        <span class="cc-nav-kind-tag">{{ t.kind }}</span>
        <span class="cc-nav-display">{{ t.display }}</span>
        <span class="cc-nav-rel">{{ t.javaRel }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.cc-nav {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.cc-nav-head {
  display: flex;
  gap: 4px;
  padding: 8px;
  flex: none;
}

.cc-nav-kind {
  width: 80px;
  flex: none;
}

.cc-nav-list {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.cc-nav-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 4px 8px;
  font-size: 12px;
  cursor: pointer;
}

.cc-nav-row:hover {
  background: var(--el-fill-color-light);
}

.cc-nav-kind-tag {
  flex: none;
  font-size: 10px;
  padding: 0 4px;
  border-radius: 3px;
  background: var(--el-fill-color);
  color: var(--el-text-color-secondary);
}

.cc-nav-display {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: var(--el-font-family-monospace, monospace);
}

.cc-nav-rel {
  flex: none;
  max-width: 45%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
</style>
