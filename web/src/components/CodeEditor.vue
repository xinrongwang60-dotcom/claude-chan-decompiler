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
import { computed, onBeforeUnmount, onMounted, ref, watch, useTemplateRef } from 'vue'
import { useAppStore } from '@/stores/app'
import { sniffLanguage } from '@/utils/langSniff'
import { detectIndent, lintYaml, type YamlIndent } from '@/utils/yamlLint'
// v3.9.0：编辑器能力（查找/折叠/多光标/跳转等），但不含语言定义
import '@/monaco-contribs'

// v3.9.0：语言服务（校验/补全）与核心语言静态注册
import '@monaco-language/json/monaco.contribution.js'
import '@monaco-language/css/monaco.contribution.js'
import '@monaco-language/html/monaco.contribution.js'
import '@monaco-language/typescript/monaco.contribution.js'
import '@monaco-langs/java/register.js'
import '@monaco-langs/xml/register.js'
import '@monaco-langs/html/register.js'
import '@monaco-langs/yaml/register.js'
import '@monaco-langs/sql/register.js'
import '@monaco-langs/css/register.js'
import '@monaco-langs/javascript/register.js'
import '@monaco-langs/typescript/register.js'
import '@monaco-langs/shell/register.js'
import '@monaco-langs/ini/register.js'
import '@monaco-langs/bat/register.js'
import '@monaco-langs/powershell/register.js'
import '@monaco-langs/cpp/register.js'
import '@monaco-langs/csharp/register.js'
import '@monaco-langs/python/register.js'
import '@monaco-langs/go/register.js'
import '@monaco-langs/rust/register.js'
import '@monaco-langs/php/register.js'
import '@monaco-langs/ruby/register.js'
import '@monaco-langs/markdown/register.js'

const store = useAppStore()

/** 超过这个大小用简易只读视图，避免 Monaco 卡死。 */
const BIG_LIMIT = 4 * 1024 * 1024

const host = useTemplateRef<HTMLElement>('host')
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
function langOf(rel: string, text = ''): string {
  const ext = (rel.split('.').pop() || '').toLowerCase()
  const map: Record<string, string> = {
    java: 'java',
    jsp: 'html',
    class: 'plaintext',
    xml: 'xml',
    xsl: 'xml',
    xsd: 'xml',
    svg: 'xml',
    pom: 'xml',
    dtd: 'xml',
    wsdl: 'xml',
    tld: 'xml',
    tag: 'xml',
    fxml: 'xml',
    mxml: 'xml',
    html: 'html',
    htm: 'html',
    xhtml: 'html',
    vue: 'html',
    svelte: 'html',
    hbs: 'handlebars',
    handlebars: 'handlebars',
    json: 'json',
    jsonc: 'json',
    json5: 'json',
    ipynb: 'json',
    yml: 'yaml',
    yaml: 'yaml',
    properties: 'ini',
    ini: 'ini',
    cfg: 'ini',
    conf: 'ini',
    toml: 'ini',
    env: 'ini',
    editorconfig: 'ini',
    gitignore: 'ini',
    gitattributes: 'ini',
    dockerignore: 'ini',
    npmrc: 'ini',
    gitmodules: 'ini',
    babelrc: 'json',
    eslintrc: 'json',
    prettierrc: 'json',
    sql: 'sql',
    mysql: 'sql',
    pgsql: 'sql',
    js: 'javascript',
    jsx: 'javascript',
    mjs: 'javascript',
    cjs: 'javascript',
    ts: 'typescript',
    tsx: 'typescript',
    mts: 'typescript',
    cts: 'typescript',
    css: 'css',
    scss: 'scss',
    less: 'less',
    sass: 'scss',
    md: 'markdown',
    markdown: 'markdown',
    mdx: 'mdx',
    rst: 'restructuredtext',
    bat: 'bat',
    cmd: 'bat',
    sh: 'shell',
    bash: 'shell',
    zsh: 'shell',
    fish: 'shell',
    ps1: 'powershell',
    psm1: 'powershell',
    awk: 'shell',
    sed: 'shell',
    c: 'cpp',
    h: 'cpp',
    cpp: 'cpp',
    hpp: 'cpp',
    cc: 'cpp',
    cxx: 'cpp',
    idl: 'cpp',
    cs: 'csharp',
    go: 'go',
    rs: 'rust',
    swift: 'swift',
    kt: 'kotlin',
    kts: 'kotlin',
    scala: 'scala',
    groovy: 'java',
    gradle: 'java',
    php: 'php',
    phtml: 'php',
    rb: 'ruby',
    rake: 'ruby',
    pl: 'perl',
    pm: 'perl',
    lua: 'lua',
    r: 'r',
    rmd: 'r',
    clj: 'clojure',
    cljs: 'clojure',
    cljc: 'clojure',
    edn: 'clojure',
    tcl: 'tcl',
    dart: 'dart',
    pas: 'pascal',
    dpr: 'pascal',
    vb: 'vb',
    vbs: 'vb',
    lisp: 'plaintext',
    d: 'plaintext',
    py: 'python',
    pyw: 'python',
    pyi: 'python',
    ex: 'elixir',
    exs: 'elixir',
    fs: 'fsharp',
    fsx: 'fsharp',
    fsproj: 'xml',
    jl: 'julia',
    sol: 'solidity',
    coffee: 'coffee',
    gql: 'graphql',
    graphql: 'graphql',
    m: 'objective-c',
    mm: 'objective-c',
    sv: 'systemverilog',
    v: 'systemverilog',
    ftl: 'freemarker2',
    liquid: 'liquid',
    pug: 'pug',
    twig: 'twig',
    vm: 'plaintext',
    hcl: 'hcl',
    tf: 'hcl',
    tfvars: 'hcl',
    proto: 'protobuf',
    thrift: 'protobuf',
    dockerfile: 'dockerfile',
    // Monaco 没有这些语言的分词器：显式 plaintext，避免内容嗅探误判成别的语言
    nix: 'plaintext',
    zig: 'plaintext',
    nim: 'plaintext',
    erl: 'plaintext',
    hrl: 'plaintext',
    hs: 'plaintext',
    lhs: 'plaintext',
    mk: 'plaintext',
    make: 'plaintext',
    mf: 'plaintext',
    cmake: 'plaintext',
    diff: 'plaintext',
    patch: 'plaintext',
    srt: 'plaintext',
    f: 'plaintext',
    f90: 'plaintext',
    for: 'plaintext',
    sty: 'plaintext',
    el: 'plaintext',
    scm: 'plaintext',
    as: 'plaintext',
    nsi: 'plaintext',
    bbcode: 'plaintext',
    dfm: 'plaintext',
    csv: 'plaintext',
    tsv: 'plaintext',
    log: 'plaintext',
    txt: 'plaintext',
    text: 'plaintext',
    tex: 'plaintext',
    asm: 'plaintext',
    s: 'plaintext',
    vhdl: 'plaintext',
    // 办公文档抽取出来的是纯文本，不套语言高亮
    doc: 'plaintext',
    docx: 'plaintext',
    xls: 'plaintext',
    xlsx: 'plaintext',
    ppt: 'plaintext',
    pptx: 'plaintext',
    odt: 'plaintext',
    ods: 'plaintext',
    odp: 'plaintext',
    epub: 'plaintext',
  }
  // v3.10.3：扩展名映射优先于内容嗅探。
  // .scss 以 $var 开头会被嗅探误判成 PowerShell，.yml 也可能被误判，
  // 明确的扩展名比正则猜测可靠，不能让 detectedLang 反向覆盖。
  if (map[ext]) return map[ext]
  const base = rel.split(/[\\/]/).pop() || ''
  if (/^makefile$|^gnumakefile$|^cmakelists\.txt$/i.test(base)) return 'plaintext'
  if (/^dockerfile$/i.test(base)) return 'dockerfile'
  // 无扩展名 / 生僻后缀才用后端嗅探结果
  const detected = store.activeTab?.detectedLang
  if (detected && detected !== 'plaintext') return detected
  const sniffed = sniffLanguage(text, rel)
  return sniffed.lang || 'plaintext'
}

/**
 * v3.9.0 wxr：Notepad++ 式全语言覆盖 + 按需加载。
 *
 * 核心 21 种静态注册（首屏直接用），其余 60+ 种在第一次打开对应后缀时
 * 才动态 import。相比 register.all 一次性 4.7MB，这里首屏几乎不增加体积，
 * 同时仍然"任何受支持语言都有颜色"。
 *
 * 每个 import 都写字面量，Vite 才能预编译成独立 chunk；
 * monaco 0.58 的 exports 把 "./*" 映射到 "./esm/vs/*.js"，
 * 所以路径不能带 esm/vs 前缀。
 */
const CORE_LANGS = new Set([
  'java',
  'xml',
  'html',
  'json',
  'yaml',
  'sql',
  'css',
  'javascript',
  'typescript',
  'shell',
  'ini',
  'bat',
  'powershell',
  'cpp',
  'csharp',
  'python',
  'go',
  'rust',
  'php',
  'ruby',
  'markdown',
])
const loadedLangs = new Set<string>()

async function ensureLanguage(lang: string) {
  if (!lang || lang === 'plaintext' || CORE_LANGS.has(lang) || loadedLangs.has(lang)) return
  switch (lang) {
    case 'abap':
      await import('@monaco-langs/abap/register.js')
      break
    case 'apex':
      await import('@monaco-langs/apex/register.js')
      break
    case 'azcli':
      await import('@monaco-langs/azcli/register.js')
      break
    case 'bicep':
      await import('@monaco-langs/bicep/register.js')
      break
    case 'cameligo':
      await import('@monaco-langs/cameligo/register.js')
      break
    case 'clojure':
      await import('@monaco-langs/clojure/register.js')
      break
    case 'coffee':
      await import('@monaco-langs/coffee/register.js')
      break
    case 'csp':
      await import('@monaco-langs/csp/register.js')
      break
    case 'cypher':
      await import('@monaco-langs/cypher/register.js')
      break
    case 'dart':
      await import('@monaco-langs/dart/register.js')
      break
    case 'dockerfile':
      await import('@monaco-langs/dockerfile/register.js')
      break
    case 'ecl':
      await import('@monaco-langs/ecl/register.js')
      break
    case 'elixir':
      await import('@monaco-langs/elixir/register.js')
      break
    case 'flow9':
      await import('@monaco-langs/flow9/register.js')
      break
    case 'freemarker2':
      await import('@monaco-langs/freemarker2/register.js')
      break
    case 'fsharp':
      await import('@monaco-langs/fsharp/register.js')
      break
    case 'graphql':
      await import('@monaco-langs/graphql/register.js')
      break
    case 'handlebars':
      await import('@monaco-langs/handlebars/register.js')
      break
    case 'hcl':
      await import('@monaco-langs/hcl/register.js')
      break
    case 'julia':
      await import('@monaco-langs/julia/register.js')
      break
    case 'kotlin':
      await import('@monaco-langs/kotlin/register.js')
      break
    case 'less':
      await import('@monaco-langs/less/register.js')
      break
    case 'lexon':
      await import('@monaco-langs/lexon/register.js')
      break
    case 'liquid':
      await import('@monaco-langs/liquid/register.js')
      break
    case 'lua':
      await import('@monaco-langs/lua/register.js')
      break
    case 'm3':
      await import('@monaco-langs/m3/register.js')
      break
    case 'mdx':
      await import('@monaco-langs/mdx/register.js')
      break
    case 'mips':
      await import('@monaco-langs/mips/register.js')
      break
    case 'msdax':
      await import('@monaco-langs/msdax/register.js')
      break
    case 'mysql':
      await import('@monaco-langs/mysql/register.js')
      break
    case 'objective-c':
      await import('@monaco-langs/objective-c/register.js')
      break
    case 'pascal':
      await import('@monaco-langs/pascal/register.js')
      break
    case 'pascaligo':
      await import('@monaco-langs/pascaligo/register.js')
      break
    case 'perl':
      await import('@monaco-langs/perl/register.js')
      break
    case 'pgsql':
      await import('@monaco-langs/pgsql/register.js')
      break
    case 'pla':
      await import('@monaco-langs/pla/register.js')
      break
    case 'postiats':
      await import('@monaco-langs/postiats/register.js')
      break
    case 'powerquery':
      await import('@monaco-langs/powerquery/register.js')
      break
    case 'protobuf':
      await import('@monaco-langs/protobuf/register.js')
      break
    case 'pug':
      await import('@monaco-langs/pug/register.js')
      break
    case 'qsharp':
      await import('@monaco-langs/qsharp/register.js')
      break
    case 'r':
      await import('@monaco-langs/r/register.js')
      break
    case 'razor':
      await import('@monaco-langs/razor/register.js')
      break
    case 'redis':
      await import('@monaco-langs/redis/register.js')
      break
    case 'redshift':
      await import('@monaco-langs/redshift/register.js')
      break
    case 'restructuredtext':
      await import('@monaco-langs/restructuredtext/register.js')
      break
    case 'scala':
      await import('@monaco-langs/scala/register.js')
      break
    case 'scheme':
      await import('@monaco-langs/scheme/register.js')
      break
    case 'scss':
      await import('@monaco-langs/scss/register.js')
      break
    case 'solidity':
      await import('@monaco-langs/solidity/register.js')
      break
    case 'sophia':
      await import('@monaco-langs/sophia/register.js')
      break
    case 'sparql':
      await import('@monaco-langs/sparql/register.js')
      break
    case 'st':
      await import('@monaco-langs/st/register.js')
      break
    case 'swift':
      await import('@monaco-langs/swift/register.js')
      break
    case 'systemverilog':
      await import('@monaco-langs/systemverilog/register.js')
      break
    case 'tcl':
      await import('@monaco-langs/tcl/register.js')
      break
    case 'twig':
      await import('@monaco-langs/twig/register.js')
      break
    case 'typespec':
      await import('@monaco-langs/typespec/register.js')
      break
    case 'vb':
      await import('@monaco-langs/vb/register.js')
      break
    case 'wgsl':
      await import('@monaco-langs/wgsl/register.js')
      break
    default:
      return // 未知 ID 保持 plaintext，不报错
  }
  loadedLangs.add(lang)
}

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
  // 走轻量入口，避免 monaco-editor 主入口把 84 种语言一次性塞进主包
  const monacoEditor = await import('@monaco-core')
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

  // 语言按需注册：核心语言已静态导入，生僻语言在 ensureLanguage() 里加载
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
      scheduleYamlLint()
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

/** 切标签竞态保护：语言是异步加载的，快速切换时只认最后一次 */
let syncSeq = 0

/** v3.10.4：YAML 缩进与诊断状态，显示在编辑器右上角。 */
const yamlIndent = ref<YamlIndent | null>(null)
const yamlProblems = ref(0)
const isYaml = computed(() => {
  const t = store.activeTab
  return !!t && langOf(t.rel, t.text) === 'yaml'
})
let yamlTimer: any = null

/** 用 Monaco Marker 展示 YAML 诊断，并同步缩进设置。 */
function applyYamlDiagnostics(model: any, lang: string) {
  if (!monaco || !model) return
  if (lang !== 'yaml') {
    monaco.editor.setModelMarkers(model, 'cc-yaml', [])
    yamlIndent.value = null
    yamlProblems.value = 0
    editor?.updateOptions({ renderWhitespace: 'selection', tabSize: 4, insertSpaces: true })
    return
  }
  const text = model.getValue()
  const indent = detectIndent(text)
  yamlIndent.value = indent
  const diagnostics = lintYaml(text, indent.width)
  yamlProblems.value = diagnostics.filter((d) => d.severity !== 'info').length
  monaco.editor.setModelMarkers(
    model,
    'cc-yaml',
    diagnostics.map((d) => ({
      severity:
        d.severity === 'error'
          ? monaco.MarkerSeverity.Error
          : d.severity === 'warning'
            ? monaco.MarkerSeverity.Warning
            : monaco.MarkerSeverity.Info,
      message: d.message,
      startLineNumber: d.line + 1,
      startColumn: d.column + 1,
      endLineNumber: d.line + 1,
      endColumn: d.column + d.length + 1,
    })),
  )
  // 缩进可视化 + 按文件推断的 tabSize，让「间距」一眼可见
  editor?.updateOptions({
    renderWhitespace: 'all',
    tabSize: indent.width,
    insertSpaces: indent.style !== 'tab',
    guides: { indentation: true, highlightActiveIndentation: true },
  })
}

function scheduleYamlLint() {
  if (yamlTimer) clearTimeout(yamlTimer)
  yamlTimer = setTimeout(() => {
    yamlTimer = null
    if (!editor || !isYaml.value) {
      applyYamlDiagnostics(editor?.getModel(), 'plaintext')
      return
    }
    applyYamlDiagnostics(editor.getModel(), 'yaml')
  }, 220)
}

async function syncToEditor() {
  const seq = ++syncSeq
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
  const lang = langOf(t.rel, t.text)
  await ensureLanguage(lang)
  if (seq !== syncSeq || !editor) return // 期间用户切走了，别把旧内容写回去
  const model = editor.getModel()
  if (model) {
    suppressChange = true
    monaco?.editor.setModelLanguage(model, lang)
    if (editor.getValue() !== t.text) editor.setValue(t.text)
    editor.updateOptions({ readOnly: isReadonly(t.rel) })
    suppressChange = false
    applyYamlDiagnostics(model, lang)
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

watch(
  () => store.activeTabKey,
  async () => {
    if (!editor) await mountEditor()
    syncToEditor()
  },
)

watch(
  () => store.theme,
  (th) => {
    if (editor && monaco) monaco.editor.setTheme(monacoThemeOf(th))
  },
)
</script>

<template>
  <div class="cc-editor-wrap">
    <div v-show="!useFallback" ref="host" class="cc-monaco" />
    <div v-if="useFallback" class="cc-fallback">
      <el-alert type="info" :closable="false" show-icon :title="$t('editor.bigFile')" style="margin: 8px" />
      <pre class="cc-fallback-text">{{ store.activeTab?.text }}</pre>
    </div>
    <div v-if="loading" class="cc-loading">{{ $t('editor.loading') }}</div>
    <div v-if="isYaml && yamlIndent && !useFallback" class="cc-yaml-status">
      YAML · {{ yamlIndent.style === 'tab' ? 'Tab 缩进' : `空格 ×${yamlIndent.width}` }} ·
      {{ yamlProblems ? `${yamlProblems} 处提醒` : '无语法提醒' }}
    </div>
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

.cc-yaml-status {
  position: absolute;
  top: 6px;
  right: 18px;
  z-index: 4;
  padding: 2px 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: var(--el-bg-color-overlay, var(--el-bg-color));
  color: var(--el-text-color-secondary);
  font-size: 11px;
  pointer-events: none;
  opacity: 0.85;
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
