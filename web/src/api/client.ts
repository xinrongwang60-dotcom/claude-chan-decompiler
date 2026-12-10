/**
 * api/client.ts —— Claude 大小姐反编译工坊 · Vue 前端 API 客户端
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 对接后端 core/http/LocalApiServer：
 *  - 基址：开发期走 Vite 代理（相对路径 /api），打包后走 Electron 注入的绝对地址
 *  - 鉴权：所有业务请求带 X-CC-Token 头（后端随机生成，bootstrap 时下发）
 */

export interface ApiResult<T = any> {
  ok: boolean
  error?: string
  [key: string]: any
}

/** v3.13.0 文件内容嗅探结果。 */
export interface SniffResult {
  ok: boolean
  path: string
  size: number
  binary: boolean
  kind: string
  lang: string
  label: string
  encoding: string
  confidence: number
}

/** v3.13.1 文件磁盘指纹，用于检测外部改动。 */
export interface FileStat {
  ok: boolean
  path: string
  mtime: number
  size: number
}

/** v3.12.0 版本历史条目。 */
export interface HistoryVersion {
  ts: string
  type: string
  label: string
  size: number
  file: string
  note: string
  immutable: boolean
}

/** v3.12.0 一个源文件的版本组。 */
export interface HistoryGroup {
  group: string
  source: string
  versions: HistoryVersion[]
}

/** v3.12.0 按路径/内容指纹识别到的版本视图。 */
export interface HistoryView extends HistoryGroup {
  ok: boolean
  path: string
  matched: boolean
}

/** 后端基址。Electron 启动时由 preload 注入到 window.__CC_API__。 */
function baseUrl(): string {
  const w = window as any
  if (w.__CC_API__ && w.__CC_API__.baseUrl) return w.__CC_API__.baseUrl
  return ''
}

/** SSE / fetch 直连时也要走 Electron 注入的后端地址，不能写死相对路径。 */
export function apiUrl(path: string): string {
  return baseUrl() + path
}

/** 令牌缓存。 */
let token = ''

export function setToken(t: string) {
  token = t || ''
}

export function getToken(): string {
  return token
}

/**
 * 媒体标签（img/video/audio）不能带自定义请求头，
 * 所以把 token 放进 query——后端 /api/* 已同时接受 header 与 query token。
 */
export function mediaFileUrl(path: string): string {
  return apiUrl('/api/media/file?path=' + encodeURIComponent(path) + '&token=' + encodeURIComponent(getToken()))
}
/**
 * v3.8.0 wxr：统一请求封装。
 * 自动带 token，自动解析 JSON，出错时抛出带后端错误信息的 Error。
 */
/** 默认 30 秒；首次全量反编译 / AI 请求给 10 分钟，避免后端忙时前端永远转圈 */
const SHORT_TIMEOUT_MS = 30000
const LONG_TIMEOUT_MS = 600000
const LONG_PATHS = [
  '/api/project/open',
  '/api/project/decompile',
  '/api/project/export',
  '/api/search',
  '/api/search/references',
  '/api/file/read',
  '/api/file/write',
  '/api/file/save-as',
  '/api/document/read',
  '/api/document/analyze',
  '/api/document/write',
  '/api/ai/chat',
]

export async function request<T = any>(
  path: string,
  options: { method?: string; body?: any; query?: Record<string, any>; timeoutMs?: number; signal?: AbortSignal } = {},
): Promise<T> {
  const method = options.method || 'GET'
  let url = baseUrl() + path
  const qs = options.query ? toQuery(options.query) : ''
  if (qs) url += (url.includes('?') ? '&' : '?') + qs

  const headers: Record<string, string> = {}
  if (token) headers['X-CC-Token'] = token
  let body: string | undefined
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(options.body)
  }

  const timeoutMs =
    options.timeoutMs ?? (LONG_PATHS.some((p) => path.startsWith(p)) ? LONG_TIMEOUT_MS : SHORT_TIMEOUT_MS)
  const ctrl = new AbortController()
  let userAborted = false
  const onExternalAbort = () => {
    userAborted = true
    ctrl.abort()
  }
  if (options.signal) {
    if (options.signal.aborted) onExternalAbort()
    else options.signal.addEventListener('abort', onExternalAbort, { once: true })
  }
  // 计时覆盖「等首包 + 读完整响应体」；旧版在 fetch 返回后就清 timer，
  // 后端慢慢吐 body（AI / 大文件读取）时前端仍会永远转圈。
  const timer = setTimeout(() => ctrl.abort(), timeoutMs)
  let text = ''
  let status = 0
  try {
    const res = await fetch(url, { method, headers, body, signal: ctrl.signal })
    status = res.status
    text = await res.text()
  } catch (e: any) {
    if (userAborted) throw new Error('已取消')
    if (ctrl.signal.aborted)
      throw new Error(`请求超时（${Math.round(timeoutMs / 1000)} 秒）：${path}。后端可能正在反编译大包。`)
    throw new Error(`无法连接本地服务：${e?.message || e}（${path}）`)
  } finally {
    clearTimeout(timer)
    if (options.signal) options.signal.removeEventListener('abort', onExternalAbort)
  }
  let json: any = null
  try {
    json = text ? JSON.parse(text) : null
  } catch {
    throw new Error(`响应不是 JSON: ${text.slice(0, 200)}`)
  }
  if (status >= 400) {
    throw new Error(json?.error || `请求失败 HTTP ${status}`)
  }
  if (json && json.ok === false) {
    throw new Error(json.error || '请求失败')
  }
  return json as T
}

function toQuery(obj: Record<string, any>): string {
  const parts: string[] = []
  for (const k of Object.keys(obj)) {
    const v = obj[k]
    if (v === undefined || v === null || v === '') continue
    parts.push(`${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`)
  }
  return parts.join('&')
}

/** 拉取后端令牌（应用启动时调一次）。 */
export async function bootstrap(): Promise<{ token: string; version: string }> {
  // v3.8.0 wxr：Electron 下 preload 已同步注入 baseUrl + token，
  // 直接用注入的令牌，不必再请求一次 /api/bootstrap。
  const injected = (window as any).__CC_API__
  if (injected && injected.token) {
    token = injected.token
    return { token, version: '' }
  }
  // wxr 2026-12-04：主进程改成「先建窗口、后异步起后端」后，
  // 这里可能比后端早执行。等 cc-backend-ready 事件（最多 30 秒），
  // 再请求 /api/bootstrap，避免首屏因后端没起来直接报错。
  const w = window as any
  if (w.ccElectron && !injected.token) {
    await new Promise<void>((resolve) => {
      let done = false
      const finish = () => {
        if (!done) {
          done = true
          resolve()
        }
      }
      try {
        ;(w.ccElectron as any).onBackendReady?.(finish)
      } catch {
        /* 老版本 preload 没这个方法 */
      }
      setTimeout(finish, 30000)
    })
    // 后端就绪后 preload 的同步值仍是旧的，这里用事件带过来的信息
    const ready = (w as any).__CC_BACKEND_READY__
    if (ready && ready.baseUrl && ready.token) {
      ;(w as any).__CC_API__ = { baseUrl: ready.baseUrl, port: ready.port, token: ready.token }
    }
  }
  const r = await request<{ token: string; version: string }>('/api/bootstrap')
  token = r.token
  return r
}

// ---------------- 业务接口 ----------------

export interface TreeFile {
  path: string
  name: string
  dir: string
  ext: string
  class: boolean
  size: number
}

export interface NavTarget {
  kind: string
  internal: string
  sig: string
  display: string
  javaRel: string
}

export interface SearchHit {
  rel: string
  line: number
  text: string
  tag: string
}

export const api = {
  ping: () => request<{ ok: boolean; version: string }>('/api/ping'),

  openProject: (path: string) =>
    request<{ ok: boolean; classCount: number; fileCount: number; elapsedMs: number }>('/api/project/open', {
      method: 'POST',
      body: { path },
    }),

  /** v3.11.1：一键全量反编译当前工程（jar/war/zip/apk 等）。 */
  decompileProject: (refresh = false) =>
    request<{
      ok: boolean
      classCount: number
      javaCount: number
      cached: boolean
      logs: string[]
      elapsedMs: number
    }>('/api/project/decompile', { method: 'POST', body: { refresh } }),

  tree: () => request<{ files: TreeFile[]; classCount: number }>('/api/project/tree'),

  projectInfo: () => request<{ input: string; classCount: number; fileCount: number }>('/api/project/info'),

  /** v3.17.0：已打开的工作区根（多 jar / 多文件）。 */
  workspaceList: () => request<{ ok: boolean; activeId: string; roots: WorkspaceRoot[] }>('/api/workspace/list'),

  /** v3.17.0：某个根的条目列表（不传 id 取活动根）。 */
  workspaceTree: (id?: string) =>
    request<{ ok: boolean; id?: string; path?: string; files: TreeFile[]; classCount: number }>('/api/workspace/tree', {
      query: id ? { id } : undefined,
    }),

  /** v3.17.0：切换活动根。 */
  workspaceActivate: (id: string) =>
    request<{ ok: boolean; activeId: string; input: string; classCount: number; fileCount: number }>(
      '/api/workspace/activate',
      { method: 'POST', body: { id } },
    ),

  /** v3.17.0：关闭某个根。 */
  workspaceClose: (id: string) =>
    request<{ ok: boolean; activeId: string; input: string }>('/api/workspace/close', {
      method: 'POST',
      body: { id },
    }),

  readFile: (rel: string, encoding?: string) =>
    request<{
      rel: string
      text: string
      binary: boolean
      decompiled?: boolean
      encoding?: string
      size?: number
      note: string
    }>('/api/file/read', { query: encoding ? { rel, encoding } : { rel } }),

  /** v3.10.2：按内容嗅探文件类型（只读头部 64KB），用于无扩展名文件分流。 */
  /** v3.13.1：读取磁盘指纹（mtime/size），检测文件是否在外部被改动。 */
  statFile: (loc: { path?: string; rel?: string }) => request<FileStat>('/api/file/stat', { query: loc }),

  sniffFile: (path: string) => request<SniffResult>('/api/file/sniff', { query: { path } }),

  /** v3.13.0：按工程内 rel 嗅探文件真实类型（文件夹树按类型打开）。 */
  sniffRel: (rel: string) => request<SniffResult>('/api/file/sniff', { query: { rel } }),

  /** v3.13.0：原生二进制文件头信息（支持绝对路径或工程内 rel）。 */
  binaryInfo: (loc: { path?: string; rel?: string }) =>
    request<{ ok: boolean; format: string; label: string; arch: string; detail: string; size: number }>(
      '/api/binary/info',
      { query: loc },
    ),

  /** v3.13.0：分页读取十六进制（offset 自动对齐 16 字节，单页上限 8192 字节）。 */
  binaryDump: (loc: { path?: string; rel?: string }, offset: number, length = 512) =>
    request<{
      ok: boolean
      offset: number
      count: number
      total: number
      rows: { offset: string; hex: string; ascii: string }[]
    }>('/api/binary/dump', { query: { ...loc, offset, length } }),

  /** v3.13.0：提取可打印字符串（类似 strings）。 */
  binaryStrings: (loc: { path?: string; rel?: string }, minLen = 5) =>
    request<{ ok: boolean; strings: string[] }>('/api/binary/strings', { query: { ...loc, minLen } }),

  /** v3.9.0：Notepad++ 式打开本地文件——Office 抽文本 / 普通文本按编码读 */
  readDocument: (path: string) =>
    request<{
      ok: boolean
      text: string
      binary: boolean
      /** v3.11.1：后端识别到二进制并拒绝返回正文 */
      blocked?: boolean
      kind?: string
      encoding: string
      size?: number
      lang?: string
      label?: string
      confidence?: number
      note: string
    }>('/api/document/read', { method: 'POST', body: { path } }),

  /** v3.10.4：办公文档结构校验（写回前后都能主动调用）。 */
  validateDocument: (path: string) =>
    request<{ ok: boolean; path: string; valid: boolean; problems: string[] }>('/api/document/validate', {
      query: { path },
    }),

  /** v3.9.0：办公文档结构化解析（Word 段落/表格、Excel 工作表、PPT 幻灯片）。 */
  analyzeDocument: (path: string) =>
    request<
      import('@/stores/app').OfficeViewData & {
        ok: boolean
        size?: number
        name?: string
      }
    >('/api/document/analyze', { method: 'POST', body: { path } }),

  /** v3.10.1：OOXML 内嵌图片 / 图表 / 附件的流式 URL。 */
  officePartUrl: (path: string, part: string) =>
    apiUrl(
      '/api/office/part?path=' +
        encodeURIComponent(path) +
        '&part=' +
        encodeURIComponent(part) +
        '&token=' +
        encodeURIComponent(getToken()),
    ),

  /** v3.10.0：压缩包树形浏览；chain 为逐级进入的嵌套包条目。 */
  archiveTree: (path: string, chain: string[] = []) =>
    request<{
      ok: boolean
      name: string
      current: string
      chain: string[]
      entries: { path: string; name: string; dir: boolean; size: number; kind: string }[]
      total: number
      truncated: boolean
    }>('/api/archive/tree', { method: 'POST', body: { path, chain } }),

  archiveRead: (path: string, chain: string[], entry: string) =>
    request<{ ok: boolean; text: string; encoding: string; size: number; name: string }>('/api/archive/read', {
      method: 'POST',
      body: { path, chain, entry },
    }),

  /** v3.20.0：直接反编译包内单个 .class 条目，不必先「作为工程打开」。 */
  archiveDecompile: (path: string, chain: string[], entry: string) =>
    request<{
      ok: boolean
      source: string
      entry: string
      name: string
      engine: string
      size: number
    }>('/api/archive/decompile', { method: 'POST', body: { path, chain, entry } }),

  archiveAnalyze: (path: string, chain: string[], entry: string) =>
    request<import('@/stores/app').OfficeViewData & { ok: boolean; size?: number; name?: string }>(
      '/api/archive/analyze',
      { method: 'POST', body: { path, chain, entry } },
    ),

  /** v3.18.0：压缩包内文本条目原地回写（其余条目原样保留）。 */
  archiveWrite: (path: string, chain: string[], entry: string, text: string, encoding?: string) =>
    request<{
      ok: boolean
      entry: string
      size: number
      encoding: string
      totalEntries: number
      path: string
      mtime: number
    }>('/api/archive/write', { method: 'POST', body: { path, chain, entry, text, encoding } }),

  /** v3.18.0：把包内条目导出到磁盘（二进制条目用外部工具改，或做备份）。 */
  archiveExport: (path: string, chain: string[], entry: string, dest: string) =>
    request<{ ok: boolean; dest: string; size: number }>('/api/archive/export', {
      method: 'POST',
      body: { path, chain, entry, dest },
    }),

  /** v3.18.0：热修补回写——把改过的 .java 编译回 .class 并重打成补丁包。 */
  patchProject: (rels?: string[], out?: string) =>
    request<{
      ok: boolean
      success: boolean
      out: string
      size: number
      replaced: string[]
      errors: string[]
      elapsedMs: number
      message: string
    }>('/api/project/patch', { method: 'POST', body: { rels, out } }),

  /** v3.10.0：压缩包内媒体的 Range 流式 URL（与 mediaFileUrl 同机制）。 */
  archiveFileUrl: (path: string, chain: string[], entry: string) =>
    apiUrl(
      '/api/archive/file?path=' +
        encodeURIComponent(path) +
        '&chain=' +
        encodeURIComponent(JSON.stringify(chain)) +
        '&entry=' +
        encodeURIComponent(entry) +
        '&token=' +
        encodeURIComponent(getToken()),
    ),

  /** v3.10.0：基础 XLSX 单元格写回（值 / 公式），其余 OOXML 部件原样保留。 */
  editDocumentCell: (path: string, sheet: string, ref: string, value: string, formula: boolean) =>
    request<{
      ok: boolean
      path: string
      sheet: string
      ref: string
      validated?: boolean
      backup?: string
    }>('/api/document/edit-cell', {
      method: 'POST',
      body: { path, sheet, ref, value, formula },
    }),

  /** v3.9.0：媒体元信息；真正的字节流走 mediaFileUrl（支持 Range）。 */
  mediaInfo: (path: string) =>
    request<{ ok: boolean; name: string; kind: 'image' | 'audio' | 'video' | 'pdf'; mime: string; size: number }>(
      '/api/media/info',
      { query: { path } },
    ),

  writeFile: (rel: string, text: string, encoding?: string) => {
    // doc: 前缀 = 独立打开的本地文件，走专用保存端点（办公文档会被后端拒绝写回）
    if (rel.startsWith('doc:')) {
      return request<{ ok: boolean; path: string }>('/api/document/write', {
        method: 'POST',
        body: { path: rel.slice(4), text, encoding: encoding || 'UTF-8' },
      })
    }
    return request<{ rel: string; editedCount: number }>('/api/file/write', {
      method: 'POST',
      body: encoding ? { rel, text, encoding } : { rel, text },
    })
  },

  saveAs: (rel: string, dest: string, encoding?: string) =>
    request<{ dest: string }>('/api/file/save-as', {
      method: 'POST',
      body: encoding ? { rel, dest, encoding } : { rel, dest },
    }),

  recent: () => request<{ recents: string[] }>('/api/recent'),

  clearRecent: () => request<{ ok: boolean }>('/api/recent/clear', { method: 'POST' }),

  search: (q: string, opts: { ignoreCase?: boolean; regex?: boolean; type?: number; fuzzy?: boolean } = {}) =>
    request<{ hits: SearchHit[]; count: number }>('/api/search', {
      query: {
        q,
        ignoreCase: opts.ignoreCase ?? true,
        regex: opts.regex ?? false,
        type: opts.type ?? 0,
        fuzzy: opts.fuzzy ?? false,
      },
    }),

  references: (word: string, kind = 0) =>
    request<{ hits: SearchHit[] }>('/api/search/references', { query: { word, kind } }),

  navMethods: (name: string, prefer?: string) =>
    request<{ targets: NavTarget[] }>('/api/nav/methods', { query: { name, prefer } }),

  navClasses: (name: string, prefer?: string) =>
    request<{ targets: NavTarget[] }>('/api/nav/classes', { query: { name, prefer } }),

  navCallers: (internal: string, sig?: string) =>
    request<{ targets: NavTarget[] }>('/api/nav/callers', { query: { internal, sig } }),

  navHierarchy: (internal: string) => request<{ targets: NavTarget[] }>('/api/nav/hierarchy', { query: { internal } }),

  navLine: (rel: string, method: string) => request<{ line: number }>('/api/nav/line', { query: { rel, method } }),

  engines: () =>
    request<{
      current: string
      presets: { id: string; hint: string }[]
      engines: { name: string; available: boolean; reason: string }[]
    }>('/api/engine/list'),

  useEngine: (engine: string) => request<{ engine: string }>('/api/engine/use', { method: 'POST', body: { engine } }),

  /** 读引擎参数。 */
  engineOptions: () =>
    request<{
      ok: boolean
      preset: string
      threads: number
      prefetch: boolean
      prefetchSize: number
      customArgs: string
      presets: { id: string; hint: string }[]
    }>('/api/engine/options'),

  /** 写引擎参数（下次反编译生效）。 */
  setEngineOptions: (cfg: {
    preset?: string
    threads?: number
    prefetch?: boolean
    prefetchSize?: number
    customArgs?: string
  }) =>
    request<{
      ok: boolean
      preset: string
      threads: number
      prefetch: boolean
      prefetchSize: number
      customArgs: string
    }>('/api/engine/options', { method: 'POST', body: cfg }),

  /** 导出 Gradle 工程。 */
  exportGradle: (dir: string) =>
    request<{ ok: boolean; dir: string; deps: string[]; log: string }>('/api/project/export', {
      method: 'POST',
      body: { dir },
    }),

  aiTools: () => request<{ tools: string[] }>('/api/ai/tools'),

  /** AI 对话（普通 JSON 模式，SSE 不可用时的降级路径）。 */
  aiChat: (
    message: string,
    scope: string,
    history: { role: string; content: string }[] = [],
    signal?: AbortSignal,
    session?: string,
  ) =>
    request<{ ok: boolean; reply: string; tools?: { name: string; output: string }[]; error?: string }>(
      '/api/ai/chat',
      { method: 'POST', body: { message, scope, history, session }, signal },
    ),

  /** 停止后端正在跑的生成（SSE session id）。 */
  aiCancel: (session: string) =>
    request<{ ok: boolean; cancelled: boolean }>('/api/ai/cancel', {
      method: 'POST',
      body: { session },
    }),

  /** 读 AI 配置（API Key 只回传掩码，不回传明文）。 */
  aiConfig: () =>
    request<{
      ok: boolean
      baseUrl: string
      model: string
      proto: string
      scope: string
      ctxLimit: number
      hasKey: boolean
      keyMask: string
    }>('/api/ai/config'),

  /** 写 AI 配置（apiKey 传空串表示保持原值）。 */
  setAiConfig: (cfg: {
    baseUrl?: string
    model?: string
    proto?: string
    scope?: string
    apiKey?: string
    ctxLimit?: number
  }) =>
    request<{ ok: boolean; hasKey: boolean; keyMask: string; ctxLimit?: number }>('/api/ai/config', {
      method: 'POST',
      body: cfg,
    }),

  /** AI 会话列表 / 读取 / 保存 / 删除（落盘在后端 chats 目录）。 */
  aiSessions: () => request<{ sessions: { id: string; title: string }[] }>('/api/ai/sessions'),

  aiSession: (id: string) =>
    request<{
      ok: boolean
      id: string
      title: string
      messages: { role: string; content: string }[]
      error?: string
    }>('/api/ai/session', { query: { id } }),

  aiSaveSession: (payload: { id?: string; title?: string; messages: { role: string; content: string }[] }) =>
    request<{ ok: boolean; id: string }>('/api/ai/session', {
      method: 'POST',
      body: payload,
    }),

  aiDeleteSession: (id: string) =>
    request<{ ok: boolean }>('/api/ai/session/delete', {
      method: 'POST',
      body: { id },
    }),

  bookmarks: () => request<{ bookmarks: any[] }>('/api/bookmarks'),

  editedFiles: () => request<{ edited: { rel: string }[] }>('/api/history/list'),

  // ===== v3.12.0 文件版本历史 =====
  historyOpen: (path: string) => request<HistoryView>('/api/history/open', { method: 'POST', body: { path } }),

  historyVersions: (path: string) => request<HistoryView>('/api/history/versions', { query: { path } }),

  historyGroups: () => request<{ ok: boolean; groups: HistoryGroup[] }>('/api/history/groups'),

  historySession: (path: string, text: string, note?: string) =>
    request<{ ok: boolean; committed: boolean; ts: string }>('/api/history/session', {
      method: 'POST',
      body: { path, text, note: note || '' },
    }),

  historyRestore: (group: string, ts: string) =>
    request<{ ok: boolean; source: string }>('/api/history/restore', {
      method: 'POST',
      body: { group, ts },
    }),

  historyContent: (group: string, file: string) =>
    request<{ ok: boolean; text: string; truncated: boolean }>('/api/history/content', {
      query: { group, file },
    }),

  historyWipe: (group?: string) =>
    request<{ ok: boolean; freed: number }>('/api/history/wipe', {
      method: 'POST',
      body: group ? { group } : {},
    }),

  config: () =>
    request<{ version: string; lang: string; fontSize: number; scale: number; theme: string }>('/api/config'),

  /** 写界面配置（字号 / 缩放 / 主题 / 语言）。 */
  setConfig: (cfg: { fontSize?: number; scale?: number; editorFontSize?: number; theme?: string; lang?: string }) =>
    request<{
      ok: boolean
      version: string
      lang: string
      fontSize: number
      scale: number
      editorFontSize: number
      theme: string
    }>('/api/config', { method: 'POST', body: cfg }),

  /**
   * v3.17.0：一键安全审计。
   * 不传参则审计当前打开的工程；也可指定绝对路径或工程内 rel。
   */
  auditRun: (target?: { path?: string; rel?: string }, withMarkdown = true) =>
    request<AuditReport>('/api/audit/run', {
      method: 'POST',
      body: { ...(target || {}), withMarkdown },
    }),

  /** 把审计报告写到磁盘（Markdown / JSON 文本）。 */
  auditSave: (out: string, content: string) =>
    request<{ ok: boolean; path: string; size: number }>('/api/audit/save', {
      method: 'POST',
      body: { out, content },
    }),
}

/** v3.17.0：工作区根（左侧树的一个顶层节点）。 */
export interface WorkspaceRoot {
  id: string
  path: string
  name: string
  kind: string
  classCount: number
  fileCount: number
  singleFile: boolean
  active: boolean
}

/** v3.17.0：审计报告结构（与后端 SecurityAudit.Report.toMap 对齐）。 */
export interface AuditEvidence {
  cls: string
  snippet: string
}

export interface AuditFinding {
  rule: string
  severity: 'critical' | 'high' | 'medium' | 'low' | 'info'
  category: string
  title: string
  detail: string
  remediation: string
  count: number
  evidence: AuditEvidence[]
}

export interface AuditLibrary {
  name: string
  prefix: string
  classes: number
}

export interface AuditReport {
  ok: boolean
  target: string
  path?: string
  generatedAt: number
  durationMs: number
  elapsedMs?: number
  stats: { classes: number; strings: number }
  score: number
  grade: string
  summary: Record<string, number>
  findings: AuditFinding[]
  libraries: AuditLibrary[]
  warnings: string[]
  markdown?: string
}
