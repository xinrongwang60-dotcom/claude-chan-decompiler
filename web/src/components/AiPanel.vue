<script setup lang="ts">
/**
 * AiPanel.vue —— Claude 大小姐反编译工坊 · AI 助手面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代 Swing 侧 AiChatPanel.java。
 * 用户 v3.8.0 反馈"AI 助手打开后对话区像被锁了"—— 根因是 Swing 分隔条
 * 高度算错导致输入区被压成 0。这里用 flex 布局，输入区固定高度，不再有该问题。
 *
 * 【默认关闭】
 * 面板默认不显示（store.aiVisible 默认 false），与 v3.8.0 Swing 侧策略一致。
 *
 * 【v3.8.0 真实接入】
 * 走后端 SSE 流式接口 /api/ai/chat（stream=true）：
 *   open  → 通道就绪
 *   tool  → 工具调用与输出（折叠展示）
 *   done  → 最终回复
 *   error → 失败原因
 * 若后端不支持流式，自动降级为普通 JSON 请求。
 */
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useAppStore } from '@/stores/app'
import { api, getToken } from '@/api/client'
import { ElMessage } from 'element-plus'

const store = useAppStore()
const { t } = useI18n()

interface Msg {
  role: 'user' | 'assistant' | 'system'
  content: string
}

const msgs = ref<Msg[]>([])
const input = ref('')
const sending = ref(false)
const tools = ref<string[]>([])
const bodyRef = ref<HTMLElement | null>(null)

/** 权限档：仅本工具 / 完全访问。 */
const scope = ref<'tool' | 'full'>('tool')

/** AI 未配置提示（无 API Key 时显示引导）。 */
const noKey = ref(false)
const aiCfg = ref<{ baseUrl: string; model: string; proto: string; scope: string; hasKey: boolean } | null>(null)

const canSend = computed(() => !!input.value.trim() && !sending.value)

async function scrollDown() {
  await nextTick()
  if (bodyRef.value) bodyRef.value.scrollTop = bodyRef.value.scrollHeight
}

watch(() => msgs.value.length, scrollDown)

/** 把当前对话转成后端要的 history 格式。 */
function historyPayload() {
  return msgs.value
    .filter((m) => m.role === 'user' || m.role === 'assistant')
    .map((m) => ({ role: m.role, content: m.content }))
}

/** SSE 优先，失败降级普通 JSON。 */
async function send() {
  const text = input.value.trim()
  if (!text) return
  msgs.value.push({ role: 'user', content: text })
  input.value = ''
  sending.value = true
  const history = historyPayload()

  try {
    const done = await sendStream(text, history)
    if (!done) await sendPlain(text, history)
  } catch (e: any) {
    msgs.value.push({ role: 'system', content: t('ai.callFailed') + (e?.message || e) })
  } finally {
    sending.value = false
  }
}

/** SSE 流式请求。返回 true 表示已拿到结果，false 表示应降级。 */
async function sendStream(text: string, history: { role: string; content: string }[]) {
  let res: Response
  try {
    res = await fetch('/api/ai/chat', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-CC-Token': getToken(),
      },
      body: JSON.stringify({ message: text, scope: scope.value, history, stream: true }),
    })
  } catch {
    return false
  }
  if (!res.ok || !res.body) return false

  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buf = ''
  let got = false
  let reply = ''

  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    buf += decoder.decode(value, { stream: true })
    const frames = buf.split('\n\n')
    buf = frames.pop() ?? ''
    for (const frame of frames) {
      const ev = parseFrame(frame)
      if (!ev) continue
      if (ev.event === 'open') got = true
      else if (ev.event === 'tool') {
        const d = safeJson(ev.data)
        if (d?.output) {
          msgs.value.push({
            role: 'system',
            content: `🔧 ${d.name}\n${String(d.output).slice(0, 800)}`,
          })
        }
      } else if (ev.event === 'done') {
        const d = safeJson(ev.data)
        reply = String(d?.reply ?? '')
        got = true
      } else if (ev.event === 'error') {
        const d = safeJson(ev.data)
        msgs.value.push({ role: 'system', content: '错误：' + String(d?.error ?? '未知错误') })
        got = true
      }
    }
  }

  if (got) {
    if (reply) msgs.value.push({ role: 'assistant', content: reply })
    return true
  }
  return false
}

/** 普通 JSON 请求（降级路径）。 */
async function sendPlain(text: string, history: { role: string; content: string }[]) {
  const r = await api.aiChat(text, scope.value, history)
  for (const t of r.tools || []) {
    msgs.value.push({ role: 'system', content: `🔧 ${t.name}\n${String(t.output).slice(0, 800)}` })
  }
  msgs.value.push({ role: 'assistant', content: r.reply || '（后端未返回内容）' })
}

/** 解析一个 SSE 帧。 */
function parseFrame(frame: string): { event: string; data: string } | null {
  let event = 'message'
  const dataLines: string[] = []
  for (const line of frame.split('\n')) {
    if (line.startsWith('event:')) event = line.slice(6).trim()
    else if (line.startsWith('data:')) dataLines.push(line.slice(5).trimStart())
  }
  if (!dataLines.length) return null
  return { event, data: dataLines.join('\n') }
}

function safeJson(s: string): any {
  try {
    return JSON.parse(s)
  } catch {
    return null
  }
}

async function loadTools() {
  try {
    const r = await api.aiTools()
    tools.value = r.tools || []
  } catch {
    tools.value = []
  }
}

async function loadAiConfig() {
  try {
    const r = await api.aiConfig()
    aiCfg.value = r
    noKey.value = !r.hasKey
    if (r.scope === 'full' || r.scope === 'tool') scope.value = r.scope
  } catch {
    aiCfg.value = null
  }
}

/** 停止生成（中断 SSE）。 */
const abortRef = ref<AbortController | null>(null)

function stop() {
  abortRef.value?.abort()
  abortRef.value = null
  sending.value = false
}

onMounted(async () => {
  // v3.8.0 wxr：等 store.ready（令牌已拿到）再拉配置，否则会 403
  if (!store.ready) {
    await new Promise<void>((resolve) => {
      const t = setInterval(() => {
        if (store.ready) {
          clearInterval(t)
          resolve()
        }
      }, 120)
      setTimeout(() => {
        clearInterval(t)
        resolve()
      }, 8000)
    })
  }
  await loadTools()
  await loadAiConfig()
})
</script>

<template>
  <div class="cc-ai">
    <header class="cc-ai-head">
      <span class="cc-ai-mark">✦</span>
      <span class="cc-ai-title">{{ $t('ai.title') }}</span>
      <span class="cc-ai-tools">{{ tools.length }} {{ $t('ai.tools') }}</span>
      <el-button size="small" text @click="store.toggleAi()">{{ $t('ai.collapse') }}</el-button>
    </header>

    <div v-if="noKey" class="cc-ai-nokey">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        :title="$t('ai.noKey')"
        :description="$t('ai.noKeyDesc')"
      />
    </div>

    <div ref="bodyRef" class="cc-ai-body">
      <div v-if="!msgs.length" class="cc-ai-empty">
        <div class="cc-ai-empty-mark">☕</div>
        <p>{{ $t('ai.empty') }}</p>
        <p class="cc-ai-empty-sub">{{ $t('ai.emptySub') }}</p>
      </div>
      <div v-for="(m, i) in msgs" :key="i" class="cc-ai-msg" :class="'cc-ai-msg-' + m.role">
        <div class="cc-ai-msg-role">{{ m.role === 'user' ? $t('ai.you') : m.role === 'assistant' ? $t('ai.assistant') : $t('ai.system') }}</div>
        <div class="cc-ai-msg-text">{{ m.content }}</div>
      </div>
    </div>

    <footer class="cc-ai-foot">
      <div class="cc-ai-scope">
        <el-radio-group v-model="scope" size="small">
          <el-radio-button value="tool">{{ $t('ai.scopeTool') }}</el-radio-button>
          <el-radio-button value="full">{{ $t('ai.scopeFull') }}</el-radio-button>
        </el-radio-group>
        <el-button v-if="sending" size="small" type="danger" plain @click="stop">{{ $t('ai.stop') }}</el-button>
      </div>
      <div class="cc-ai-input-row">
        <el-input
          v-model="input"
          type="textarea"
          :rows="3"
          resize="none"
          :placeholder="$t('ai.placeholder')"
          @keydown.ctrl.enter.prevent="send"
        />
        <el-button type="primary" :disabled="!canSend" :loading="sending" @click="send">
          {{ $t('ai.send') }}
        </el-button>
      </div>
    </footer>
  </div>
</template>

<style scoped>
.cc-ai {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.cc-ai-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-bottom: 1px solid var(--el-border-color-light);
  flex: none;
}

.cc-ai-mark {
  color: var(--el-color-primary);
}

.cc-ai-title {
  font-weight: 500;
}

.cc-ai-tools {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-left: auto;
}

.cc-ai-nokey {
  flex: none;
  padding: 8px 10px 0;
}

.cc-ai-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 10px;
}

.cc-ai-empty {
  text-align: center;
  padding: 40px 12px;
  color: var(--el-text-color-secondary);
}

.cc-ai-empty-mark {
  font-size: 26px;
  margin-bottom: 8px;
}

.cc-ai-empty-sub {
  font-size: 12px;
}

.cc-ai-msg {
  margin-bottom: 12px;
}

.cc-ai-msg-role {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  margin-bottom: 3px;
}

.cc-ai-msg-text {
  padding: 8px 10px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
}

.cc-ai-msg-user .cc-ai-msg-text {
  background: var(--el-color-primary-light-9);
}

.cc-ai-msg-system .cc-ai-msg-text {
  background: var(--el-color-warning-light-9);
  font-size: 12px;
  font-family: Consolas, Monaco, monospace;
  max-height: 220px;
  overflow: auto;
}

.cc-ai-foot {
  flex: none;
  border-top: 1px solid var(--el-border-color-light);
  padding: 8px;
}

.cc-ai-scope {
  margin-bottom: 6px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.cc-ai-input-row {
  display: flex;
  gap: 6px;
  align-items: flex-end;
}

.cc-ai-input-row :deep(.el-textarea) {
  flex: 1;
}
</style>
