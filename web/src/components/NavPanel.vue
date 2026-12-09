<script setup lang="ts">
/**
 * NavPanel.vue —— Claude 大小姐反编译工坊 · 代码导航面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-06
 *
 * v3.8.0 重写：替代 Swing 侧 NavDialog.java。
 * wxr 2026-12-06：补齐后端已有但界面没接的能力——
 * 方法调用者（/api/nav/callers）、继承层级（/api/nav/hierarchy）、
 * 符号引用（/api/search/references）。
 */
import { nextTick, ref } from 'vue'
import { useAppStore } from '@/stores/app'
import { api, type NavTarget, type SearchHit } from '@/api/client'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'

const emit = defineEmits<{ close: [] }>()
const store = useAppStore()

const symbol = ref('')
const kind = ref<'methods' | 'classes' | 'refs'>('methods')
const targets = ref<NavTarget[]>([])
const hits = ref<SearchHit[]>([])
const running = ref(false)
const view = ref<'search' | 'callers' | 'hierarchy' | 'refs'>('search')
const viewTitle = ref('')

async function lookup() {
  const s = symbol.value.trim()
  if (!s) return
  running.value = true
  view.value = 'search'
  viewTitle.value = ''
  try {
    if (kind.value === 'refs') {
      const r = await api.references(s)
      hits.value = r.hits || []
      targets.value = []
      if (!hits.value.length) toast.info('没有找到引用')
    } else {
      const r = kind.value === 'methods' ? await api.navMethods(s) : await api.navClasses(s)
      targets.value = r.targets || []
      hits.value = []
      if (!targets.value.length) toast.info('没有找到导航结果')
    }
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    running.value = false
  }
}

async function jump(t: NavTarget) {
  try {
    await store.openFile(t.javaRel)
    await nextTick()
    // 导航到类/方法时尽量落到声明行，而不只是打开文件
    let line = 1
    try {
      const r = await api.navLine(t.javaRel, t.display)
      line = r.line || 1
    } catch { /* 行号定位失败就停在第 1 行，不影响打开 */ }
    window.dispatchEvent(new CustomEvent('cc-goto-line', { detail: { line } }))
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 查调用者（后端 /api/nav/callers）。 */
async function showCallers(t: NavTarget) {
  if (!t.internal) return
  running.value = true
  try {
    const r = await api.navCallers(t.internal, t.sig || '')
    targets.value = r.targets || []
    hits.value = []
    view.value = 'callers'
    viewTitle.value = '调用者：' + t.display
    if (!targets.value.length) toast.info('没有找到调用者')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    running.value = false
  }
}

/** 查继承层级（后端 /api/nav/hierarchy）。 */
async function showHierarchy(t: NavTarget) {
  if (!t.internal) return
  running.value = true
  try {
    const r = await api.navHierarchy(t.internal)
    targets.value = r.targets || []
    hits.value = []
    view.value = 'hierarchy'
    viewTitle.value = '继承层级：' + t.display
    if (!targets.value.length) toast.info('没有找到继承关系')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    running.value = false
  }
}

/** 查符号引用（后端 /api/search/references）。 */
async function showRefs(t: NavTarget) {
  const word = simpleWord(t)
  if (!word) return
  running.value = true
  try {
    const r = await api.references(word)
    hits.value = r.hits || []
    targets.value = []
    view.value = 'refs'
    viewTitle.value = '引用：' + word
    if (!hits.value.length) toast.info('没有找到引用')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    running.value = false
  }
}

/** 从显示名/内部名取一个可搜索的简单符号名。 */
function simpleWord(t: NavTarget): string {
  const d = (t.display || '').trim()
  const before = d.split('(')[0]
  const name = before.split(/[./]/).pop() || ''
  if (name) return name
  const parts = (t.internal || '').split('/')
  return parts[parts.length - 1] || ''
}

/** 引用结果跳转：打开文件后定位到行。 */
async function jumpHit(h: SearchHit) {
  try {
    await store.openFile(h.rel)
    setTimeout(() => {
      window.dispatchEvent(new CustomEvent('cc-goto-line', { detail: { line: h.line } }))
    }, 300)
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

function back() {
  view.value = 'search'
  viewTitle.value = ''
  lookup()
}
</script>

<template>
  <div class="cc-nav">
    <div class="cc-nav-head">
      <el-input v-model="symbol" size="small" placeholder="符号名…" @keyup.enter="lookup" />
      <el-select v-model="kind" size="small" class="cc-nav-kind">
        <el-option label="方法" value="methods" />
        <el-option label="类" value="classes" />
        <el-option label="引用" value="refs" />
      </el-select>
      <el-button size="small" text @click="emit('close')">收起</el-button>
    </div>

    <div v-if="view !== 'search'" class="cc-nav-sub">
      <el-button size="small" text @click="back">← 返回</el-button>
      <span class="cc-nav-subtitle">{{ viewTitle }}</span>
    </div>

    <div class="cc-nav-list">
      <el-empty
        v-if="!targets.length && !hits.length"
        description="输入符号名查找"
        :image-size="50"
      />

      <!-- 目标（方法/类/调用者/继承） -->
      <div v-for="(t, i) in targets" :key="'t' + i" class="cc-nav-row" @click="jump(t)">
        <span class="cc-nav-kind-tag">{{ t.kind }}</span>
        <span class="cc-nav-display">{{ t.display }}</span>
        <span class="cc-nav-rel">{{ t.javaRel }}</span>
        <span class="cc-nav-actions">
          <el-button v-if="t.sig" size="small" text type="primary" @click.stop="showCallers(t)">
            调用者
          </el-button>
          <el-button v-else size="small" text type="primary" @click.stop="showHierarchy(t)">
            继承
          </el-button>
          <el-button size="small" text type="primary" @click.stop="showRefs(t)">引用</el-button>
        </span>
      </div>

      <!-- 引用命中 -->
      <div v-for="(h, i) in hits" :key="'h' + i" class="cc-nav-row" @click="jumpHit(h)">
        <span class="cc-nav-kind-tag">{{ h.tag || 'ref' }}</span>
        <span class="cc-nav-display">{{ h.text }}</span>
        <span class="cc-nav-rel">{{ h.rel }}:{{ h.line }}</span>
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

.cc-nav-sub {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 8px 4px;
  flex: none;
}

.cc-nav-subtitle {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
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
  max-width: 40%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.cc-nav-actions {
  flex: none;
  display: flex;
  gap: 2px;
}

.cc-nav-actions :deep(.el-button) {
  padding: 0 2px;
  height: 18px;
  font-size: 11px;
}
</style>
