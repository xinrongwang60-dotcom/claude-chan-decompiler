<script setup lang="ts">
/**
 * CodeEditor.vue —— Claude 大小姐反编译工坊 · 代码编辑区组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代 Swing 侧 RSyntaxTextArea（CodeView.java）。
 * 用 Monaco Editor 承担语法高亮 / 查找替换 / 折叠 / 大文件降级。
 *
 * 【大文件策略】
 * Monaco 对超大文件会卡顿，这里超过阈值（默认 4MB）改用只读轻量展示，
 * 保证"打开大 jar 不卡"这一核心体验。
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()

/** 超过这个大小用简易只读视图，避免 Monaco 卡死。 */
const BIG_LIMIT = 4 * 1024 * 1024

const host = ref<HTMLElement | null>(null)
const loading = ref(false)
const useFallback = ref(false)
let editor: any = null
/** v3.8.0 wxr：monaco 模块实例（懒加载一次） */
let monaco: any = null
let suppressChange = false

/**
 * v3.9.0 wxr：按扩展名选 Monaco 语言（Notepad++ 常见格式全覆盖）。
 * doc: 前缀是独立打开的本地文件，扩展名照常从路径尾部取。
 */
function langOf(rel: string): string {
  const ext = (rel.split('.').pop() || '').toLowerCase()
  const map: Record<string, string> = {
    java: 'java', jsp: 'html', class: 'plaintext',
    xml: 'xml', xsl: 'xml', xsd: 'xml', svg: 'xml', pom: 'xml', dtd: 'xml', wsdl: 'xml',
    html: 'html', htm: 'html', xhtml: 'html', vue: 'html', svelte: 'html',
    json: 'json', jsonc: 'json', json5: 'json',
    yml: 'yaml', yaml: 'yaml', properties: 'ini', ini: 'ini', cfg: 'ini', conf: 'ini', toml: 'ini', env: 'ini',
    sql: 'sql', mysql: 'sql', pgsql: 'sql',
    js: 'javascript', jsx: 'javascript', mjs: 'javascript', cjs: 'javascript',
    ts: 'typescript', tsx: 'typescript',
    css: 'css', scss: 'scss', less: 'less', sass: 'scss',
    md: 'markdown', markdown: 'markdown', rst: 'markdown',
    bat: 'bat', cmd: 'bat', sh: 'shell', bash: 'shell', zsh: 'shell', fish: 'shell', ps1: 'powershell', psm1: 'powershell',
    c: 'cpp', h: 'cpp', cpp: 'cpp', hpp: 'cpp', cc: 'cpp', cxx: 'cpp',
    cs: 'csharp', go: 'go', rs: 'rust', swift: 'swift', kt: 'kotlin', kts: 'kotlin',
    scala: 'scala', groovy: 'groovy', gradle: 'groovy', php: 'php', phtml: 'php',
    rb: 'ruby', rake: 'ruby', pl: 'perl', pm: 'perl', lua: 'lua', r: 'r', clj: 'clojure',
    tcl: 'tcl', dart: 'dart', pas: 'pascal', dpr: 'pascal', vb: 'vb', vbs: 'vb',
    proto: 'protobuf', dockerfile: 'dockerfile', mk: 'makefile', make: 'makefile', mf: 'makefile',
    graphql: 'graphql', hcl: 'ini', tf: 'ini', handlebars: 'handlebars', hbs: 'handlebars',
    csv: 'plaintext', tsv: 'plaintext', log: 'plaintext', txt: 'plaintext', tex: 'plaintext',
    // 办公文档抽取出来的是纯文本，不套语言高亮
    doc: 'plaintext', docx: 'plaintext', xls: 'plaintext', xlsx: 'plaintext',
    ppt: 'plaintext', pptx: 'plaintext', odt: 'plaintext', ods: 'plaintext', odp: 'plaintext', epub: 'plaintext',
  }
  if (map[ext]) return map[ext]
  const base = rel.split(/[\\/]/).pop() || ''
  if (/^makefile$/i.test(base)) return 'makefile'
  if (/^dockerfile$/i.test(base)) return 'dockerfile'
  return 'plaintext'
}

/**
 * v3.9.0 wxr：Notepad++ 式语言覆盖——一次性注册 Monaco 全部 84 种基础语言。
 *
 * 用动态 import 单独切成一个 chunk：首屏不加载，第一次打开编辑器才拉，
 * 之后切换任何语言都不会出现"纯文本没有颜色"。
 * 早期只注册 8 种是为了省 2.9MB，代价是 py/go/cs/php 等全是灰字，
 * 用户明确要求"支持 Notepad++ 那种全语言"，这里接受一次性的体积成本。
 *
 * 注意 monaco 0.58 的 exports 把 "./*" 映射到 "./esm/vs/*.js"，
 * 所以写 "monaco-editor/languages/definitions/register.all"（不带 esm/vs 前缀）。
 */

/**
 * v3.8.0 wxr：Monaco 的 worker 必须显式指定。
 *
 * 不配的话 monaco 会去加载 ./node_modules/common/services/editorWebWorkerMain.js，
 * 生产打包后该路径不存在 → "Failed to load worker script"，
 * 连带 Java 语法高亮、查找全部、代码折叠、类型提示全部失效。
 *
 * 踩坑（重要）：
 * 1) new URL('monaco-editor/...', import.meta.url) 在组件里写，Vite 会按"当前组件目录"
 *    解析成 /src/components/monaco-editor/...（404）。
 * 2) monaco-editor 0.58 的 package.json exports 把 "./*" 映射到 "./esm/vs/*.js"，
 *    所以导入路径必须写成 "monaco-editor/editor/editor.worker" 这种
 *    （去掉 esm/vs 前缀），不能写 "monaco-editor/esm/vs/editor/editor.worker"
 *    ——后者会被再拼一次前缀变成 esm/vs/esm/vs/... 不存在。
 */
import EditorWorker from 'monaco-editor/editor/editor.worker?worker'
import JsonWorker from 'monaco-editor/language/json/json.worker?worker'
import CssWorker from 'monaco-editor/language/css/css.worker?worker'
import HtmlWorker from 'monaco-editor/language/html/html.worker?worker'
import TsWorker from 'monaco-editor/language/typescript/ts.worker?worker'

/** wxr 2026-12-06：主题映射；极光使用自定义 Monaco 主题。 */
function monacoThemeOf(th: string): string {
  if (th === 'light') return 'vs'
  if (th === 'aurora') return 'cc-aurora'
  return 'vs-dark'
}

async function ensureMonaco() {
  if (monaco) return monaco
  const monacoEditor = await import('monaco-editor')
  monaco = monacoEditor.default ?? monacoEditor

  // wxr 2026-12-06：极光主题（深蓝底 + 青色关键字），与深色明显区分
  monaco.editor.defineTheme('cc-aurora', {
    base: 'vs-dark',
    inherit: true,
    rules: [
      { token: 'comment', foreground: '6b82a6', fontStyle: 'italic' },
      { token: 'keyword', foreground: '7dd3fc' },
      { token: 'string', foreground: 'a5f3fc' },
      { token: 'number', foreground: 'fbbf24' },
      { token: 'type', foreground: 'c4b5fd' },
      { token: 'identifier', foreground: 'dbeafe' },
    ],
    colors: {
      'editor.background': '#0a1224',
      'editor.foreground': '#dbeafe',
      'editorLineNumber.foreground': '#3f5f96',
      'editorLineNumber.activeForeground': '#7dd3fc',
      'editor.selectionBackground': '#1e3a5faa',
      'editor.lineHighlightBackground': '#12203a',
      'editorCursor.foreground': '#22d3ee',
      'editorIndentGuide.background1': '#1b2a45',
      'editorWidget.background': '#14213d',
      'editorWidget.border': '#2b3f66',
    },
  })

  const self = globalThis as any
  self.MonacoEnvironment = {
    getWorker(_: string, label: string) {
      if (label === 'json') return new JsonWorker()
      if (label === 'css' || label === 'scss' || label === 'less') return new CssWorker()
      if (label === 'html' || label === 'handlebars' || label === 'razor') return new HtmlWorker()
      if (label === 'typescript' || label === 'javascript') return new TsWorker()
      return new EditorWorker()
    },
  }

  // v3.9.0：全语言注册（独立 chunk，首次打开编辑器时加载）
  await import('monaco-editor/languages/definitions/register.all')
  return monaco
}

async function mountEditor() {
  if (!host.value || editor) return
  loading.value = true
  try {
    monaco = await ensureMonaco()
    editor = monaco.editor.create(host.value, {
      value: '',
      language: 'plaintext',
      theme: monacoThemeOf(store.theme),
      automaticLayout: true,
      fontSize: Math.max(11, store.fontSize),
      minimap: { enabled: false },
      scrollBeyondLastLine: false,
      renderWhitespace: 'selection',
      tabSize: 4,
      wordWrap: 'off',
      readOnly: false,
    })
    editor.onDidChangeModelContent(() => {
      if (suppressChange) return
      const t = store.activeTab
      if (t) store.updateText(t.key, editor.getValue())
    })
  } catch (e: any) {
    console.error('Monaco 加载失败，退回简易视图', e)
    useFallback.value = true
  } finally {
    loading.value = false
  }
}

/**
 * v3.8.0 wxr：.class 是反编译产物，只读；其余文本类可编辑。
 */
function isReadonly(rel: string): boolean {
  const ext = (rel.split('.').pop() || '').toLowerCase()
  if (ext === 'class' || ext === 'dex') return true
  // 办公文档是抽取出来的只读预览，不能把纯文本写回 docx/xlsx
  if (rel.startsWith('doc:') && /\.(docx?|dotx?|xlsx?|xltx?|pptx?|ppsx?|od[stpg]|epub)$/i.test(rel)) return true
  return false
}

/** 跳到指定行。 */
function gotoLine(line: number) {
  if (!editor || !monaco) return
  const model = editor.getModel()
  if (!model) return
  const lineCount = model.getLineCount()
  const target = Math.max(1, Math.min(line, lineCount))
  editor.revealLineInCenter(target)
  editor.setPosition({ lineNumber: target, column: 1 })
  editor.focus()
}

function syncToEditor() {
  const t = store.activeTab
  if (!editor) return
  if (!t) {
    suppressChange = true
    editor.setValue('')
    suppressChange = false
    return
  }
  // 大文件走简易只读视图
  if (t.text.length > BIG_LIMIT) {
    useFallback.value = true
    return
  }
  useFallback.value = false
  const model = editor.getModel()
  if (model) {
    suppressChange = true
    monaco?.editor.setModelLanguage(model, langOf(t.rel))
    if (editor.getValue() !== t.text) editor.setValue(t.text)
    editor.updateOptions({ readOnly: isReadonly(t.rel) })
    suppressChange = false
  }
}

onMounted(async () => {
  await mountEditor()
  syncToEditor()
  // v3.8.0 wxr：接收全局"跳转到行"事件（Ctrl+G）
  window.addEventListener('cc-goto-line', onGotoLine as EventListener)
  // wxr 2026-12-06：编码切换后按新文本刷新编辑器
  window.addEventListener('cc-reload-text', onReloadText)
})

function onReloadText() {
  syncToEditor()
}

function onGotoLine(e: Event) {
  const detail = (e as CustomEvent).detail
  if (detail && detail.line) gotoLine(detail.line)
}

onBeforeUnmount(() => {
  window.removeEventListener('cc-goto-line', onGotoLine as EventListener)
  window.removeEventListener('cc-reload-text', onReloadText)
  editor?.dispose()
  editor = null
})

watch(() => store.activeTabKey, async () => {
  if (!editor) await mountEditor()
  syncToEditor()
})

watch(() => store.theme, (th) => {
  if (editor && monaco) monaco.editor.setTheme(monacoThemeOf(th))
})
</script>

<template>
  <div class="cc-editor-wrap">
    <div v-show="!useFallback" ref="host" class="cc-monaco" />
    <div v-if="useFallback" class="cc-fallback">
      <el-alert type="info" :closable="false" show-icon
        :title="$t('editor.bigFile')" style="margin: 8px" />
      <pre class="cc-fallback-text">{{ store.activeTab?.text }}</pre>
    </div>
    <div v-if="loading" class="cc-loading">{{ $t('editor.loading') }}</div>
  </div>
</template>

<style scoped>
.cc-editor-wrap {
  position: relative;
  height: 100%;
  min-height: 0;
}

.cc-monaco {
  height: 100%;
}

.cc-fallback {
  height: 100%;
  overflow: auto;
}

.cc-fallback-text {
  margin: 0;
  padding: 8px 12px;
  font-family: var(--el-font-family-monospace, monospace);
  font-size: 12px;
  line-height: 1.55;
  white-space: pre;
}

.cc-loading {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--el-text-color-secondary);
  pointer-events: none;
}
</style>
