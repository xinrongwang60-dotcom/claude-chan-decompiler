<script setup lang="ts">
/**
 * FindReplaceDialog.vue —— Claude 大小姐反编译工坊 · 查找/替换对话框
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代 Swing 侧 FindReplaceDialog.java（约 1400 行）。
 * 用户 v3.8.0 反馈"查找的组件和 UI 观感很差"，这里用 Element Plus 表单栅格
 * 重做：标签列对齐、输入框统一高度、选项区成行、按钮列统一尺寸。
 *
 * 【三种范围】
 *   当前文件 / 全部文件 / 工程全文 —— 对应 Swing 侧五个页签的核心能力
 */
import { computed, nextTick, ref, watch } from 'vue'
import { useAppStore } from '@/stores/app'
import { api } from '@/api/client'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'

const props = defineProps<{ modelValue: boolean; mode: 'find' | 'replace' }>()
const emit = defineEmits<{ 'update:modelValue': [boolean] }>()

const store = useAppStore()

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})

/** 范围：当前文件 / 全部文件 / 工程全文 */
const scope = ref<'current' | 'files' | 'project'>('current')
const query = ref('')
const replacement = ref('')
/** 匹配方式：普通 / 扩展 / 正则 */
const matchType = ref<'plain' | 'extended' | 'regex'>('plain')
const ignoreCase = ref(true)
const wholeWord = ref(false)
const wrapAround = ref(true)
const useRegex = computed(() => matchType.value === 'regex')

const hits = ref<{ rel: string; line: number; text: string }[]>([])
const running = ref(false)

watch(() => props.mode, (m) => {
  // 打开时预填选中文本
  const sel = window.getSelection?.()?.toString()?.trim()
  if (sel && sel.length < 200) query.value = sel
})

/** 在当前标签文本里查找。行号用增量扫描，避免每个命中都 slice+split 造成 O(n²)。 */
interface LocalHit {
  start: number
  end: number
  line: number
  lineStart: number
  lineEnd: number
}
function findInCurrent(): LocalHit[] {
  const text = store.activeTab?.text || ''
  const out: LocalHit[] = []
  if (!query.value) return out
  let flags = ignoreCase.value ? 'gi' : 'g'
  let re: RegExp
  try {
    const pat = useRegex.value ? query.value : escapeRe(query.value)
    re = new RegExp(wholeWord.value ? `\\b${pat}\\b` : pat, flags)
  } catch {
    return out
  }
  let m: RegExpExecArray | null
  let line = 1
  let lineStart = 0
  let scanned = 0 // 已经数过换行符的终点，保证整段文本只扫一遍
  while ((m = re.exec(text)) !== null) {
    if (m.index === re.lastIndex) re.lastIndex++
    for (let i = scanned; i < m.index; i++) {
      if (text.charCodeAt(i) === 10) { line++; lineStart = i + 1 }
    }
    scanned = m.index
    let lineEnd = text.indexOf('\n', m.index)
    if (lineEnd < 0) lineEnd = text.length
    out.push({ start: m.index, end: m.index + m[0].length, line, lineStart, lineEnd })
    if (out.length > 2000) break
  }
  return out
}

function escapeRe(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

async function doFind() {
  if (!query.value) return
  running.value = true
  try {
    if (scope.value === 'current') {
      const local = findInCurrent()
      const src = store.activeTab?.text || ''
      hits.value = local.map((x) => ({
        rel: store.activeTab?.rel || '',
        line: x.line,
        text: src.slice(x.lineStart, x.lineEnd),
      }))
      toast.success(`当前文件命中 ${local.length} 处`)
    } else {
      const r = await api.search(query.value, {
        ignoreCase: ignoreCase.value,
        regex: useRegex.value,
        type: scope.value === 'project' ? 0 : 0,
        fuzzy: false,
      })
      hits.value = r.hits || []
      toast.success(`命中 ${r.count} 处`)
    }
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    running.value = false
  }
}

async function doReplace() {
  const t = store.activeTab
  if (!t || !query.value) {
    toast.warning('没有可替换的文本标签页')
    return
  }
  const local = findInCurrent()
  if (!local.length) {
    toast.warning('未找到匹配')
    return
  }
  // 一次拼接完成替换：旧写法每命中一次都复制整段文本，2000 处命中 = 数 GB 内存拷贝
  const parts: string[] = []
  let cursor = 0
  for (const h of local) {
    parts.push(t.text.slice(cursor, h.start), replacement.value)
    cursor = h.end
  }
  parts.push(t.text.slice(cursor))
  store.updateText(t.key, parts.join(''))
  toast.success(`已替换 ${local.length} 处（记得 Ctrl+S 保存）`)
}

/** 点击命中列表跳转到对应行。 */
async function jumpTo(h: { rel: string; line: number }) {
  try {
    if (h.rel !== store.activeTab?.rel) await store.openFile(h.rel)
    await nextTick()
    // CodeEditor 监听这个事件跳行；以前只打开文件不定位，点命中列表等于没跳
    window.dispatchEvent(new CustomEvent('cc-goto-line', { detail: { line: h.line } }))
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}
</script>

<template>
  <!--
    wxr 2026-12-05：用户反馈「查找状态后面居然是黑的，周围一片暗，应该不影响后面编辑」。
    改为非模态浮窗：modal=false 去掉黑色遮罩，trap-focus=false 不抢键盘焦点，
    draggable 可拖动，top=4vh 贴在顶部，背后代码照常可点可改。
  -->
  <el-dialog
    v-model="visible"
    :title="$t('find.title')"
    width="680px"
    :modal="false"
    :trap-focus="false"
    :lock-scroll="false"
    modal-class="cc-find-nomodal"
    class="cc-find-panel"
    draggable
    top="4vh"
    append-to-body
  >
    <el-form label-width="88px" label-position="left" class="cc-find-form">
      <el-form-item :label="$t('find.query')">
        <el-input v-model="query" placeholder="要查找的文本" clearable @keyup.enter="doFind" />
      </el-form-item>

      <el-form-item v-if="mode === 'replace'" :label="$t('find.replacement')">
        <el-input v-model="replacement" placeholder="替换后的文本" clearable />
      </el-form-item>

      <el-form-item :label="$t('find.scope')">
        <el-radio-group v-model="scope">
          <el-radio-button value="current">{{ $t('find.scopeCurrent') }}</el-radio-button>
          <el-radio-button value="files">{{ $t('find.scopeFiles') }}</el-radio-button>
          <el-radio-button value="project">{{ $t('find.scopeProject') }}</el-radio-button>
        </el-radio-group>
      </el-form-item>

      <el-form-item :label="$t('find.match')">
        <el-radio-group v-model="matchType">
          <el-radio-button value="plain">{{ $t('find.plain') }}</el-radio-button>
          <el-radio-button value="extended">{{ $t('find.extended') }}</el-radio-button>
          <el-radio-button value="regex">{{ $t('find.regex') }}</el-radio-button>
        </el-radio-group>
      </el-form-item>

      <el-form-item :label="$t('find.options')">
        <el-checkbox v-model="ignoreCase">{{ $t('find.ignoreCase') }}</el-checkbox>
        <el-checkbox v-model="wholeWord">{{ $t('find.wholeWord') }}</el-checkbox>
        <el-checkbox v-model="wrapAround">{{ $t('find.wrap') }}</el-checkbox>
      </el-form-item>
    </el-form>

    <div v-if="hits.length" class="cc-find-hits">
      <div class="cc-find-hits-title">{{ hits.length }} {{ $t('find.hits') }}</div>
      <el-scrollbar height="180px">
        <div
          v-for="(h, i) in hits"
          :key="i"
          class="cc-hit-row"
          @click="jumpTo(h)"
        >
          <span class="cc-hit-rel">{{ h.rel }}</span>
          <span class="cc-hit-line">{{ h.line }}</span>
          <span class="cc-hit-text">{{ h.text.trim() }}</span>
        </div>
      </el-scrollbar>
    </div>

    <template #footer>
      <el-button @click="visible = false">{{ $t('find.close') }}</el-button>
      <el-button type="primary" :loading="running" @click="doFind">{{ $t('find.findBtn') }}</el-button>
      <el-button v-if="mode === 'replace'" type="warning" :loading="running" @click="doReplace">
        {{ $t('find.replaceBtn') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
/* wxr 2026-12-05：非模态浮窗——背景不变暗、不拦截点击，背后代码可继续编辑。
   dialog 被 teleport 到 body，所以这些选择器要写成 :global。 */
:global(.cc-find-nomodal) {
  pointer-events: none !important;
  background: transparent !important;
}

:global(.cc-find-nomodal .el-overlay-dialog) {
  pointer-events: none !important;
}

:global(.cc-find-nomodal .el-dialog) {
  pointer-events: auto !important;
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.18);
}

.cc-find-form :deep(.el-form-item) {
  margin-bottom: 14px;
}

.cc-find-hits {
  border: 1px solid var(--el-border-color-light);
  border-radius: 6px;
  overflow: hidden;
}

.cc-find-hits-title {
  padding: 5px 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
}

.cc-hit-row {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 3px 10px;
  font-size: 12px;
  cursor: pointer;
  font-family: var(--el-font-family-monospace, monospace);
}

.cc-hit-row:hover {
  background: var(--el-fill-color-light);
}

.cc-hit-rel {
  color: var(--el-color-primary);
  flex: none;
}

.cc-hit-line {
  color: var(--el-text-color-secondary);
  flex: none;
  min-width: 40px;
}

.cc-hit-text {
  color: var(--el-text-color-regular);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
