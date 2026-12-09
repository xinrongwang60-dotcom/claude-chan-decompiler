<script setup lang="ts">
/**
 * App.vue —— Claude 大小姐反编译工坊 · Vue 前端主界面
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代原 Swing MainFrame.java（约 4400 行）的界面骨架。
 * 布局：左文件树 / 中标签页+代码区 / 右 AI 面板（默认关闭，按需展开）。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { useAppStore, type TabItem } from '@/stores/app'
import FileTree from '@/components/FileTree.vue'
import ContentViewer from '@/components/ContentViewer.vue'
import { baseName, kindOfPath } from '@/utils/fileKind'
import AiPanel from '@/components/AiPanel.vue'
import FindReplaceDialog from '@/components/FindReplaceDialog.vue'
import SearchPanel from '@/components/SearchPanel.vue'
import NavPanel from '@/components/NavPanel.vue'
import SettingsDialog from '@/components/SettingsDialog.vue'
import EnginePanel from '@/components/EnginePanel.vue'
import HistoryPanel from '@/components/HistoryPanel.vue'
import PrintDialog from '@/components/PrintDialog.vue'
import SecurityAudit from '@/components/SecurityAudit.vue'
import ToastHost from '@/components/ToastHost.vue'
import { toast } from '@/composables/toast'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '@/api/client'

const store = useAppStore()
const { t } = useI18n()
const findDlg = ref(false)
const findMode = ref<'find' | 'replace'>('find')
const showSearch = ref(false)
const showNav = ref(false)
const dragging = ref(false)
const showSettings = ref(false)
const settingsTab = ref('ui')
const showHistory = ref(false)
/** v3.12.0：历史面板聚焦的当前文件绝对路径（独立打开的 doc: 标签有 sourcePath）。 */
const historyPath = computed(() => {
  const t = store.activeTab
  if (!t) return ''
  return t.sourcePath || (t.rel.startsWith('doc:') ? t.rel.slice(4) : '')
})
const showEngine = ref(false)
/** v3.11.0：统一打印中心 */
const showPrint = ref(false)
/** v3.17.0：一键安全审计面板 */
const showAudit = ref(false)
const showRecent = ref(false)
const recentList = ref<string[]>([])
const mainRef = useTemplateRef<HTMLElement>('mainRef')

/** wxr 2026-12-06：编码转换下拉选项。 */
const ENCODINGS = ['UTF-8', 'GBK', 'GB18030', 'UTF-16LE', 'UTF-16BE', 'ISO-8859-1']

/** wxr 2026-12-06：标签右键菜单状态（fixed 定位，坐标取鼠标位置）。 */
const tabMenu = ref({ visible: false, x: 0, y: 0, key: '' })
const tabMenuRef = useTemplateRef<HTMLElement>('tabMenuRef')
/** v3.10.6：打开大文件时的状态栏反馈，避免用户以为没反应。 */
const openingName = ref('')

/** v3.10.8：安装包自动更新状态（主进程常驻，前端只做展示与操作入口）。 */
interface UpdateState {
  status: 'idle' | 'unsupported' | 'checking' | 'available' | 'downloading'
  | 'downloaded' | 'installing' | 'not-available' | 'error'
  currentVersion: string
  availableVersion: string
  releaseDate: string
  releaseNotes: string
  percent: number
  transferred: number
  total: number
  bytesPerSecond: number
  manual: boolean
  message: string
  time: number
}
const updateState = ref<UpdateState>({
  status: 'idle',
  currentVersion: '',
  availableVersion: '',
  releaseDate: '',
  releaseNotes: '',
  percent: 0,
  transferred: 0,
  total: 0,
  bytesPerSecond: 0,
  manual: false,
  message: '',
  time: 0,
})
const updateDismissed = ref(false)
let unsubUpdate: (() => void) | null = null
/** v3.12.1：图标拖放启动的文件监听退订句柄。 */
let unsubOpenFiles: (() => void) | null = null

/**
 * v3.12.1：拉取主进程缓存的「图标拖放启动」文件并逐个打开。
 * 拉取模式避免首屏竞态：后端未就绪时主进程只会通知，前端 init 完再取。
 */
async function drainStartupFiles() {
  const w = window as any
  if (!w.ccElectron?.consumeOpenFiles) return
  try {
    const paths: string[] = await w.ccElectron.consumeOpenFiles()
    if (!paths || !paths.length) return
    // v3.13.1：逐个打开，目录与文件都交给 handleOpen 分流（目录→openProject）。
    let opened = 0
    for (const p of paths) {
      if (typeof p !== 'string' || !p) continue
      try { await handleOpen(p); opened++ } catch { /* 单个失败不影响其它 */ }
    }
    if (opened > 0) openingName.value = ''
  } catch { /* 拉取失败不影响正常使用 */ }
}

/**
 * v3.13.1：外部文件改动检测。
 * 轮询当前活动标签的磁盘 mtime/size，与打开时记录的基线比较；
 * 变化时提示用户重新加载。已提示过的标签不重复弹窗，直到内容被重载或再次保存。
 */
let extCheckTimer: number | null = null
const extWarned = new Set<string>()
let extChecking = false

async function checkExternalChange() {
  if (extChecking) return
  const tab = store.activeTab
  if (!tab || tab.dirty) return // 未保存的改动优先，交给用户自己处理
  extChecking = true
  try {
    if (!await store.checkDiskChanged(tab)) {
      extWarned.delete(tab.key)
      return
    }
    if (extWarned.has(tab.key)) return
    extWarned.add(tab.key)
    const name = tab.title
    const readonly = tab.kind !== 'text' && tab.kind !== 'binary'
    const message = readonly
      ? t('app.externalChangedReadonly', { name })
      : t('app.externalChanged', { name })
    try {
      await ElMessageBox.confirm(message, t('app.externalChangedTitle'), {
        type: 'warning',
        confirmButtonText: readonly ? t('app.externalReopen') : t('app.externalReload'),
        cancelButtonText: t('app.externalIgnore'),
        distinguishCancelAndClose: true,
      })
      const ok = await store.reloadFromDisk(tab)
      if (ok) toast.success(t('app.externalReloaded'), tab.title, { duration: 2200 })
      else toast.warning(t('app.externalReopenHint'), tab.title, { duration: 3000 })
    } catch (e) {
      if (e === 'cancel' || e === 'close') { /* 用户忽略，保留标记不再提示 */ }
    }
  } catch { /* 检测失败静默 */ } finally {
    extChecking = false
  }
}

/** v3.14.0：拖放监听提成具名函数，组件卸载时可正确移除，避免 window 级残留。 */
function onDragOver(e: DragEvent) {
  e.preventDefault()
  dragging.value = true
}
function onDragLeave(e: DragEvent) {
  if (e.target === document.documentElement) dragging.value = false
}
async function onDropFiles(e: DragEvent) {
  e.preventDefault()
  dragging.value = false
  const files = Array.from(e.dataTransfer?.files || [])
  // Electron 下 File 带 path 属性；浏览器下走 webUtils。逐个解析真实路径。
  const paths: string[] = []
  for (const f of files) {
    const p = await filePathOf(f)
    if (p && !paths.includes(p)) paths.push(p)
  }
  if (!paths.length) return
  // 批量拖入——多个文件逐个打开；单个失败不影响其它，最后汇总提示。
  let ok = 0
  let failed = 0
  for (const p of paths) {
    try { await handleOpen(p); ok++ } catch { failed++ }
  }
  if (paths.length > 1) {
    const summary = t('app.bulkOpenResult', { ok, failed })
    if (failed) toast.warning(t('app.bulkOpenTitle'), summary, { duration: 3000 })
    else toast.success(t('app.bulkOpenTitle'), summary, { duration: 2800 })
  }
}

function startExternalCheck() {
  if (extCheckTimer != null) return
  // v3.14.0：只给当前活动标签建基线，其余标签切到时由 checkDiskChanged 惰性建立，
  // 避免一次打开几十个标签就并发几十个 stat 请求拖慢启动。
  if (store.activeTab) void store.attachDiskStat(store.activeTab)
  extCheckTimer = window.setInterval(() => { void checkExternalChange() }, 4000)
  window.addEventListener('focus', onWindowFocus)
}
function onWindowFocus() { void checkExternalChange() }
function stopExternalCheck() {
  if (extCheckTimer != null) { window.clearInterval(extCheckTimer); extCheckTimer = null }
  window.removeEventListener('focus', onWindowFocus)
  extWarned.clear()
}

const updateProgress = computed(() =>
  Math.max(0, Math.min(100, Math.round(updateState.value.percent || 0))),
)
const updateCardVisible = computed(() => {
  const st = updateState.value
  const s = st.status
  // 后台检查失败（网络不通等）不打扰用户；只有手动检查失败才显示错误卡。
  const errorVisible = s === 'error' && st.manual
  return !updateDismissed.value
    && (s === 'available' || s === 'downloading' || s === 'downloaded'
      || s === 'installing' || errorVisible)
})
const updateTitle = computed(() => {
  const s = updateState.value
  if (s.status === 'available') return t('app.updateFound', { version: s.availableVersion })
  if (s.status === 'downloading') return t('app.updateDownloading', { percent: updateProgress.value })
  if (s.status === 'downloaded') return t('app.updateReady', { version: s.availableVersion })
  if (s.status === 'installing') return t('app.updateInstalling')
  if (s.status === 'error') return t('app.updateErrorTitle')
  return ''
})
const updateDetail = computed(() => {
  const s = updateState.value
  if (s.status === 'error') return s.message || t('app.updateErrorTitle')
  if (s.status === 'available') return t('app.updateFoundDetail')
  if (s.status === 'downloaded') return t('app.updateReadyDetail')
  return ''
})

const dirtyLabel = computed(() => {
  const n = store.dirtyCount
  return n > 0 ? ` (${n} 个未保存)` : ''
})

/** 状态栏显示当前文件的完整路径；没有独立文件时回退到工程路径。 */
const statusPath = computed(() => {
  const t = store.activeTab
  if (t) return tabPathOf(t).display || store.inputPath || ''
  return store.inputPath || ''
})

/** 办公/媒体是只读预览，编码下拉对它们没有意义。 */
const showEncoding = computed(() => {
  const t = store.activeTab
  return !!t && (t.kind === 'text' || t.kind === 'binary') && !t.binary
})

/**
 * v3.9.0 wxr：右上角文件统计。
 * 性能约定：原始大小取后端返回的字节数（不重复读磁盘）；
 * 行数和字符数只在「切标签 / 停止输入 350ms 后」算一次，绝不在每次按键时全量扫文本。
 */
interface FileStat {
  key: string
  sizeBytes: number
  lines: number
  chars: number
  textLen: number
  stamp: string
}
const statCache = new Map<string, FileStat>()
const fileStat = ref<FileStat | null>(null)
let statTimer = 0

/**
 * v3.17.0：审计目标。
 * 优先审计「当前标签对应的真实文件」（独立文件 / 压缩包 / 办公文档），
 * 否则审计当前打开的工程包；都没有则交给后端报错提示。
 */
const auditTarget = computed<{ path?: string; rel?: string } | undefined>(() => {
  const t = store.activeTab
  if (t?.sourcePath) return { path: t.sourcePath }
  if (t?.rel && !t.rel.startsWith('doc:') && !t.rel.startsWith('archive:') && !t.rel.startsWith('bin:'))
    return { rel: t.rel }
  if (store.inputPath) return { path: store.inputPath }
  return undefined
})

function textStamp(s: string): string {
  const n = s.length
  return n + ':' + (n ? s.charCodeAt(0) : 0) + ':' + (n ? s.charCodeAt(n - 1) : 0)
}

function countLines(s: string): number {
  if (!s) return 0
  let n = 1
  for (let i = 0; i < s.length; i++) if (s.charCodeAt(i) === 10) n++
  return n
}

function statOf(t: any): FileStat | null {
  if (!t) return null
  const size = t.sizeBytes || 0
  const stamp = textStamp(t.text || '')
  const hit = statCache.get(t.key)
  if (hit && hit.stamp === stamp && hit.sizeBytes === size) return hit
  const s: FileStat = {
    key: t.key,
    sizeBytes: size,
    lines: countLines(t.text || ''),
    chars: (t.text || '').length,
    textLen: (t.text || '').length,
    stamp,
  }
  statCache.set(t.key, s)
  return s
}

function refreshStat() {
  clearTimeout(statTimer)
  fileStat.value = statOf(store.activeTab)
}

watch(() => store.activeTabKey, refreshStat)
watch(() => store.activeTab?.text, () => {
  clearTimeout(statTimer)
  statTimer = window.setTimeout(refreshStat, 350)
})
watch(() => [store.activeTab?.sizeBytes, store.activeTab?.encoding], refreshStat)

function fmtSize(n: number): string {
  if (!n || n < 0) return '—'
  if (n >= 1048576) return (n / 1048576).toFixed(2) + ' MB'
  if (n >= 1024) return (n / 1024).toFixed(1) + ' KB'
  return n + ' B'
}
function fmtCount(n: number): string {
  if (n >= 100000000) return (n / 100000000).toFixed(1) + '亿'
  if (n >= 10000) return (n / 10000).toFixed(1) + '万'
  return String(n)
}
const statTitle = computed(() => {
  const t = store.activeTab
  const s = fileStat.value
  if (!t || !s) return '当前文件统计'
  const kindLine = t.kind === 'office' ? '办公文档（结构化只读预览）'
    : t.kind === 'image' || t.kind === 'audio' || t.kind === 'video'
      ? '媒体文件（' + (t.mime || '流式预览') + '）' : '文本'
  const lines = [
    '文件：' + t.title,
    '类型：' + kindLine,
    '原始大小：' + fmtSize(s.sizeBytes) + '（' + s.sizeBytes.toLocaleString() + ' 字节）',
    '文本长度：' + s.chars.toLocaleString() + ' 字符',
    '行数：' + s.lines.toLocaleString(),
    '编码：' + (t.encoding || 'UTF-8'),
    t.dirty ? '状态：有未保存修改' : '状态：已保存',
    t.rel.startsWith('doc:')
      ? '来源：独立打开的本地文件'
      : '工程：' + store.classCount + ' 个 class / ' + store.tree.length + ' 个文件',
  ]
  return lines.join('\n')
})

/**
 * wxr 2026-12-06：主题落到根节点。
 * Element Plus 的暗色变量挂在 html.dark 上；浅色是默认变量，移除 dark 即可。
 * aurora 仍按深色处理（它是深色变体）。
 */
function applyThemeClass(th: string) {
  const root = document.documentElement
  const dark = th !== 'light'
  root.classList.toggle('dark', dark)
  // wxr 2026-12-06：极光主题独立配色（深蓝底 + 青色主色），不再等同深色
  root.classList.toggle('theme-aurora', th === 'aurora')
  root.style.colorScheme = dark ? 'dark' : 'light'
}

watch(() => store.theme, applyThemeClass, { immediate: true })

onMounted(async () => {
  await store.init()
  // v3.12.1：拖文件到软件图标启动——先取冷启动缓存的文件，再监听运行中再次拖入。
  void drainStartupFiles()
  const w = window as any
  if (w.ccElectron?.onOpenFilesAvailable) {
    unsubOpenFiles = w.ccElectron.onOpenFilesAvailable(() => { void drainStartupFiles() })
  }
  // v3.10.8：更新状态由主进程持有，页面加载后补一次，避免错过启动期事件。
  void initUpdateBridge()
  // v3.13.1：启动外部文件改动检测（定时 + 窗口聚焦）。
  startExternalCheck()
  window.addEventListener('dragover', onDragOver)
  window.addEventListener('dragleave', onDragLeave)
  window.addEventListener('drop', onDropFiles)
  // v3.8.0 wxr：全局快捷键（与 Swing 侧保持一致）
  window.addEventListener('keydown', onGlobalKey)
  // wxr 2026-12-06：点击空白 / Esc 关闭标签右键菜单
  window.addEventListener('mousedown', onDocMouseDown)
  window.addEventListener('keydown', onDocKeyDown)
  window.addEventListener('blur', closeTabMenu)
  window.addEventListener('cc-open-settings', onOpenSettingsEvent)
})

onBeforeUnmount(() => {
  if (unsubUpdate) {
    try { unsubUpdate() } catch { /* ignore */ }
    unsubUpdate = null
  }
  if (unsubOpenFiles) {
    try { unsubOpenFiles() } catch { /* ignore */ }
    unsubOpenFiles = null
  }
  window.removeEventListener('mousedown', onDocMouseDown)
  window.removeEventListener('keydown', onDocKeyDown)
  window.removeEventListener('keydown', onGlobalKey)
  window.removeEventListener('blur', closeTabMenu)
  window.removeEventListener('cc-open-settings', onOpenSettingsEvent)
  window.removeEventListener('dragover', onDragOver)
  window.removeEventListener('dragleave', onDragLeave)
  window.removeEventListener('drop', onDropFiles)
  stopExternalCheck()
  clearTimeout(statTimer)
  statCache.clear()
})

/**
 * 取拖入文件的绝对路径。
 * Electron ≥32 起 File.path 被移除，需用 webUtils.getPathForFile；
 * 浏览器环境拿不到路径，返回空串。
 */
async function filePathOf(f: File | undefined | null): Promise<string> {
  if (!f) return ''
  const w = window as any
  if (w.ccElectron && w.ccElectron.pathForFile) {
    try {
      return String(w.ccElectron.pathForFile(f) || '')
    } catch {
      return ''
    }
  }
  return (f as any).path ? String((f as any).path) : ''
}

/** 给打开提示加上可读的类型，不用每次都显示冷冰冰的文件名。 */
function kindName(kind: string): string {
  if (kind === 'office') return '办公文档'
  if (kind === 'image') return '图片'
  if (kind === 'audio') return '音频'
  if (kind === 'video') return '视频'
  if (kind === 'pdf') return 'PDF'
  if (kind === 'archive') return '压缩包'
  if (kind === 'text') return '文本'
  if (kind === 'class') return 'Java class'
  if (kind === 'dex') return 'Android dex'
  if (kind === 'binary') return '二进制 (十六进制)'
  return '工程'
}

/** 独立文件标签是否已经在标签栏里（避免重复打开还提示“已打开”）。 */
function isStandaloneOpen(path: string): boolean {
  return store.tabs.some((x) => x.rel === 'doc:' + path)
}

/** v3.12.0：打开即备份原版（幂等），失败不影响打开本身。 */
async function backupOriginOnOpen(path: string) {
  try { await api.historyOpen(path) } catch { /* 历史备份失败不能挡住打开 */ }
}

/** 统一打开反馈：新开 / 复用区分开，带动画通知卡；可点「定位」在文件管理器显示。 */
function notifyOpened(name: string, label = '', reused = false, fullPath = '') {
  const suffix = label ? `${label} · ` : ''
  const w = window as any
  const canLocate = !!fullPath && !!w.ccElectron?.showItemInFolder
  const action = canLocate ? { label: t('app.openLocation'), run: () => w.ccElectron.showItemInFolder(fullPath) } : undefined
  if (reused) toast.info(t('app.openedReusedTitle'), name, { duration: 2400, action })
  else toast.success(t('app.openedTitle'), suffix + name, { duration: 3200, action })
}

/** 统一关闭反馈：单文件显示名字，批量显示数量。 */
function notifyClosed(names: string[]) {
  if (!names.length) return
  if (names.length === 1) toast.info(t('app.closedTitle'), names[0], { duration: 2000 })
  else toast.info(t('app.closedTitle'), t('app.closedMany', { n: names.length }), { duration: 2000 })
}

/** v3.16.0：一键加载内置示例工程，让新用户点一下就跑通反编译。 */
async function openDemo() {
  const w = window as any
  try {
    const p: string | null = await w.ccElectron?.getDemoFile?.()
    if (p) {
      await handleOpen(p)
      return
    }
    toast.info(t('app.demoUnavailableTitle'), t('app.demoUnavailableSub'))
  } catch (e: any) {
    toast.warning(t('app.demoUnavailableTitle'), String(e?.message || e))
  }
}

/** 打开文件/工程（Electron 下能拿到真实路径，浏览器下退化提示）。 */
/** v3.9.0 wxr：办公文档 / 图片 / 音视频 / 普通文本都不进"解包工程"流程 */
async function handleOpen(path: string) {
  const base = baseName(path)
  const kind = kindOfPath(path)
  openingName.value = t('app.opening', { name: base })
  // v3.12.0：打开即备份原版，异步进行，不阻塞 UI。
  void backupOriginOnOpen(path)
  // v3.11.1：扩展名只是线索，魔数才是事实。PDF / 压缩包 / 字节码伪装成 .txt
  // 时也必须走正确链路，不能让后端 readDocument 把二进制吐成乱码。
  let preSniff: any = null
  if (kind === 'text' || kind === 'other') {
    try {
      preSniff = await api.sniffFile(path)
      const sk = preSniff && preSniff.kind
      if (sk === 'pdf' || sk === 'archive' || sk === 'class' || sk === 'dex') {
        const reused = isStandaloneOpen(path)
        try {
          if (sk === 'pdf') await store.openMedia(path)
          else if (sk === 'archive') await store.openArchive(path)
          else await store.openProject(path)
          notifyOpened(base, kindName(sk === 'pdf' ? 'pdf' : sk === 'archive' ? 'archive' : 'binary'), reused, path)
        } catch (e: any) {
          ElMessage.error(e?.message || String(e))
        }
        return
      }
      // v3.13.0：无法归入 PDF/压缩包/class 的原生二进制（dll/exe/so...）
      // 走十六进制查看器，而不是报「不能打开」或当文本吐乱码。
      if (preSniff && preSniff.binary && (sk === 'binary' || sk === 'other')) {
        const reused = isStandaloneOpen(path)
        try {
          await store.openBinary(path, preSniff.size || 0)
          notifyOpened(base, '二进制', reused, path)
        } catch (e: any) {
          ElMessage.error(e?.message || String(e))
        }
        return
      }
    } catch {
      // 嗅探失败时继续走原扩展名链路，不让一次探测失败挡住正常打开
    }
  }
  try {
    if (kind === 'office' || kind === 'image' || kind === 'audio' || kind === 'video'
        || kind === 'pdf' || kind === 'text' || kind === 'archive' || kind === 'binary') {
      const reused = isStandaloneOpen(path)
      try {
        if (kind === 'office') await store.openOffice(path)
        else if (kind === 'archive') await store.openArchive(path)
        // v3.10.6 修复：PDF 必须走媒体流式预览，不能当普通文本读。
        else if (kind === 'image' || kind === 'audio' || kind === 'video' || kind === 'pdf') await store.openMedia(path)
        // v3.13.0：原生二进制走十六进制查看器
        else if (kind === 'binary') await store.openBinary(path)
        else await store.openTextDocument(path)
        notifyOpened(base, kindName(kind), reused, path)
      } catch (e: any) {
        ElMessage.error(e?.message || String(e))
      }
      return
    }
    // v3.10.2 wxr：无扩展名 / 生僻扩展名文件先按内容嗅探，
    // 文本（代码、XML、JSON 等）直接进编辑器并按识别到的语言高亮。
    if (kind === 'other') {
      try {
        const sniff = preSniff || await api.sniffFile(path)
        if (!sniff.binary && sniff.kind === 'text') {
          const reused = isStandaloneOpen(path)
          try {
            await store.openTextDocument(path)
            const label = sniff.label && sniff.label !== '纯文本' ? sniff.label : '文本'
            notifyOpened(base, label, reused, path)
          } catch (e: any) {
            ElMessage.error(e?.message || String(e))
          }
          return
        }
      } catch {
        // 嗅探失败时保持原有工程链路，不影响 jar/class 等文件
      }
    }
    try {
      const r: any = await store.openProject(path)
      let label = '工程'
      // wxr 2026-12-06：单文件工程直接把内容显示出来，避免用户以为没操作。
      if (r && r.fileCount === 1) {
        try {
          const tr = await api.tree()
          const first = tr.files && tr.files[0]
          if (first) {
            await store.openFile(first.path)
            label = '工程（已自动显示内容）'
          }
        } catch {
          /* 单文件打不开时保留文件树，不额外报错 */
        }
      }
      notifyOpened(base, label, false, path)
    } catch (e: any) {
      ElMessage.error(e?.message || String(e))
    }
  } finally {
    openingName.value = ''
  }
}

/**
 * 全局快捷键。
 * Ctrl+F 查找 / Ctrl+H 替换 / Ctrl+G 跳行 / F12 跳定义 / Ctrl+S 保存全部
 * 注意：输入框里按 Ctrl+F 之类仍应生效（用户明确要求过"Ctrl+F/H 没反应"）。
 */
function onGlobalKey(e: KeyboardEvent) {
  const ctrl = e.ctrlKey || e.metaKey
  if (ctrl && e.key.toLowerCase() === 'f') {
    e.preventDefault()
    openFind('find')
  } else if (ctrl && e.key.toLowerCase() === 'h') {
    e.preventDefault()
    openFind('replace')
  } else if (ctrl && e.key.toLowerCase() === 'g') {
    e.preventDefault()
    promptGoto()
  } else if (ctrl && e.key.toLowerCase() === 's') {
    e.preventDefault()
    if (e.shiftKey) saveAsActive()
    else if (e.altKey) saveAll()
    else saveActive()
  } else if (ctrl && e.shiftKey && e.key.toLowerCase() === 'a') {
    // v3.17.0：Ctrl+Shift+A 一键安全审计
    e.preventDefault()
    openAudit()
  } else if (ctrl && e.key.toLowerCase() === 'p') {
    // v3.11.0：Ctrl+P 打开应用内打印中心，不再走浏览器默认打印。
    e.preventDefault()
    openPrint()
  } else if (ctrl && e.key.toLowerCase() === 'w') {
    e.preventDefault()
    closeActive()
  } else if (e.key === 'F12') {
    e.preventDefault()
    showNav.value = !showNav.value
  }
}

/** 跳转到指定行。 */
function promptGoto() {
  const curTab = store.activeTab
  if (!curTab) {
    toast.warning(t('app.toastHint'), '请先打开一个文件')
    return
  }
  ElMessageBox.prompt('行号', '跳转到行', { inputValue: '1' })
    .then(({ value }) => {
      const n = parseInt(String(value).trim(), 10)
      if (!n || n < 1) {
        toast.warning(t('app.toastHint'), '行号无效')
        return
      }
      // 用户明确输入了行号，直接跳；旧版多绕一次 navLine 且取 min，反而跳回顶部
      window.dispatchEvent(new CustomEvent('cc-goto-line', { detail: { line: n } }))
      toast.info(t('app.jumpTitle'), t('app.jumpDetail', { n }), { duration: 1800 })
    })
    .catch(() => {
      /* 用户取消 */
    })
}

function openFind(mode: 'find' | 'replace') {
  findMode.value = mode
  findDlg.value = true
}

/** 菜单命令分发。 */
async function onMenu(cmd: string) {
  switch (cmd) {
    case 'openFile':
      pickOpen('file')
      break
    case 'openFolder':
      pickOpen('folder')
      break
    case 'open':
      // 兼容旧命令
      pickOpen('file')
      break
    case 'save':
      saveActive()
      break
    case 'saveAll':
      saveAll()
      break
    case 'saveAs':
      saveAsActive()
      break
    case 'recent':
      openRecent()
      break
    case 'copyPath':
      copyActivePath()
      break
    case 'openLocation':
      revealActiveFile()
      break
    case 'print':
      openPrint()
      break
    case 'closeFile':
      closeActive()
      break
    case 'closeAll':
      await closeTabsWithFeedback(store.tabs.map((x) => x.key), '没有打开的文件')
      break
    case 'quit':
      quitApp()
      break
    case 'find':
      openFind('find')
      break
    case 'replace':
      openFind('replace')
      break
    case 'search':
      showSearch.value = !showSearch.value
      break
    case 'nav':
      showNav.value = !showNav.value
      break
    case 'history':
      showHistory.value = !showHistory.value
      break
    case 'engine':
      showEngine.value = !showEngine.value
      break
    case 'decompileAll':
      decompileAll(false)
      break
    case 'decompileRefresh':
      decompileAll(true)
      break
    case 'audit':
      openAudit()
      break
    case 'export':
      doExport()
      break
    case 'settings':
      openSettings('ui')
      break
    case 'usage':
      openSettings('help')
      break
    case 'about':
      openSettings('about')
      break
    case 'checkUpdate':
      checkUpdates(true)
      break
    case 'viewSearch':
      showSearch.value = !showSearch.value
      break
    case 'viewNav':
      showNav.value = !showNav.value
      break
    case 'viewHistory':
      showHistory.value = !showHistory.value
      break
    case 'zoomIn':
      zoomUi(1)
      break
    case 'zoomOut':
      zoomUi(-1)
      break
    case 'zoomReset':
      zoomUi('reset')
      break
    case 'toggleAi':
      store.toggleAi()
      break
    case 'themeLight':
      onThemePick('light')
      break
    case 'themeDark':
      onThemePick('dark')
      break
    case 'themeAurora':
      onThemePick('aurora')
      break
  }
}

/** 打开设置中心并定位到指定页签。 */
function openSettings(tab: string) {
  settingsTab.value = tab
  showSettings.value = true
}

/** AI 面板「去设置」按钮走这个全局事件，避免子组件反向持有设置弹窗状态。 */
function onOpenSettingsEvent(e: Event) {
  openSettings((e as CustomEvent).detail || 'ui')
}

/** 视图菜单字号缩放：10~22，与设置中心一致，顺手持久化。 */
async function zoomUi(delta: number | 'reset') {
  const next = delta === 'reset' ? 13 : Math.max(10, Math.min(22, store.fontSize + delta))
  if (next === store.fontSize) return
  store.fontSize = next
  try {
    await api.setConfig({ fontSize: next })
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 顶栏主题切换：立即生效并持久化到后端配置。 */
async function onThemePick(th: string) {
  if (th !== 'light' && th !== 'dark' && th !== 'aurora') return
  const old = store.theme
  store.theme = th
  try {
    await api.setConfig({ theme: th })
    toast.success(t('app.themeTitle'), t('app.theme' + th.charAt(0).toUpperCase() + th.slice(1)), { duration: 2000 })
  } catch (e: any) {
    store.theme = old
    ElMessage.error(e?.message || String(e))
  }
}

/** 切换当前文件编码：重新按新编码读取（未保存修改先确认）。 */
async function onEncodingChange(enc: string) {
  const tab = store.activeTab
  if (!tab || tab.binary || tab.encoding === enc) return
  if (tab.dirty) {
    try {
      await ElMessageBox.confirm(
        t('app.encodingDirtyMsg'),
        t('app.encoding'),
        { type: 'warning', confirmButtonText: t('app.closeConfirm'), cancelButtonText: t('app.cancel') },
      )
    } catch {
      return
    }
  }
  try {
    await store.reloadEncoding(enc)
    toast.success(t('app.encodingTitle'), enc, { duration: 2000 })
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 导出 Gradle 工程。 */
async function doExport() {
  if (!store.hasProject) {
    toast.warning(t('app.toastHint'), '请先打开工程')
    return
  }
  try {
    const { value } = await ElMessageBox.prompt('导出目录（绝对路径）', '导出 Gradle 工程', {
      inputValue: 'D:\\out-project',
      inputPlaceholder: 'D:\\out-project',
    })
    if (!value) return
    const r = await api.exportGradle(value.trim())
    toast.success(t('app.exportTitle'), t('app.exportDetail', { dir: r.dir, n: r.deps.length }), { duration: 3200 })
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(e?.message || String(e))
  }
}

/** 打开文件 / 文件夹（Electron 弹窗；openFile 与 openDirectory 不能同设）。 */
async function pickOpen(kind: 'file' | 'folder') {
  const w = window as any
  const fn = kind === 'folder' ? w.ccElectron?.pickFolder : w.ccElectron?.pickFile
  if (fn) {
    const p = await fn()
    if (p) await handleOpen(p)
    return
  }
  toast.info(t('app.toastHint'), '请直接把文件拖进窗口')
}

/** 单个/批量关闭前的未保存确认；把具体文件名列出来，别只说“有 N 个”。 */
async function confirmClose(keys: string[]): Promise<boolean> {
  const dirtyTabs = store.tabs.filter((t) => keys.includes(t.key) && t.dirty)
  if (!dirtyTabs.length) return true
  const shown = dirtyTabs.slice(0, 3).map((x) => x.title).join('、')
  const names = dirtyTabs.length > 3 ? `${shown} 等 ${dirtyTabs.length} 个文件` : shown
  try {
    await ElMessageBox.confirm(
      t('app.closeDirtyDetail', { names, n: dirtyTabs.length }),
      t('app.closeDirtyTitle'),
      { type: 'warning', confirmButtonText: t('app.closeConfirm'), cancelButtonText: t('app.cancel') },
    )
    return true
  } catch {
    return false
  }
}

/** 统一关闭流程：确认 → 关闭 → 轻量提示。 */
async function closeTabsWithFeedback(keys: string[], emptyHint = '') {
  const targets = store.tabs.filter((t) => keys.includes(t.key))
  if (!targets.length) {
    if (emptyHint) toast.info(t('app.toastHint'), emptyHint)
    return
  }
  if (!(await confirmClose(keys))) return
  // v3.12.0：一次「打开→修改→关闭」落成一个编辑版本（含未保存内容）
  for (const t of targets) {
    if (!t.dirty) continue
    const p = t.sourcePath || (t.rel.startsWith('doc:') ? t.rel.slice(4) : '')
    if (!p) continue
    try { await api.historySession(p, t.text, '关闭时自动留版') } catch { /* 留版失败不挡关闭 */ }
  }
  store.closeTabs(keys)
  notifyClosed(targets.map((t) => t.title))
}

/** el-tabs 的 × 关闭（单标签）。 */
async function onTabRemove(key: string) {
  await closeTabsWithFeedback([key])
}

/** 标签右键菜单：定位并记录被右键的标签。 */
function onTabsContextMenu(e: MouseEvent) {
  const el = e.target as HTMLElement
  const item = el.closest('.el-tabs__item') as HTMLElement | null
  if (!item || !item.closest('.cc-tabs')) return
  const root = mainRef.value
  if (!root) return
  const items = Array.from(root.querySelectorAll('.cc-tabs .el-tabs__item'))
  const idx = items.indexOf(item)
  const tab = store.tabs[idx]
  if (!tab) return
  e.preventDefault()
  e.stopPropagation()
  tabMenu.value = { visible: true, x: e.clientX, y: e.clientY, key: tab.key }
  nextTick(() => {
    const box = tabMenuRef.value
    if (!box) return
    const r = box.getBoundingClientRect()
    let x = tabMenu.value.x
    let y = tabMenu.value.y
    if (x + r.width > window.innerWidth - 8) x = window.innerWidth - r.width - 8
    if (y + r.height > window.innerHeight - 8) y = window.innerHeight - r.height - 8
    tabMenu.value = { ...tabMenu.value, x: Math.max(8, x), y: Math.max(8, y) }
  })
}

function closeTabMenu() {
  if (tabMenu.value.visible) tabMenu.value = { ...tabMenu.value, visible: false }
}

function onDocMouseDown(e: MouseEvent) {
  if (!tabMenu.value.visible) return
  const box = tabMenuRef.value
  if (box && box.contains(e.target as Node)) return
  closeTabMenu()
}

function onDocKeyDown(e: KeyboardEvent) {
  if (e.key === 'Escape') closeTabMenu()
}

const tabMenuIndex = computed(() => store.tabs.findIndex((x) => x.key === tabMenu.value.key))
const tabMenuTab = computed(() => store.tabs.find((x) => x.key === tabMenu.value.key) || null)
const tabMenuPath = computed(() => (tabMenuTab.value ? tabPathOf(tabMenuTab.value).display : ''))
const tabMenuLocatePath = computed(() => (tabMenuTab.value ? tabPathOf(tabMenuTab.value).locate : ''))

/** 判断字符串是否已经是绝对路径（Windows 盘符 / UNC / POSIX）。 */
function isAbsolutePath(p: string): boolean {
  return /^[A-Za-z]:[\\/]/.test(p) || p.startsWith('\\\\') || p.startsWith('/')
}

/** 拼接工程根目录与相对路径，保留原路径的分隔符风格。 */
function joinPath(root: string, rel: string): string {
  if (!root) return ''
  if (isAbsolutePath(rel)) return rel
  const sep = root.includes('\\') && !root.includes('/') ? '\\' : '/'
  return root.replace(/[\\/]+$/, '') + sep + rel.replace(/^[\\/]+/, '')
}

/**
 * 取标签对应的本地路径。
 * - 独立打开的文件 / 办公 / 媒体 / 压缩包：sourcePath 就是磁盘路径；
 * - 工程内文件：inputPath + rel；
 * - 压缩包内条目：复制用「压缩包!条目」，定位仍选中外层压缩包。
 */
function tabPathOf(tab: TabItem): { display: string; locate: string } {
  if (tab.sourcePath) return { display: tab.sourcePath, locate: tab.sourcePath }
  if (tab.archive?.path) return { display: tab.archive.path, locate: tab.archive.path }
  if (tab.rel.startsWith('archive:')) {
    const rest = tab.rel.slice('archive:'.length)
    const container = rest.split('!')[0] || ''
    const tail = rest.slice(container.length + 1)
    return { display: container + (tail ? '!' + tail : ''), locate: container }
  }
  const rel = tab.rel.startsWith('doc:') ? tab.rel.slice(4) : tab.rel
  const full = joinPath(store.inputPath || '', rel)
  return { display: full, locate: full }
}

/** 剪贴板写入：优先 Electron 主进程，浏览器再退到 Clipboard API / execCommand。 */
async function copyText(text: string): Promise<boolean> {
  const w = window as any
  if (w.ccElectron?.copyText) {
    try { return !!(await w.ccElectron.copyText(text)) } catch { return false }
  }
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch {
    try {
      const ta = document.createElement('textarea')
      ta.value = text
      ta.style.position = 'fixed'
      ta.style.opacity = '0'
      document.body.appendChild(ta)
      ta.select()
      const ok = document.execCommand('copy')
      document.body.removeChild(ta)
      return ok
    } catch {
      return false
    }
  }
}

/** 复制指定标签的完整路径。 */
async function copyPathOf(key: string) {
  const tab = store.tabs.find((x) => x.key === key) || store.activeTab
  if (!tab) {
    toast.warning(t('app.toastHint'), '请先打开一个文件')
    return
  }
  const p = tabPathOf(tab).display
  if (!p) {
    toast.warning(t('app.toastHint'), '当前文件没有本地路径')
    return
  }
  const ok = await copyText(p)
  if (ok) toast.success(t('app.copiedTitle'), p, { duration: 3000, copyable: true })
  else toast.error(t('app.copyFailedTitle'), p, { duration: 4000 })
}

/** 在系统文件管理器中定位并选中文件。 */
async function revealPathOf(key: string) {
  const tab = store.tabs.find((x) => x.key === key) || store.activeTab
  if (!tab) {
    toast.warning(t('app.toastHint'), '请先打开一个文件')
    return
  }
  const p = tabPathOf(tab).locate
  if (!p) {
    toast.warning(t('app.toastHint'), '当前文件没有本地路径')
    return
  }
  const w = window as any
  if (w.ccElectron?.showItemInFolder) {
    const ok = await w.ccElectron.showItemInFolder(p)
    if (ok) toast.success(t('app.locateTitle'), p, { duration: 2600 })
    else toast.error(t('app.locateFailedTitle'), p, { duration: 4000 })
    return
  }
  // 浏览器模式没有系统文件管理器权限，至少把路径复制出来。
  const copied = await copyText(p)
  toast.info(t('app.locateFallbackTitle'), p, { duration: 3200, copyable: copied })
}

/** 对当前活动文件复制路径 / 定位。 */
function copyActivePath() {
  copyPathOf(store.activeTabKey)
}
function revealActiveFile() {
  revealPathOf(store.activeTabKey)
}

/** 执行右键菜单动作。 */
async function onTabMenu(action: 'close' | 'others' | 'left' | 'right' | 'all' | 'copyPath' | 'openLocation') {
  const key = tabMenu.value.key
  const idx = tabMenuIndex.value
  closeTabMenu()
  if (action === 'copyPath') {
    await copyPathOf(key)
    return
  }
  if (action === 'openLocation') {
    await revealPathOf(key)
    return
  }
  if (idx < 0) return
  let keys: string[] = []
  if (action === 'close') keys = [key]
  else if (action === 'others') keys = store.tabs.filter((x) => x.key !== key).map((x) => x.key)
  else if (action === 'left') keys = store.tabs.slice(0, idx).map((x) => x.key)
  else if (action === 'right') keys = store.tabs.slice(idx + 1).map((x) => x.key)
  else if (action === 'all') keys = store.tabs.map((x) => x.key)
  if (!keys.length) {
    toast.info(t('app.toastHint'), '没有可关闭的文件')
    return
  }
  await closeTabsWithFeedback(keys)
}

async function saveAll() {
  try {
    await store.saveAll()
    toast.success(t('app.saveTitle'), t('app.saveAllDetail'), { duration: 2200 })
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 保存当前文件。 */
async function saveActive() {
  const tab = store.activeTab
  if (!tab) {
    toast.info(t('app.toastHint'), '请先打开一个文件')
    return
  }
  try {
    await store.saveTab(tab.key)
    toast.success(t('app.saveTitle'), tab.title, { duration: 2200 })
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 另存为：选目标路径后复制当前文件（按当前编码转换）。 */
async function saveAsActive() {
  const tab = store.activeTab
  if (!tab) {
    toast.info(t('app.toastHint'), '请先打开一个文件')
    return
  }
  const w = window as any
  if (!w.ccElectron?.saveFile) {
    toast.info(t('app.toastHint'), '当前环境不支持另存为')
    return
  }
  const dest = await w.ccElectron.saveFile(tab.title)
  if (!dest) return
  try {
    await api.saveAs(tab.rel, dest, tab.encoding)
    toast.success(t('app.saveAsTitle'), dest, { duration: 3000, copyable: true })
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 关闭当前文件标签。 */
async function closeActive() {
  const tab = store.activeTab
  if (!tab) {
    toast.info(t('app.toastHint'), '没有打开的文件')
    return
  }
  await closeTabsWithFeedback([tab.key])
}

/** 退出应用。 */
/** v3.10.8：接收主进程自动更新事件。只在状态切换时重新展开提示，避免反复打扰。 */
function applyUpdateState(s: UpdateState | null) {
  if (!s) return
  const prev = updateState.value.status
  updateState.value = Object.assign({}, updateState.value, s)
  if (prev !== s.status) updateDismissed.value = false
  if (s.manual && s.status === 'not-available') {
    toast.success(t('app.checkUpdate'), t('app.updateNoAvailable'))
  }
  if (s.manual && s.status === 'error' && s.message) {
    ElMessage.error(t('app.updateFailed', { msg: s.message }))
  }
}

/** v3.10.8：页面加载后补齐主进程已经产生的更新状态。 */
async function initUpdateBridge() {
  const w = window as any
  if (!w.ccElectron || !w.ccElectron.getUpdateState) return
  try {
    if (w.ccElectron.onUpdateEvent) unsubUpdate = w.ccElectron.onUpdateEvent(applyUpdateState)
  } catch {
    unsubUpdate = null
  }
  try {
    const r = await w.ccElectron.getUpdateState()
    if (r && r.state) applyUpdateState(r.state)
  } catch {
    /* 更新检查失败不影响主界面 */
  }
}

/** 帮助菜单「检查更新」：手动触发一次，结果立即反馈。 */
async function checkUpdates(manual = true) {
  const w = window as any
  if (!w.ccElectron || !w.ccElectron.checkUpdates) {
    if (manual) toast.warning(t('app.checkUpdate'), t('app.updateUnsupported'))
    return
  }
  updateDismissed.value = false
  try {
    const r = await w.ccElectron.checkUpdates(manual)
    if (manual && r && !r.ok && r.message && updateState.value.status !== 'error') {
      ElMessage.error(t('app.updateFailed', { msg: r.message }))
    }
  } catch (e: any) {
    if (manual) ElMessage.error(t('app.updateFailed', { msg: e?.message || String(e) }))
  }
}

/** 下载完成后的安装入口：先确认未保存修改，再让 electron-updater 替换并重启。 */
async function installUpdate() {
  const w = window as any
  if (!w.ccElectron || !w.ccElectron.installUpdate) {
    toast.warning(t('app.checkUpdate'), t('app.updateUnsupported'))
    return
  }
  if (store.dirtyCount > 0) {
    const names = store.tabs.filter((x) => x.dirty).map((x) => x.title || x.key).join('、')
    try {
      await ElMessageBox.confirm(
        t('app.updateDirty', { names }),
        t('app.updateInstall'),
        { type: 'warning', confirmButtonText: t('app.updateInstall'), cancelButtonText: t('app.cancel') },
      )
    } catch {
      return
    }
  }
  try {
    const r = await w.ccElectron.installUpdate()
    if (!r || !r.ok) {
      ElMessage.error(t('app.updateFailed', { msg: (r && r.message) || '' }))
      return
    }
    toast.success(t('app.checkUpdate'), t('app.updateInstalling'))
  } catch (e: any) {
    ElMessage.error(t('app.updateFailed', { msg: e?.message || String(e) }))
  }
}

function dismissUpdate() {
  updateDismissed.value = true
}

async function openUpdateRelease() {
  const w = window as any
  if (!w.ccElectron || !w.ccElectron.openUpdateRelease) return
  try {
    const r = await w.ccElectron.openUpdateRelease()
    if (r && !r.ok) ElMessage.error(t('app.updateFailed', { msg: r.message || '' }))
  } catch {
    /* 打开发布页失败不阻断主流程 */
  }
}

/** v3.11.1：一键全量反编译整个工程；force=true 时先清缓存强制重编。 */
async function decompileAll(force = false) {
  if (!store.hasProject) {
    toast.warning(t('app.toastHint'), '请先打开 jar / war / apk / zip 等工程')
    return
  }
  const hint = ElMessage({
    message: force ? '正在强制重新反编译整个工程…' : '正在一键反编译整个工程…',
    type: 'info',
    duration: 0,
  })
  try {
    const r = await api.decompileProject(force)
    hint.close()
    const cached = r.cached ? '（复用缓存）' : ''
    toast.success(t('app.decompileDoneTitle'),
      `${r.javaCount} 源码 / ${r.classCount} class · ${(r.elapsedMs / 1000).toFixed(1)}s${cached}`,
      { duration: 4000 })
  } catch (e: any) {
    hint.close()
    ElMessage.error('反编译失败：' + (e?.message || String(e)))
  }
}

/** v3.11.0：打开统一打印中心；没有活动文件时给明确提示。 */
function openPrint() {
  if (!store.activeTab) {
    toast.warning(t('app.toastHint'), '请先打开一个文件')
    return
  }
  showPrint.value = true
}

/** v3.17.0：打开一键安全审计面板（没有目标时给出提示而不是弹空白面板）。 */
function openAudit() {
  if (!auditTarget.value) {
    toast.warning(t('app.toastHint'), '请先打开一个文件或工程，再运行安全审计')
    return
  }
  showAudit.value = true
}

function quitApp() {
  const w = window as any
  if (w.ccElectron?.quit) w.ccElectron.quit()
}

/** 最近打开列表。 */
async function openRecent() {
  showRecent.value = true
  try {
    const r = await api.recent()
    recentList.value = r.recents || []
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

async function clearRecents() {
  try {
    await api.clearRecent()
    recentList.value = []
    toast.success(t('app.toastHint'), t('app.recentCleared'))
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

async function openRecentPath(p: string) {
  showRecent.value = false
  await handleOpen(p)
}

async function beforeUnload(e: BeforeUnloadEvent) {
  if (store.dirtyCount > 0) {
    e.preventDefault()
    e.returnValue = ''
  }
}
</script>

<template>
  <div class="cc-app" :style="{ fontSize: store.fontSize + 'px' }" @beforeunload="beforeUnload">
    <!-- 顶栏 -->
    <header class="cc-topbar">
      <div class="cc-brand">
        <span class="cc-logo">CC</span>
        <span class="cc-title">Claude 大小姐反编译工坊</span>
        <span class="cc-ver">v{{ store.version }}</span>
      </div>
      <nav class="cc-menubar">
        <el-dropdown trigger="click" popper-class="cc-menu-dropdown" @command="onMenu">
          <span class="cc-menu-link">{{ $t('app.menuFile') }}</span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="openFile">
                <el-icon class="cc-mi"><document /></el-icon>{{ $t('app.openFile') }}
              </el-dropdown-item>
              <el-dropdown-item command="openFolder">
                <el-icon class="cc-mi"><folder-opened /></el-icon>{{ $t('app.openFolder') }}
              </el-dropdown-item>
              <el-dropdown-item command="recent">
                <el-icon class="cc-mi"><clock /></el-icon>{{ $t('app.recent') }}
              </el-dropdown-item>
              <el-dropdown-item command="copyPath" :disabled="!store.activeTab" divided>
                <el-icon class="cc-mi"><document /></el-icon>{{ $t('app.copyFullPath') }}
              </el-dropdown-item>
              <el-dropdown-item command="openLocation" :disabled="!store.activeTab">
                <el-icon class="cc-mi"><folder-opened /></el-icon>{{ $t('app.openLocation') }}
              </el-dropdown-item>
              <el-dropdown-item command="save" divided>
                <el-icon class="cc-mi"><files /></el-icon>{{ $t('app.save') }}
              </el-dropdown-item>
              <el-dropdown-item command="saveAll">
                <el-icon class="cc-mi"><files /></el-icon>{{ $t('app.saveAll') }}
              </el-dropdown-item>
              <el-dropdown-item command="saveAs">
                <el-icon class="cc-mi"><document /></el-icon>{{ $t('app.saveAs') }}
              </el-dropdown-item>
              <el-dropdown-item command="closeFile" divided>
                <el-icon class="cc-mi"><close /></el-icon>{{ $t('app.closeFile') }}
              </el-dropdown-item>
              <el-dropdown-item command="closeAll">
                <el-icon class="cc-mi"><close /></el-icon>{{ $t('app.closeAll') }}
              </el-dropdown-item>
              <el-dropdown-item command="export" divided>
                <el-icon class="cc-mi"><download /></el-icon>{{ $t('app.export') }}
              </el-dropdown-item>
              <el-dropdown-item command="print">
                <el-icon class="cc-mi"><printer /></el-icon>{{ $t('app.print') }} <small>(Ctrl+P)</small>
              </el-dropdown-item>
              <el-dropdown-item command="quit" divided>
                <el-icon class="cc-mi"><switch-button /></el-icon>{{ $t('app.quit') }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-dropdown trigger="click" popper-class="cc-menu-dropdown" @command="onMenu">
          <span class="cc-menu-link">{{ $t('app.menuTools') }}</span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="find">
                <el-icon class="cc-mi"><search /></el-icon>{{ $t('app.find') }}
              </el-dropdown-item>
              <el-dropdown-item command="replace">
                <el-icon class="cc-mi"><edit-pen /></el-icon>{{ $t('app.replace') }}
              </el-dropdown-item>
              <el-dropdown-item command="engine" divided>
                <el-icon class="cc-mi"><cpu /></el-icon>{{ $t('app.engine') }}
              </el-dropdown-item>
              <el-dropdown-item command="decompileAll">
                <el-icon class="cc-mi"><document /></el-icon>{{ $t('app.decompileAll') }}
              </el-dropdown-item>
              <el-dropdown-item command="decompileRefresh">
                <el-icon class="cc-mi"><refresh /></el-icon>{{ $t('app.decompileRefresh') }}
              </el-dropdown-item>
              <el-dropdown-item command="audit" divided>
                <el-icon class="cc-mi"><warning /></el-icon>{{ $t('app.menuAudit') }} <small>(Ctrl+Shift+A)</small>
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-dropdown trigger="click" popper-class="cc-menu-dropdown" @command="onMenu">
          <span class="cc-menu-link">{{ $t('app.menuView') }}</span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="viewSearch">
                <el-icon class="cc-mi"><search /></el-icon>{{ $t('app.viewSearch') }}
              </el-dropdown-item>
              <el-dropdown-item command="viewNav">
                <el-icon class="cc-mi"><position /></el-icon>{{ $t('app.viewNav') }}
              </el-dropdown-item>
              <el-dropdown-item command="viewHistory">
                <el-icon class="cc-mi"><clock /></el-icon>{{ $t('app.viewHistory') }}
              </el-dropdown-item>
              <el-dropdown-item command="zoomIn" divided>
                <el-icon class="cc-mi"><zoom-in /></el-icon>{{ $t('app.zoomIn') }}
              </el-dropdown-item>
              <el-dropdown-item command="zoomOut">
                <el-icon class="cc-mi"><zoom-out /></el-icon>{{ $t('app.zoomOut') }}
              </el-dropdown-item>
              <el-dropdown-item command="zoomReset">
                <el-icon class="cc-mi"><refresh /></el-icon>{{ $t('app.zoomReset') }}
              </el-dropdown-item>
              <el-dropdown-item command="themeLight" divided>
                <span class="cc-check">{{ store.theme === 'light' ? '✓' : '' }}</span>
                <el-icon class="cc-mi"><sunny /></el-icon>{{ $t('app.themeLight') }}
              </el-dropdown-item>
              <el-dropdown-item command="themeDark">
                <span class="cc-check">{{ store.theme === 'dark' ? '✓' : '' }}</span>
                <el-icon class="cc-mi"><moon /></el-icon>{{ $t('app.themeDark') }}
              </el-dropdown-item>
              <el-dropdown-item command="themeAurora">
                <span class="cc-check">{{ store.theme === 'aurora' ? '✓' : '' }}</span>
                <el-icon class="cc-mi"><magic-stick /></el-icon>{{ $t('app.themeAurora') }}
              </el-dropdown-item>
              <el-dropdown-item command="toggleAi" divided>
                <el-icon class="cc-mi"><star /></el-icon>{{ $t('app.ai') }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-dropdown trigger="click" popper-class="cc-menu-dropdown" @command="onMenu">
          <span class="cc-menu-link">{{ $t('app.menuHelp') }}</span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="usage">
                <el-icon class="cc-mi"><document /></el-icon>{{ $t('app.usage') }}
              </el-dropdown-item>
              <el-dropdown-item command="checkUpdate" divided>
                <el-icon class="cc-mi"><refresh /></el-icon>{{ $t('app.checkUpdate') }}
              </el-dropdown-item>
              <el-dropdown-item command="about">
                <el-icon class="cc-mi"><star /></el-icon>{{ $t('app.about') }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </nav>
      <div class="cc-topbar-right">
        <div v-if="fileStat" class="cc-file-stats" :title="statTitle">
          <span class="cc-stat-size">{{ fmtSize(fileStat.sizeBytes) }}</span>
          <span class="cc-stat-sep">·</span>
          <span>{{ fmtCount(fileStat.lines) }} 行</span>
          <span class="cc-stat-sep">·</span>
          <span>{{ fmtCount(fileStat.chars) }} 字符</span>
        </div>
        <el-button
          size="small"
          circle
          class="cc-tb-icon"
          :title="$t('app.menuAudit') + ' (Ctrl+Shift+A)'"
          @click="openAudit"
        >
          <el-icon><warning /></el-icon>
        </el-button>
        <el-button size="small" circle class="cc-tb-icon" :title="$t('app.settings')" @click="openSettings('ui')">
          <el-icon><setting /></el-icon>
        </el-button>
        <el-button
          size="small"
          class="cc-ai-btn"
          :type="store.aiVisible ? 'primary' : 'default'"
          @click="store.toggleAi()"
        >
          <span>{{ $t('app.ai') }}</span>
        </el-button>
      </div>
    </header>

    <!-- 主体 -->
    <div class="cc-body">
      <!-- 左：文件树 -->
      <aside class="cc-left">
        <FileTree @open-more="pickOpen('file')" />
        <div v-if="showSearch" class="cc-left-panel">
          <SearchPanel @close="showSearch = false" />
        </div>
        <div v-if="showNav" class="cc-left-panel">
          <NavPanel @close="showNav = false" />
        </div>
        <div v-if="showEngine" class="cc-left-panel">
          <EnginePanel @close="showEngine = false" />
        </div>
        <div v-if="showHistory" class="cc-left-panel">
          <HistoryPanel :path="historyPath" @close="showHistory = false" />
        </div>
      </aside>

      <!-- 中：标签页 + 代码区 -->
      <main ref="mainRef" class="cc-main" @contextmenu="onTabsContextMenu">
        <!-- v3.9.0 修复：独立打开的文件没有工程上下文，过去这里会把标签页整块遮住 -->
        <div v-if="!store.hasProject && !store.tabs.length" class="cc-empty">
          <div class="cc-empty-card">
            <div class="cc-empty-mark">✦</div>
            <h2>{{ $t('app.welcomeTitle') }}</h2>
            <p class="cc-empty-sub">{{ $t('app.welcomeSub') }}</p>
            <ul class="cc-empty-list">
              <li>{{ $t('app.welcome1') }}</li>
              <li>{{ $t('app.welcome2') }}</li>
              <li>{{ $t('app.welcome3') }}</li>
              <li>{{ $t('app.welcome4') }}</li>
            </ul>
            <div class="cc-empty-actions">
              <el-button type="primary" @click="openDemo">{{ $t('app.demoButton') }}</el-button>
            </div>
            <div class="cc-empty-keys">
              <span><b>Ctrl+F</b> 查找</span>
              <span><b>Ctrl+H</b> 替换</span>
              <span><b>Ctrl+G</b> 跳行</span>
              <span><b>F12</b> 跳定义</span>
            </div>
          </div>
        </div>

        <template v-else>
          <el-tabs
            v-if="store.tabs.length"
            v-model="store.activeTabKey"
            type="card"
            class="cc-tabs"
            @tab-remove="onTabRemove"
          >
            <el-tab-pane
              v-for="t in store.tabs"
              :key="t.key"
              :name="t.key"
              :label="t.title + (t.dirty ? ' *' : '')"
              closable
            />
          </el-tabs>
          <div class="cc-editor">
            <ContentViewer />
          </div>
        </template>
      </main>

      <!-- 右：AI 面板（默认关闭） -->
      <aside v-if="store.aiVisible" class="cc-right">
        <AiPanel />
      </aside>
    </div>

    <!-- 状态栏 -->
    <footer class="cc-statusbar">
      <span
        v-if="openingName"
        class="cc-status-opening"
      >◌ {{ openingName }}</span>
      <span
        v-else
        class="cc-status-path"
        :title="statusPath ? `${statusPath}（点击复制）` : $t('app.notOpen')"
        @click="statusPath && copyActivePath()"
      >{{ statusPath || $t('app.notOpen') }}</span>
      <span class="cc-status-sep">·</span>
      <span>{{ store.classCount }} {{ $t('app.classes') }}</span>
      <span class="cc-status-sep">·</span>
      <span>{{ $t('app.engineLabel') }} {{ store.currentEngine || '-' }}</span>
      <span v-if="showEncoding" class="cc-enc">
        <span>{{ $t('app.encoding') }}</span>
        <el-select
          :model-value="store.activeTab?.encoding || 'UTF-8'"
          size="small"
          class="cc-enc-select"
          @change="onEncodingChange"
        >
          <el-option v-for="e in ENCODINGS" :key="e" :label="e" :value="e" />
        </el-select>
      </span>
      <span class="cc-status-right">{{ dirtyLabel }}</span>
    </footer>

    <!-- 查找替换对话框 -->
    <FindReplaceDialog v-model="findDlg" :mode="findMode" />

    <!-- 设置中心 -->
    <SettingsDialog v-model="showSettings" :initial-tab="settingsTab" />

    <!-- v3.11.0：统一打印中心 -->
    <PrintDialog v-model="showPrint" :tab="store.activeTab" />
    <SecurityAudit v-model="showAudit" :target="auditTarget" />

    <!-- 最近打开（wxr 2026-12-06） -->
    <el-dialog v-model="showRecent" :title="$t('app.recentTitle')" width="560px" top="12vh">
      <div v-if="!recentList.length" class="cc-recent-empty">{{ $t('app.recentEmpty') }}</div>
      <div v-else class="cc-recent-list">
        <div
          v-for="p in recentList"
          :key="p"
          class="cc-recent-item"
          :title="p"
          @click="openRecentPath(p)"
        >
          {{ p }}
        </div>
      </div>
      <template #footer>
        <el-button size="small" @click="clearRecents">{{ $t('app.recentClear') }}</el-button>
        <el-button size="small" type="primary" @click="showRecent = false">
          {{ $t('find.close') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 拖放高亮 -->
    <div v-if="dragging" class="cc-drop-mask">{{ $t('app.dropHint') }}</div>

    <!-- 标签右键菜单（wxr 2026-12-06） -->
    <div
      v-if="tabMenu.visible"
      ref="tabMenuRef"
      class="cc-tab-menu"
      :style="{ left: tabMenu.x + 'px', top: tabMenu.y + 'px' }"
      @contextmenu.prevent
    >
      <div
        class="cc-tab-menu-item"
        :class="{ disabled: !tabMenuPath }"
        :title="tabMenuPath"
        @click="tabMenuPath && onTabMenu('copyPath')"
      >
        {{ $t('app.copyFullPath') }}
      </div>
      <div
        class="cc-tab-menu-item"
        :class="{ disabled: !tabMenuLocatePath }"
        :title="tabMenuLocatePath"
        @click="tabMenuLocatePath && onTabMenu('openLocation')"
      >
        {{ $t('app.openLocation') }}
      </div>
      <div class="cc-tab-menu-sep" />
      <div class="cc-tab-menu-item" @click="onTabMenu('close')">
        {{ $t('app.tabClose') }}
      </div>
      <div
        class="cc-tab-menu-item"
        :class="{ disabled: store.tabs.length <= 1 }"
        @click="store.tabs.length > 1 && onTabMenu('others')"
      >
        {{ $t('app.tabCloseOthers') }}
      </div>
      <div class="cc-tab-menu-sep" />
      <div
        class="cc-tab-menu-item"
        :class="{ disabled: tabMenuIndex <= 0 }"
        @click="tabMenuIndex > 0 && onTabMenu('left')"
      >
        {{ $t('app.tabCloseLeft') }}
      </div>
      <div
        class="cc-tab-menu-item"
        :class="{ disabled: tabMenuIndex < 0 || tabMenuIndex >= store.tabs.length - 1 }"
        @click="tabMenuIndex >= 0 && tabMenuIndex < store.tabs.length - 1 && onTabMenu('right')"
      >
        {{ $t('app.tabCloseRight') }}
      </div>
      <div class="cc-tab-menu-sep" />
      <div class="cc-tab-menu-item" @click="onTabMenu('all')">
        {{ $t('app.tabCloseAll') }}
      </div>
    </div>

    <!-- v3.10.8：自动更新提示卡。不遮挡编辑区，下载完成后一键安装并重启。 -->
    <div v-if="updateCardVisible" class="cc-update-card" role="status" aria-live="polite">
      <div class="cc-update-title">{{ updateTitle }}</div>
      <div
        v-if="updateState.status === 'downloading' || updateState.status === 'available'"
        class="cc-update-progress"
      >
        <i :style="{ width: updateProgress + '%' }" />
      </div>
      <div v-if="updateDetail" class="cc-update-detail">{{ updateDetail }}</div>
      <div class="cc-update-actions">
        <el-button
          v-if="updateState.status === 'downloaded' || updateState.status === 'installing'"
          type="primary"
          size="small"
          :loading="updateState.status === 'installing'"
          @click="installUpdate"
        >
          {{ $t('app.updateInstall') }}
        </el-button>
        <el-button v-if="updateState.status === 'error'" size="small" @click="checkUpdates(true)">
          {{ $t('app.updateRetry') }}
        </el-button>
        <el-button size="small" @click="openUpdateRelease">{{ $t('app.updateRelease') }}</el-button>
        <el-button size="small" text @click="dismissUpdate">{{ $t('app.updateLater') }}</el-button>
      </div>
    </div>
    <!-- v3.14.0：全局美观通知（打开/关闭/复制/定位等） -->
    <ToastHost />
  </div>
</template>

<style scoped>
.cc-app {
  display: flex;
  flex-direction: column;
  height: 100vh;
  overflow: hidden;
  background: var(--el-bg-color-page);
  color: var(--el-text-color-primary);
}

.cc-topbar {
  display: flex;
  align-items: center;
  gap: 18px;
  height: 44px;
  padding: 0 12px;
  background: var(--el-bg-color);
  border-bottom: 1px solid var(--el-border-color-light);
  flex: none;
}

.cc-brand {
  display: flex;
  align-items: center;
  gap: 8px;
}

.cc-logo {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.cc-title {
  font-size: 14px;
  font-weight: 500;
}

.cc-ver {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/* wxr 2026-12-06：顶栏改成 IDE 式纯文字菜单条（用户反馈按钮堆叠观感差） */
.cc-menubar {
  display: flex;
  align-items: center;
  gap: 2px;
}

.cc-menubar .cc-menu-link {
  display: inline-flex;
  align-items: center;
  height: 28px;
  padding: 0 10px;
  border-radius: 6px;
  font-size: 13px;
  color: var(--el-text-color-regular);
  cursor: pointer;
  user-select: none;
  transition: background-color 0.15s, color 0.15s;
}

.cc-menubar .cc-menu-link:hover {
  background: var(--el-fill-color-light);
  color: var(--el-text-color-primary);
}

.cc-topbar-right {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
}

/* v3.9.0：当前文件统计（右上角）。窄屏隐藏次要项，避免挤压菜单 */
.cc-file-stats {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 3px 9px;
  border-radius: 12px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-regular);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  cursor: default;
  user-select: none;
}
.cc-file-stats .cc-stat-size {
  color: var(--el-text-color-primary);
  font-weight: 600;
}
.cc-file-stats .cc-stat-sep {
  color: var(--el-text-color-placeholder);
}
@media (max-width: 1180px) {
  .cc-file-stats span:not(.cc-stat-size) { display: none; }
}

.cc-tb-icon {
  color: var(--el-text-color-regular);
}

/* 下拉菜单被 teleport 到 body，scoped 样式命不中，必须用 :global */
:global(.cc-menu-dropdown .el-dropdown-menu__item) {
  min-width: 178px;
  padding-right: 16px;
}

:global(.cc-menu-dropdown .el-dropdown-menu__item .cc-mi) {
  margin-right: 8px;
  font-size: 14px;
  vertical-align: -2px;
  color: var(--el-text-color-regular);
}

:global(.cc-menu-dropdown .el-dropdown-menu__item:hover .cc-mi) {
  color: var(--el-color-primary);
}

/* 视图菜单里当前主题的对勾列，保证三项文字左对齐 */
:global(.cc-menu-dropdown .cc-check) {
  display: inline-block;
  width: 16px;
  font-size: 12px;
  color: var(--el-color-primary);
}

.cc-body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.cc-left {
  width: 280px;
  flex: none;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--el-border-color-light);
  overflow: hidden;
  background: var(--el-bg-color);
}

.cc-left-panel {
  height: 45%;
  border-top: 1px solid var(--el-border-color-light);
  overflow: auto;
}

.cc-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.cc-tabs {
  flex: none;
  margin: 0;
}

.cc-editor {
  flex: 1;
  min-height: 0;
}

.cc-right {
  width: 420px;
  flex: none;
  border-left: 1px solid var(--el-border-color-light);
  background: var(--el-bg-color);
  overflow: hidden;
}

.cc-statusbar {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 26px;
  padding: 0 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-bg-color);
  border-top: 1px solid var(--el-border-color-light);
  flex: none;
}

.cc-status-sep {
  opacity: 0.5;
}

.cc-status-right {
  margin-left: auto;
}

/* v3.10.6：状态栏显示当前文件路径，点击即可复制。 */
.cc-status-path {
  cursor: pointer;
  max-width: 46vw;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cc-status-path:hover {
  color: var(--el-color-primary);
}
.cc-status-opening {
  color: var(--el-color-primary);
  white-space: nowrap;
}

/* wxr 2026-12-06：状态栏编码切换 */
.cc-enc {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.cc-enc-select {
  width: 118px;
}

.cc-enc-select :deep(.el-select__wrapper) {
  min-height: 20px;
  padding: 0 6px;
  font-size: 12px;
}

/* wxr 2026-12-06：最近打开列表 */
.cc-recent-empty {
  padding: 18px 0;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}

.cc-recent-list {
  max-height: 360px;
  overflow: auto;
}

.cc-recent-item {
  padding: 7px 10px;
  border-radius: 6px;
  font-size: 12px;
  font-family: var(--el-font-family-monospace, monospace);
  color: var(--el-text-color-regular);
  cursor: pointer;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cc-recent-item:hover {
  background: var(--el-fill-color-light);
  color: var(--el-color-primary);
}

.cc-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.cc-empty-card {
  max-width: 560px;
  text-align: left;
}

.cc-empty-mark {
  font-size: 28px;
  color: var(--el-color-primary);
  margin-bottom: 8px;
}

.cc-empty-card h2 {
  margin: 0 0 6px;
  font-size: 18px;
  font-weight: 500;
}

.cc-empty-sub {
  margin: 0 0 14px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}

.cc-empty-list {
  margin: 0 0 16px;
  padding-left: 18px;
  line-height: 1.9;
  color: var(--el-text-color-regular);
}

.cc-empty-actions {
  margin: 0 0 16px;
}

.cc-empty-keys {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.cc-empty-keys b {
  color: var(--el-color-primary);
  font-weight: 500;
}

.cc-drop-mask {
  position: absolute;
  inset: 44px 0 26px 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: var(--el-color-primary);
  background: color-mix(in srgb, var(--el-color-primary) 12%, transparent);
  border: 2px dashed var(--el-color-primary);
  pointer-events: none;
  z-index: 2000;
}

/* wxr 2026-12-06：标签右键菜单 */
.cc-tab-menu {
  position: fixed;
  z-index: 3000;
  min-width: 168px;
  padding: 4px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  background: var(--el-bg-color-overlay);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.18);
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.cc-tab-menu-item {
  padding: 7px 12px;
  border-radius: 5px;
  cursor: pointer;
  user-select: none;
  white-space: nowrap;
}

.cc-tab-menu-item:hover {
  background: var(--el-fill-color-light);
  color: var(--el-color-primary);
}

.cc-tab-menu-item.disabled {
  color: var(--el-text-color-disabled);
  cursor: default;
  pointer-events: none;
}

.cc-tab-menu-sep {
  height: 1px;
  margin: 4px 6px;
  background: var(--el-border-color-lighter);
}

/* wxr 2026-12-06：标签关闭按钮常显（Element Plus 默认只在该标签激活/悬停时显示） */
.cc-tabs :deep(.el-tabs__item .is-icon-close) {
  visibility: visible;
}

/* v3.10.8：自动更新提示卡（固定在右下角，不抢焦点、不遮编辑区） */
.cc-update-card {
  position: fixed;
  right: 18px;
  bottom: 40px;
  z-index: 3100;
  width: 340px;
  padding: 12px 14px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
  background: var(--el-bg-color-overlay);
  box-shadow: 0 10px 32px rgba(0, 0, 0, 0.2);
  color: var(--el-text-color-primary);
}

.cc-update-title {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.5;
}

.cc-update-detail {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
  word-break: break-word;
}

.cc-update-progress {
  height: 4px;
  margin-top: 9px;
  overflow: hidden;
  border-radius: 999px;
  background: var(--el-fill-color);
}

.cc-update-progress i {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--el-color-primary);
  transition: width 0.2s ease;
}

.cc-update-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}
</style>
