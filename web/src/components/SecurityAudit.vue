<script setup lang="ts">
/**
 * SecurityAudit.vue —— 一键安全审计面板（v3.17.0）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-09
 *
 * 【它做什么】
 * 把后端 SecurityAudit 的结构化报告渲染成可读面板：评分环 + 严重度分布 +
 * 逐条证据（已脱敏）+ 修复建议 + 第三方依赖清单，并支持导出 Markdown / JSON。
 *
 * 【设计取舍】
 * - 报告是只读大对象，用 shallowRef 承载，避免 Vue 深度代理几千条证据。
 * - 面板状态用 defineModel 双向绑定，父组件只写 v-model，不传一堆回调。
 * - 严重度配色全部走 Element Plus 语义变量，亮暗主题自动跟随。
 */
import { computed, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { api, type AuditReport } from '@/api/client'

const { t } = useI18n()

/** 显隐（父组件 v-model） */
const visible = defineModel<boolean>({ default: false })
/** 审计目标：不传则审计当前工程 */
const props = defineProps<{ target?: { path?: string; rel?: string } }>()

const loading = ref(false)
const report = shallowRef<AuditReport | null>(null)
const error = ref('')
/** 当前严重度筛选（all / critical / high / medium / low / info） */
const sev = ref('all')
/** 已展开的规则 id */
const expanded = ref<string[]>([])

const SEVERITIES = computed(() => [
  { key: 'critical', label: t('audit.sevCritical'), color: 'var(--el-color-danger)' },
  { key: 'high', label: t('audit.sevHigh'), color: 'var(--el-color-danger-light-3)' },
  { key: 'medium', label: t('audit.sevMedium'), color: 'var(--el-color-warning)' },
  { key: 'low', label: t('audit.sevLow'), color: 'var(--el-color-info)' },
  { key: 'info', label: t('audit.sevInfo'), color: 'var(--el-text-color-secondary)' },
])

/** 评分环半径与周长（viewBox 120×120）。 */
const R = 52
const CIRC = 2 * Math.PI * R

const dash = computed(() => {
  const s = report.value?.score ?? 0
  return (CIRC * Math.max(0, Math.min(100, s))) / 100
})

/** 评分颜色：A/B 绿、C 黄、D/E 红。 */
const scoreColor = computed(() => {
  const g = report.value?.grade || 'A'
  if (g === 'A' || g === 'B') return 'var(--el-color-success)'
  if (g === 'C') return 'var(--el-color-warning)'
  return 'var(--el-color-danger)'
})

const total = computed(() => {
  const s = report.value?.summary || {}
  return SEVERITIES.value.reduce((n: number, x) => n + (s[x.key] || 0), 0)
})

const filtered = computed(() => {
  const fs = report.value?.findings || []
  return sev.value === 'all' ? fs : fs.filter((f) => f.severity === sev.value)
})

const topLibs = computed(() => (report.value?.libraries || []).slice(0, 12))

function sevCount(key: string): number {
  return report.value?.summary?.[key] || 0
}

function isOpen(rule: string): boolean {
  return expanded.value.includes(rule)
}

function toggle(rule: string) {
  const i = expanded.value.indexOf(rule)
  if (i >= 0) expanded.value.splice(i, 1)
  else expanded.value.push(rule)
}

async function run() {
  loading.value = true
  error.value = ''
  try {
    report.value = await api.auditRun(props.target)
    expanded.value = []
    sev.value = 'all'
    // 默认展开第一条最严重的问题，避免"打开是一片折叠"
    const first = report.value?.findings?.[0]
    if (first) expanded.value = [first.rule]
  } catch (e: any) {
    error.value = e?.message || String(e)
  } finally {
    loading.value = false
  }
}

/** 剪贴板：优先 Electron 主进程，再退浏览器 API。 */
async function copyText(text: string): Promise<boolean> {
  const w = window as any
  if (w.ccElectron?.copyText) {
    try {
      return !!(await w.ccElectron.copyText(text))
    } catch {
      return false
    }
  }
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch {
    return false
  }
}

async function copyMarkdown() {
  const md = report.value?.markdown || ''
  if (!md) return
  const ok = await copyText(md)
  ElMessage[ok ? 'success' : 'error'](ok ? t('audit.mdCopied') : t('audit.copyFail'))
}

/** 复制一段给 AI 的提示词 + 报告，方便粘到任意 Agent 里继续深挖。 */
async function copyAiPrompt() {
  const r = report.value
  if (!r) return
  const head =
    `你是 Java/Android 安全审计专家。下面是对「${r.target}」的静态审计报告` +
    `（评分 ${r.score}/100，等级 ${r.grade}）。请：\n` +
    '1) 判断哪些是真实风险、哪些是误报，并说明理由；\n' +
    '2) 按"可利用性 × 影响面"给出优先修复顺序；\n' +
    '3) 对高危项给出具体修复代码或配置示例。\n\n'
  const ok = await copyText(head + (r.markdown || ''))
  ElMessage[ok ? 'success' : 'error'](ok ? t('audit.promptCopied') : t('audit.copyFail'))
}

async function exportReport() {
  const r = report.value
  if (!r) return
  const w = window as any
  const md = r.markdown || ''
  const name = `audit-${r.target.replace(/\.[^.]+$/, '')}-${new Date().toISOString().slice(0, 10)}.md`
  if (w.ccElectron?.saveFile) {
    const dest = await w.ccElectron.saveFile(name)
    if (!dest) return
    try {
      await api.auditSave(dest, md)
      ElMessage.success(t('audit.exported', { path: dest }))
    } catch (e: any) {
      ElMessage.error(t('audit.exportFail', { msg: e?.message || String(e) }))
    }
    return
  }
  // 浏览器环境退化为下载
  const blob = new Blob([md], { type: 'text/markdown;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = name
  a.click()
  URL.revokeObjectURL(a.href)
}

// 打开即扫描；换目标也重扫
watch(visible, (v) => {
  if (v) void run()
})
watch(
  () => props.target,
  () => {
    if (visible.value) void run()
  },
)
</script>

<template>
  <el-dialog
    v-model="visible"
    class="cc-audit"
    width="920px"
    top="5vh"
    :close-on-click-modal="!loading"
    destroy-on-close
  >
    <template #header>
      <div class="cc-audit-head">
        <span class="cc-audit-title">{{ t('audit.title') }}</span>
        <span v-if="report" class="cc-audit-target" :title="report.path || report.target">{{ report.target }}</span>
        <el-tag v-if="report" size="small" effect="plain" type="info">
          {{
            t('audit.stats', {
              classes: report.stats.classes,
              strings: report.stats.strings,
              ms: report.elapsedMs ?? report.durationMs,
            })
          }}
        </el-tag>
      </div>
    </template>

    <div v-if="loading" class="cc-audit-loading">
      <el-icon class="cc-spin"><refresh /></el-icon>
      <span>{{ t('audit.scanning') }}</span>
    </div>

    <el-alert v-else-if="error" type="error" :closable="false" show-icon :title="t('audit.failed', { msg: error })" />

    <div v-else-if="report" class="cc-audit-body">
      <!-- 评分与分布 -->
      <section class="cc-audit-summary">
        <div class="cc-gauge-wrap">
          <svg class="cc-gauge" viewBox="0 0 120 120" role="img" :aria-label="t('audit.scoreLabel')">
            <circle class="cc-gauge-track" cx="60" cy="60" :r="R" />
            <circle
              class="cc-gauge-bar"
              cx="60"
              cy="60"
              :r="R"
              :stroke="scoreColor"
              :stroke-dasharray="`${dash} ${CIRC}`"
            />
          </svg>
          <div class="cc-gauge-text">
            <b :style="{ color: scoreColor }">{{ report.score }}</b>
            <span>{{ t('audit.grade', { g: report.grade }) }}</span>
          </div>
        </div>
        <div class="cc-sev-grid">
          <button
            v-for="s in SEVERITIES"
            :key="s.key"
            class="cc-sev-card"
            :class="{ active: sev === s.key, zero: !sevCount(s.key) }"
            :style="{ '--sev': s.color }"
            @click="sev = sev === s.key ? 'all' : s.key"
          >
            <b>{{ sevCount(s.key) }}</b>
            <span>{{ s.label }}</span>
          </button>
        </div>
      </section>

      <div class="cc-audit-bar">
        <span class="cc-audit-hint">
          {{ total === 0 ? t('audit.none') : t('audit.hits', { n: total }) }}
        </span>
        <el-button v-if="sev !== 'all'" size="small" text type="primary" @click="sev = 'all'">
          {{ t('audit.showAll') }}
        </el-button>
      </div>

      <!-- 发现明细 -->
      <section v-if="filtered.length" class="cc-findings">
        <article v-for="f in filtered" :key="f.rule" class="cc-finding" :class="'sev-' + f.severity">
          <header class="cc-f-head" @click="toggle(f.rule)">
            <i class="cc-f-dot" />
            <span class="cc-f-title">{{ f.title }}</span>
            <span class="cc-f-count">×{{ f.count }}</span>
            <code class="cc-f-rule">{{ f.rule }}</code>
            <el-icon class="cc-f-arrow" :class="{ open: isOpen(f.rule) }"><arrow-right /></el-icon>
          </header>
          <div v-show="isOpen(f.rule)" class="cc-f-body">
            <p class="cc-f-detail">{{ f.detail }}</p>
            <div v-if="f.evidence.length" class="cc-f-ev">
              <div v-for="(e, i) in f.evidence" :key="i" class="cc-ev-row">
                <span class="cc-ev-cls" :title="e.cls">{{ e.cls }}</span>
                <code class="cc-ev-snip">{{ e.snippet }}</code>
              </div>
              <div v-if="f.count > f.evidence.length" class="cc-ev-more">
                {{ t('audit.moreHits', { n: f.count - f.evidence.length }) }}
              </div>
            </div>
            <div class="cc-f-fix">
              <span class="cc-fix-tag">{{ t('audit.fix') }}</span>
              {{ f.remediation }}
            </div>
          </div>
        </article>
      </section>

      <el-empty v-else-if="!filtered.length && total === 0" :description="t('audit.cleanTitle')" :image-size="72" />
      <el-empty v-else :description="t('audit.emptySev')" :image-size="60" />

      <!-- 依赖清单 -->
      <section v-if="topLibs.length" class="cc-libs">
        <div class="cc-libs-title">{{ t('audit.libs', { n: report.libraries.length }) }}</div>
        <div class="cc-libs-wrap">
          <el-tag v-for="l in topLibs" :key="l.prefix" size="small" effect="plain" class="cc-lib-tag">
            {{ l.name }}
            <span class="cc-lib-n">{{ l.classes }}</span>
          </el-tag>
        </div>
      </section>

      <el-alert
        v-if="report.warnings?.length"
        type="warning"
        :closable="false"
        show-icon
        class="cc-audit-warn"
        :title="report.warnings.join('；')"
      />
    </div>

    <template #footer>
      <div class="cc-audit-foot">
        <span class="cc-audit-note">{{ t('audit.note') }}</span>
        <div class="cc-audit-actions">
          <el-button size="small" :disabled="loading" @click="run">
            <el-icon><refresh /></el-icon>
            {{ t('audit.rescan') }}
          </el-button>
          <el-button size="small" :disabled="!report" @click="copyAiPrompt">
            <el-icon><magic-stick /></el-icon>
            {{ t('audit.copyPrompt') }}
          </el-button>
          <el-button size="small" :disabled="!report" @click="copyMarkdown">
            <el-icon><document-copy /></el-icon>
            {{ t('audit.copyMd') }}
          </el-button>
          <el-button size="small" type="primary" :disabled="!report" @click="exportReport">
            <el-icon><download /></el-icon>
            {{ t('audit.export') }}
          </el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.cc-audit-head {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.cc-audit-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--el-text-color-primary);
}
.cc-audit-target {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.cc-audit-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 64px 0;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.cc-spin {
  font-size: 20px;
  animation: cc-rotate 1s linear infinite;
  color: var(--el-color-primary);
}
@keyframes cc-rotate {
  to {
    transform: rotate(360deg);
  }
}

.cc-audit-body {
  max-height: 66vh;
  overflow: auto;
  padding-right: 4px;
}

/* ---------- 评分 ---------- */
.cc-audit-summary {
  display: flex;
  gap: 18px;
  align-items: center;
  padding: 14px 16px;
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
  border: 1px solid var(--el-border-color-lighter);
}
.cc-gauge-wrap {
  position: relative;
  width: 116px;
  height: 116px;
  flex: none;
}
.cc-gauge {
  width: 116px;
  height: 116px;
  transform: rotate(-90deg);
}
.cc-gauge-track {
  fill: none;
  stroke: var(--el-border-color-lighter);
  stroke-width: 9;
}
.cc-gauge-bar {
  fill: none;
  stroke-width: 9;
  stroke-linecap: round;
  transition:
    stroke-dasharray 0.6s cubic-bezier(0.22, 0.61, 0.36, 1),
    stroke 0.3s;
}
.cc-gauge-text {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
}
.cc-gauge-text b {
  font-size: 30px;
  line-height: 1;
  font-variant-numeric: tabular-nums;
}
.cc-gauge-text span {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

.cc-sev-grid {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 8px;
}
.cc-sev-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  padding: 10px 4px;
  border-radius: 8px;
  border: 1px solid var(--el-border-color-lighter);
  background: var(--el-bg-color);
  cursor: pointer;
  transition:
    transform 0.15s,
    box-shadow 0.15s,
    border-color 0.15s;
}
.cc-sev-card b {
  font-size: 20px;
  line-height: 1;
  color: var(--sev);
  font-variant-numeric: tabular-nums;
}
.cc-sev-card span {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}
.cc-sev-card:hover {
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
}
.cc-sev-card.active {
  border-color: var(--sev);
  box-shadow: 0 0 0 1px var(--sev) inset;
  background: var(--el-fill-color-light);
}
.cc-sev-card.zero {
  opacity: 0.55;
}

.cc-audit-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 2px 6px;
}
.cc-audit-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/* ---------- 发现明细 ---------- */
.cc-findings {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.cc-finding {
  border: 1px solid var(--el-border-color-lighter);
  border-left: 3px solid var(--el-color-info);
  border-radius: 8px;
  background: var(--el-bg-color);
  overflow: hidden;
  transition:
    border-color 0.15s,
    box-shadow 0.15s;
}
.cc-finding:hover {
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.06);
}
.cc-finding.sev-critical {
  border-left-color: var(--el-color-danger);
}
.cc-finding.sev-high {
  border-left-color: var(--el-color-danger-light-3);
}
.cc-finding.sev-medium {
  border-left-color: var(--el-color-warning);
}
.cc-finding.sev-low {
  border-left-color: var(--el-color-info);
}

.cc-f-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  cursor: pointer;
  user-select: none;
}
.cc-f-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex: none;
  background: var(--el-color-info);
}
.sev-critical .cc-f-dot {
  background: var(--el-color-danger);
  box-shadow: 0 0 0 3px var(--el-color-danger-light-9);
}
.sev-high .cc-f-dot {
  background: var(--el-color-danger-light-3);
}
.sev-medium .cc-f-dot {
  background: var(--el-color-warning);
}
.cc-f-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.cc-f-count {
  font-size: 11px;
  padding: 0 6px;
  border-radius: 9px;
  background: var(--el-fill-color);
  color: var(--el-text-color-regular);
  font-variant-numeric: tabular-nums;
}
.cc-f-rule {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 10px;
  color: var(--el-text-color-placeholder);
  font-family: var(--cc-mono, ui-monospace, SFMono-Regular, Consolas, monospace);
}
.cc-f-arrow {
  flex: none;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  transition: transform 0.2s;
}
.cc-f-arrow.open {
  transform: rotate(90deg);
}

.cc-f-body {
  padding: 0 12px 12px 27px;
  animation: cc-fade 0.18s ease-out;
}
@keyframes cc-fade {
  from {
    opacity: 0;
    transform: translateY(-3px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
.cc-f-detail {
  margin: 0 0 8px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
}
.cc-f-ev {
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
  padding: 8px 10px;
  margin-bottom: 8px;
}
.cc-ev-row {
  display: flex;
  gap: 8px;
  align-items: baseline;
  padding: 2px 0;
  font-size: 11.5px;
  min-width: 0;
}
.cc-ev-cls {
  flex: none;
  max-width: 42%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-color-primary);
  font-family: var(--cc-mono, ui-monospace, SFMono-Regular, Consolas, monospace);
}
.cc-ev-snip {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-regular);
  font-family: var(--cc-mono, ui-monospace, SFMono-Regular, Consolas, monospace);
}
.cc-ev-more {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  padding-top: 4px;
}

.cc-f-fix {
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
  padding: 8px 10px;
  border-radius: 6px;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-8);
}
.cc-fix-tag {
  display: inline-block;
  margin-right: 6px;
  padding: 0 5px;
  border-radius: 3px;
  font-size: 10px;
  color: #fff;
  background: var(--el-color-primary);
  vertical-align: 1px;
}

/* ---------- 依赖 ---------- */
.cc-libs {
  margin-top: 14px;
}
.cc-libs-title {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 6px;
}
.cc-libs-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.cc-lib-tag {
  font-size: 11px;
}
.cc-lib-n {
  color: var(--el-text-color-secondary);
  margin-left: 2px;
}
.cc-audit-warn {
  margin-top: 12px;
}

/* ---------- 底部 ---------- */
.cc-audit-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.cc-audit-note {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  text-align: left;
}
.cc-audit-actions {
  display: flex;
  gap: 6px;
  flex: none;
}
</style>
