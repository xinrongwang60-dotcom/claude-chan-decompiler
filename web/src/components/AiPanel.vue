<script setup lang="ts">
/**
 * AiPanel.vue —— Claude 大小姐反编译工坊 · AI 助手面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.9.0）
 *
 * 【v3.9.0 体验加固】
 * - SSE 走后端注入的 apiUrl（Electron 下不再写死相对路径）；兼容 CRLF 数据帧和末帧无空行。
 * - 真正支持「停止生成」：AbortController 中断前端读取，同时 /api/ai/cancel 置后端取消标志。
 * - 增加 delta 事件渲染：回复先显示再落库；工具调用即时展示，不再等整轮全部跑完。
 * - 会话落盘到后端 chats 目录，可切换/新建/删除；历史只带最近 40 条，避免长聊请求体膨胀。
 * - 完全权限发送前强制确认，避免 system 提示词里"会确认"但实际直接执行写操作。
 */
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useAppStore } from '@/stores/app'
import { api, apiUrl, getToken } from '@/api/client'
import { ElMessage, ElMessageBox } from 'element-plus'

const store = useAppStore()
const { t, te } = useI18n()

/** 新增文案先在 zh/en 落地，其它语言回退中文，不让界面出现 ai.xxx 键名。 */
function label(key: string, fallback: string): string {
  return te(key) ? String(t(key)) : fallback
}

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
const fullConfirmed = ref(false)

/** AI 未配置提示（无 API Key 时显示引导）。 */
const noKey = ref(false)
const aiCfg = ref<{
  baseUrl: string
  model: string
  proto: string
  scope: string
  ctxLimit: number
  hasKey: boolean
} | null>(null)

/** 当前会话与会话列表。 */
const sessionId = ref('')
const sessions = ref<{ id: string; title: string }[]>([])

/** 流式过程中先显示这段，done 到达后再正式落进 msgs。 */
const streamText = ref('')
const abortRef = ref<AbortController | null>(null)

const canSend = computed(() => !!input.value.trim() && !sending.value)
const tokenEstimate = computed(() =>
  Math.ceil(msgs.value.reduce((n, m) => n + m.content.length, 0) / 2),
)
const modelHint = computed(() => {
  const c = aiCfg.value
  if (!c) return ''
  const proto = c.proto === 'anthropic' ? 'Claude' : 'OpenAI 兼容'
  return `${proto} · ${c.model || '默认模型'}`
})

async function scrollDown() {
  await nextTick()
  if (bodyRef.value) bodyRef.value.scrollTop = bodyRef.value.scrollHeight
}

watch(() => msgs.value.length, scrollDown)
watch(streamText, scrollDown)
watch(scope, (v) => { if (v === 'tool') fullConfirmed.value = false })

/** 发给模型的历史：去掉工具输出，只带最近 40 条，防止请求体无限膨胀。 */
function historyPayload() {
  return msgs.value
    .filter((m) => (m.role === 'user' || m.role === 'assistant') && !!m.content)
    .slice(-40)
    .map((m) => ({ role: m.role, content: m.content }))
}

/** 落盘用：保留工具输出，用户回看时能看到 AI 查了什么。 */
function allPayload() {
  return msgs.value.map((m) => ({ role: m.role, content: m.content }))
}

async function send() {
  const text = input.value.trim()
  if (!text || sending.value) return

  if (scope.value === 'full' && !fullConfirmed.value) {
    try {
      await ElMessageBox.confirm(
        label('ai.fullWarnDesc', '完全访问允许 AI 执行全量反编译、导出工程和热修补。确认本次对话开启？'),
        label('ai.fullWarn', '开启完全访问权限？'),
        { type: 'warning', confirmButtonText: label('ai.fullConfirm', '确认开启') },
      )
    } catch {
      return
    }
    fullConfirmed.value = true
  }

  msgs.value.push({ role: 'user', content: text })
  input.value = ''
  sending.value = true
  const history = historyPayload()
  if (!sessionId.value) {
    sessionId.value = `ai-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
  }
  const sid = sessionId.value
  const ctrl = new AbortController()
  abortRef.value = ctrl

  try {
    const done = await sendStream(text, history, sid, ctrl)
    if (!done) await sendPlain(text, history, sid, ctrl)
    await saveCurrentSession()
  } catch (e: any) {
    const msg = String(e?.message || e)
    if (!/已取消|abort/i.test(msg)) {
      msgs.value.push({ role: 'system', content: label('ai.callFailed', '调用失败：') + msg })
    }
  } finally {
    streamText.value = ''
    abortRef.value = null
    sending.value = false
  }
}

/** SSE 优先。返回 true 表示已拿到结果，false 表示应降级为普通 JSON。 */
async function sendStream(
  text: string,
  history: { role: string; content: string }[],
  sid: string,
  ctrl: AbortController,
): Promise<boolean> {
  let res: Response
  try {
    res = await fetch(apiUrl('/api/ai/chat'), {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-CC-Token': getToken(),
      },
      body: JSON.stringify({ message: text, scope: scope.value, history, stream: true, session: sid }),
      signal: ctrl.signal,
    })
  } catch (e: any) {
    if (ctrl.signal.aborted) throw new Error('已取消')
    return false
  }
  if (!res.ok || !res.body) return false

  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buf = ''
  let got = false
  let reply = ''

  const handleFrame = (raw: string) => {
    const ev = parseFrame(raw)
    if (!ev) return
    if (ev.event === 'open') {
      got = true
    } else if (ev.event === 'tool') {
      const d = safeJson(ev.data)
      if (d?.output) {
        msgs.value.push({
          role: 'system',
          content: `🔧 ${d.name || 'tool'}\n${String(d.output).slice(0, 800)}`,
        })
      }
    } else if (ev.event === 'delta') {
      const d = safeJson(ev.data)
      streamText.value = String(d?.text ?? '')
      got = true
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

  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    buf += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n').replace(/\r/g, '\n')
    const frames = buf.split('\n\n')
    buf = frames.pop() ?? ''
    for (const frame of frames) handleFrame(frame)
  }
  // 后端没补最后的空行时，最后这一帧也要处理，否则偶发丢 done。
  if (buf.trim()) handleFrame(buf)

  if (reply) {
    msgs.value.push({ role: 'assistant', content: reply })
  } else if (streamText.value) {
    msgs.value.push({ role: 'assistant', content: streamText.value })
  }
  return got
}

/** 普通 JSON 请求（SSE 不可用时的降级路径）。 */
async function sendPlain(
  text: string,
  history: { role: string; content: string }[],
  sid: string,
  ctrl: AbortController,
) {
  const r = await api.aiChat(text, scope.value, history, ctrl.signal, sid)
  for (const item of r.tools || []) {
    msgs.value.push({ role: 'system', content: `🔧 ${item.name}\n${String(item.output).slice(0, 800)}` })
  }
  msgs.value.push({ role: 'assistant', content: r.reply || '（后端未返回内容）' })
}

/** 解析一个 SSE 帧（兼容 data: 后有无空格两种写法）。 */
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

/** 停止生成：前端断流 + 通知后端置取消标志。 */
function stop() {
  abortRef.value?.abort()
  abortRef.value = null
  const sid = sessionId.value
  if (sid) api.aiCancel(sid).catch(() => {})
  streamText.value = ''
  sending.value = false
}

async function newChat() {
  if (sending.value) return
  msgs.value = []
  streamText.value = ''
  sessionId.value = ''
  fullConfirmed.value = false
}

async function retry() {
  if (sending.value) return
  const last = [...msgs.value].reverse().find((m) => m.role === 'user')
  if (!last) return
  const idx = msgs.value.lastIndexOf(last)
  msgs.value = msgs.value.slice(0, idx + 1)
  input.value = last.content
  await scrollDown()
  await send()
}

async function copyReply() {
  const last = [...msgs.value].reverse().find((m) => m.role === 'assistant' && !!m.content)
  if (!last) return
  try {
    await navigator.clipboard.writeText(last.content)
    ElMessage.success(label('ai.copied', '已复制回复'))
  } catch {
    ElMessage.warning(label('ai.copyFailed', '复制失败，请手动选中文本'))
  }
}

async function loadSessions() {
  try {
    const r = await api.aiSessions()
    sessions.value = r.sessions || []
  } catch {
    sessions.value = []
  }
}

async function loadSession(id: string) {
  if (!id || sending.value) return
  try {
    const r = await api.aiSession(id)
    if (!r.ok) {
      ElMessage.error(r.error || label('ai.sessionMissing', '会话不存在'))
      return
    }
    msgs.value = (r.messages || []).map((m) => ({
      role: m.role === 'user' || m.role === 'assistant' ? m.role : 'system',
      content: String(m.content || ''),
    } as Msg))
    sessionId.value = r.id
    streamText.value = ''
    await scrollDown()
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

async function saveCurrentSession() {
  if (!msgs.value.length) return
  try {
    const firstUser = msgs.value.find((m) => m.role === 'user')
    const title = (firstUser?.content || label('ai.newChat', '新会话')).slice(0, 24)
    const r = await api.aiSaveSession({ id: sessionId.value || undefined, title, messages: allPayload() })
    if (r.id) sessionId.value = r.id
    await loadSessions()
  } catch {
    // 自动保存失败不打断对话，下次发送再试
  }
}

async function deleteSession() {
  if (!sessionId.value || sending.value) return
  try {
    await ElMessageBox.confirm(
      label('ai.deleteSessionDesc', '删除后无法恢复，确认删除当前会话？'),
      label('ai.deleteSession', '删除会话'),
      { type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await api.aiDeleteSession(sessionId.value)
    ElMessage.success(label('ai.deleted', '已删除'))
    await loadSessions()
    await newChat()
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

function openSettings() {
  window.dispatchEvent(new CustomEvent('cc-open-settings', { detail: 'ai' }))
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

onMounted(async () => {
  if (!store.ready) {
    await new Promise<void>((resolve) => {
      const timer = setInterval(() => {
        if (store.ready) { clearInterval(timer); resolve() }
      }, 100)
      setTimeout(() => { clearInterval(timer); resolve() }, 5000)
    })
  }
  await Promise.all([loadTools(), loadAiConfig(), loadSessions()])
})
</script>

<template>
  <div class="cc-ai">
    <header class="cc-ai-head">
      <span class="cc-ai-mark">✦</span>
      <span class="cc-ai-title">{{ $t('ai.title') }}</span>
      <span class="cc-ai-tools">{{ tools.length }} {{ $t('ai.tools') }}</span>
      <el-button size="small" text :title="label('ai.copyReply', '复制回复')" @click="copyReply">⧉</el-button>
      <el-button size="small" text :title="label('ai.retry', '重试上一条')" @click="retry">↻</el-button>
      <el-button size="small" text :title="label('ai.newChat', '新会话')" @click="newChat">＋</el-button>
      <el-button size="small" text @click="store.toggleAi()">{{ $t('ai.collapse') }}</el-button>
    </header>

    <div class="cc-ai-bar">
      <el-select
        :model-value="sessionId"
        size="small"
        clearable
        :placeholder="label('ai.newChat', '新会话')"
        @change="loadSession"
      >
        <el-option v-for="s in sessions" :key="s.id" :label="s.title" :value="s.id" />
      </el-select>
      <el-button v-if="sessionId" size="small" text type="danger" @click="deleteSession">
        {{ label('ai.deleteSession', '删除') }}
      </el-button>
    </div>

    <div v-if="noKey" class="cc-ai-nokey">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        :title="$t('ai.noKey')"
        :description="$t('ai.noKeyDesc')"
      />
      <el-button size="small" text type="primary" @click="openSettings">
        {{ label('ai.openSettings', '去设置') }}
      </el-button>
    </div>

    <div ref="bodyRef" class="cc-ai-body">
      <div v-if="!msgs.length && !streamText" class="cc-ai-empty">
        <div class="cc-ai-empty-mark">☕</div>
        <p>{{ $t('ai.empty') }}</p>
        <p class="cc-ai-empty-sub">{{ $t('ai.emptySub') }}</p>
      </div>
      <div v-for="(m, i) in msgs" :key="i" class="cc-ai-msg" :class="'cc-ai-msg-' + m.role">
        <div class="cc-ai-msg-role">{{ m.role === 'user' ? $t('ai.you') : m.role === 'assistant' ? $t('ai.assistant') : $t('ai.system') }}</div>
        <div class="cc-ai-msg-text">{{ m.content }}</div>
      </div>
      <div v-if="streamText" class="cc-ai-msg cc-ai-msg-assistant">
        <div class="cc-ai-msg-role">{{ $t('ai.assistant') }}</div>
        <div class="cc-ai-msg-text cc-ai-stream">{{ streamText }}<span class="cc-ai-cursor">▍</span></div>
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
      <div class="cc-ai-meta">
        <span>{{ modelHint || '—' }}</span>
        <span>≈ {{ tokenEstimate }} tokens</span>
        <span v-if="aiCfg">{{ (aiCfg.ctxLimit / 1000).toFixed(0) }}k 上下文</span>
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
  gap: 6px;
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

.cc-ai-bar {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px 0;
  flex: none;
}

.cc-ai-bar :deep(.el-select) {
  flex: 1;
  min-width: 0;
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

.cc-ai-stream {
  border-left: 2px solid var(--el-color-primary);
}

.cc-ai-cursor {
  color: var(--el-color-primary);
  animation: cc-ai-blink 1s steps(2, start) infinite;
}

@keyframes cc-ai-blink {
  50% { opacity: 0; }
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

.cc-ai-meta {
  display: flex;
  gap: 12px;
  margin-top: 5px;
  font-size: 11px;
  color: var(--el-text-color-secondary);
}
</style>
