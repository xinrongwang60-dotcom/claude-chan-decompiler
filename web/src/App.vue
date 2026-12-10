<script setup lang="ts">
/**
 * App.vue —— Claude 大小姐反编译工坊 · Vue 前端主界面
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-10（v3.17.2）
 *
 * 布局：左文件树 / 中标签页+代码区 / 右 AI 面板（默认关闭，按需展开）。
 *
 * v3.17.2 瘦身：原本 1400 行的 script 被拆成 6 个 composables，
 * 本文件只留「布局骨架 + 面板显隐 + 菜单命令表 + 生命周期接线」。
 *   useFileOpen       —— 打开链路（扩展名 → 魔数嗅探 → 分流到各查看器）
 *   useTabs           —— 标签关闭 / 保存 / 复制路径 / 定位 / 右键菜单
 *   useFileStat       —— 顶栏文件统计（大小 / 行数 / 字符数）
 *   useUpdater        —— 桌面端自动更新桥接
 *   useExternalChange —— 外部文件改动检测
 *   useShortcuts      —— 全局快捷键 + 查找替换 + 跳行
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAppStore } from '@/stores/app'
import { api } from '@/api/client'
import { toast } from '@/composables/toast'
import { useFileOpen } from '@/composables/useFileOpen'
import { useTabs } from '@/composables/useTabs'
import { useFileStat, fmtCount, fmtSize } from '@/composables/useFileStat'
import { useUpdater } from '@/composables/useUpdater'
import { useExternalChange } from '@/composables/useExternalChange'
import { useShortcuts } from '@/composables/useShortcuts'
import { rippleAt } from '@/composables/useRipple'
import FileTree from '@/components/FileTree.vue'
import ContentViewer from '@/components/ContentViewer.vue'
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

const store = useAppStore()
const { t } = useI18n()

/** 各侧边/弹窗面板的显隐。集中放这里，composable 只读不写。 */
const showSearch = ref(false)
const showNav = ref(false)
const showSettings = ref(false)
const settingsTab = ref('ui')
const showHistory = ref(false)
const showEngine = ref(false)
/** v3.11.0：统一打印中心 */
const showPrint = ref(false)
/** v3.17.0：一键安全审计面板 */
const showAudit = ref(false)
const showRecent = ref(false)
const recentList = ref<string[]>([])

/** wxr 2026-12-06：编码转换下拉选项。 */
const ENCODINGS = ['UTF-8', 'GBK', 'GB18030', 'UTF-16LE', 'UTF-16BE', 'ISO-8859-1']

/** v3.12.0：历史面板聚焦的当前文件绝对路径（独立打开的 doc: 标签有 sourcePath）。 */
const historyPath = computed(() => {
  const cur = store.activeTab
  if (!cur) return ''
  return cur.sourcePath || (cur.rel.startsWith('doc:') ? cur.rel.slice(4) : '')
})

/**
 * v3.17.0：审计目标。
 * 优先审计「当前标签对应的真实文件」（独立文件 / 压缩包 / 办公文档），
 * 否则审计当前打开的工程包；都没有则交给后端报错提示。
 */
const auditTarget = computed<{ path?: string; rel?: string } | undefined>(() => {
  const cur = store.activeTab
  if (cur?.sourcePath) return { path: cur.sourcePath }
  if (cur?.rel && !cur.rel.startsWith('doc:') && !cur.rel.startsWith('archive:') && !cur.rel.startsWith('bin:'))
    return { rel: cur.rel }
  if (store.inputPath) return { path: store.inputPath }
  return undefined
})

/* ---------- 打开链路 ---------- */
const {
  openingName,
  dragging,
  handleOpen,
  openDemo,
  notifyClosed,
  onDragOver,
  onDragLeave,
  onDropFiles,
  drainStartupFiles,
} = useFileOpen(store, t)

/* ---------- 标签管理 ---------- */
const {
  tabMenu,
  tabMenuIndex,
  tabMenuPath,
  tabMenuLocatePath,
  tabPathOf,
  onTabsContextMenu,
  closeTabMenu,
  onDocMouseDown,
  onDocKeyDown,
  onTabMenu,
  onTabRemove,
  closeTabsWithFeedback,
  copyActivePath,
  revealActiveFile,
  saveAll,
  saveActive,
  saveAsActive,
  closeActive,
} = useTabs(store, t, notifyClosed)

/* ---------- 顶栏统计 / 自动更新 / 外部改动 ---------- */
const { fileStat, statTitle } = useFileStat(store)
const {
  updateState,
  updateProgress,
  updateCardVisible,
  updateTitle,
  updateDetail,
  initUpdateBridge,
  checkUpdates,
  installUpdate,
  dismissUpdate,
  openUpdateRelease,
  disposeUpdater,
} = useUpdater(store, t)
const { startExternalCheck, stopExternalCheck } = useExternalChange(store, t)

/* ---------- 快捷键（依赖上面已定义的保存/关闭动作） ---------- */
const { findDlg, findMode, openFind, onGlobalKey } = useShortcuts({
  store,
  t,
  showNav,
  saveActive,
  saveAsActive,
  saveAll,
  closeActive,
  openAudit,
  openPrint,
})

const dirtyLabel = computed(() => {
  const n = store.dirtyCount
  return n > 0 ? ` (${n} 个未保存)` : ''
})

/** 状态栏显示当前文件的完整路径；没有独立文件时回退到工程路径。 */
const statusPath = computed(() => {
  const cur = store.activeTab
  if (cur) return tabPathOf(cur).display || store.inputPath || ''
  return store.inputPath || ''
})

/** 办公/媒体是只读预览，编码下拉对它们没有意义。 */
const showEncoding = computed(() => {
  const cur = store.activeTab
  return !!cur && (cur.kind === 'text' || cur.kind === 'binary') && !cur.binary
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

/** v3.12.1：图标拖放启动的文件监听退订句柄。 */
let unsubOpenFiles: (() => void) | null = null

onMounted(async () => {
  await store.init()
  // v3.12.1：拖文件到软件图标启动——先取冷启动缓存的文件，再监听运行中再次拖入。
  void drainStartupFiles()
  const w = window as any
  if (w.ccElectron?.onOpenFilesAvailable) {
    unsubOpenFiles = w.ccElectron.onOpenFilesAvailable(() => {
      void drainStartupFiles()
    })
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
  disposeUpdater()
  if (unsubOpenFiles) {
    try {
      unsubOpenFiles()
    } catch {
      /* ignore */
    }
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
})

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
      await ElMessageBox.confirm(t('app.encodingDirtyMsg'), t('app.encoding'), {
        type: 'warning',
        confirmButtonText: t('app.closeConfirm'),
        cancelButtonText: t('app.cancel'),
      })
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
    toast.success(
      t('app.decompileDoneTitle'),
      `${r.javaCount} 源码 / ${r.classCount} class · ${(r.elapsedMs / 1000).toFixed(1)}s${cached}`,
      { duration: 4000 },
    )
  } catch (e: any) {
    hint.close()
    ElMessage.error('反编译失败：' + (e?.message || String(e)))
  }
}

/**
 * v3.18.0：热修补回写 —— 把改过的源码编译回 class，重打成 `<原名>_patched.jar`。
 * 不做就地覆盖：原包永远是干净的对照物，出问题能立刻退回。
 */
async function patchBack() {
  if (!store.hasProject) {
    toast.warning(t('app.toastHint'), '请先打开 jar / war / apk 等工程，再回写补丁')
    return
  }
  const hint = ElMessage({ message: '正在编译改动并生成补丁包…', type: 'info', duration: 0 })
  try {
    const r = await api.patchProject()
    hint.close()
    if (!r.success) {
      const detail = (r.errors && r.errors.length ? r.errors.join('\n') : r.message) || '没有产生任何改动'
      ElMessage.error('回写失败：' + detail)
      return
    }
    const w = window as any
    const action = w.ccElectron?.showItemInFolder
      ? { label: t('app.openLocation'), run: () => w.ccElectron.showItemInFolder(r.out) }
      : undefined
    toast.success('补丁包已生成', `${r.out}（${r.replaced.length} 个类 · ${(r.elapsedMs / 1000).toFixed(1)}s）`, {
      duration: 5200,
      copyable: true,
      action,
    })
  } catch (e: any) {
    hint.close()
    ElMessage.error(e?.message || String(e))
  }
}

/** v3.19.2：顶栏快捷按钮——先放涟漪动效，再跑真正的动作。 */
function onQuick(e: MouseEvent, run: () => void) {
  rippleAt(e)
  run()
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

/**
 * 菜单命令表。
 * 以前是一个 118 行的 switch，加一项要改三处；改成表以后新增菜单只加一行。
 * 未登记的命令静默忽略（兼容未来主进程推来的旧命令）。
 */
const MENU_ACTIONS: Record<string, () => unknown> = {
  openFile: () => pickOpen('file'),
  openFolder: () => pickOpen('folder'),
  open: () => pickOpen('file'), // 兼容旧命令
  save: () => saveActive(),
  saveAll: () => saveAll(),
  saveAs: () => saveAsActive(),
  recent: () => openRecent(),
  copyPath: () => copyActivePath(),
  openLocation: () => revealActiveFile(),
  print: () => openPrint(),
  closeFile: () => closeActive(),
  closeAll: () =>
    closeTabsWithFeedback(
      store.tabs.map((x) => x.key),
      '没有打开的文件',
    ),
  quit: () => quitApp(),
  find: () => openFind('find'),
  replace: () => openFind('replace'),
  search: () => (showSearch.value = !showSearch.value),
  nav: () => (showNav.value = !showNav.value),
  history: () => (showHistory.value = !showHistory.value),
  engine: () => (showEngine.value = !showEngine.value),
  decompileAll: () => decompileAll(false),
  decompileRefresh: () => decompileAll(true),
  audit: () => openAudit(),
  patch: () => patchBack(),
  export: () => doExport(),
  settings: () => openSettings('ui'),
  usage: () => openSettings('help'),
  about: () => openSettings('about'),
  checkUpdate: () => checkUpdates(true),
  viewSearch: () => (showSearch.value = !showSearch.value),
  viewNav: () => (showNav.value = !showNav.value),
  viewHistory: () => (showHistory.value = !showHistory.value),
  zoomIn: () => zoomUi(1),
  zoomOut: () => zoomUi(-1),
  zoomReset: () => zoomUi('reset'),
  toggleAi: () => store.toggleAi(),
  themeLight: () => onThemePick('light'),
  themeDark: () => onThemePick('dark'),
  themeAurora: () => onThemePick('aurora'),
}

/** 菜单命令分发。 */
async function onMenu(cmd: string) {
  const fn = MENU_ACTIONS[cmd]
  if (fn) await fn()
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
                <el-icon class="cc-mi"><document /></el-icon>
                {{ $t('app.openFile') }}
              </el-dropdown-item>
              <el-dropdown-item command="openFolder">
                <el-icon class="cc-mi"><folder-opened /></el-icon>
                {{ $t('app.openFolder') }}
              </el-dropdown-item>
              <el-dropdown-item command="recent">
                <el-icon class="cc-mi"><clock /></el-icon>
                {{ $t('app.recent') }}
              </el-dropdown-item>
              <!-- v3.19.1：复制完整路径 / 打开文件所在位置 / 导出 Gradle / 打印预览
                   已提到顶栏快捷区（用户反馈「这几个操作应该放在外面」），
                   这里不再重复；Ctrl+P 等快捷键仍然有效。 -->
              <el-dropdown-item command="save" divided>
                <el-icon class="cc-mi"><files /></el-icon>
                {{ $t('app.save') }}
              </el-dropdown-item>
              <el-dropdown-item command="saveAll">
                <el-icon class="cc-mi"><files /></el-icon>
                {{ $t('app.saveAll') }}
              </el-dropdown-item>
              <el-dropdown-item command="saveAs">
                <el-icon class="cc-mi"><document /></el-icon>
                {{ $t('app.saveAs') }}
              </el-dropdown-item>
              <el-dropdown-item command="closeFile" divided>
                <el-icon class="cc-mi"><close /></el-icon>
                {{ $t('app.closeFile') }}
              </el-dropdown-item>
              <el-dropdown-item command="closeAll">
                <el-icon class="cc-mi"><close /></el-icon>
                {{ $t('app.closeAll') }}
              </el-dropdown-item>
              <el-dropdown-item command="quit" divided>
                <el-icon class="cc-mi"><switch-button /></el-icon>
                {{ $t('app.quit') }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-dropdown trigger="click" popper-class="cc-menu-dropdown" @command="onMenu">
          <span class="cc-menu-link">{{ $t('app.menuTools') }}</span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="find">
                <el-icon class="cc-mi"><search /></el-icon>
                {{ $t('app.find') }}
              </el-dropdown-item>
              <el-dropdown-item command="replace">
                <el-icon class="cc-mi"><edit-pen /></el-icon>
                {{ $t('app.replace') }}
              </el-dropdown-item>
              <el-dropdown-item command="engine" divided>
                <el-icon class="cc-mi"><cpu /></el-icon>
                {{ $t('app.engine') }}
              </el-dropdown-item>
              <el-dropdown-item command="decompileAll">
                <el-icon class="cc-mi"><document /></el-icon>
                {{ $t('app.decompileAll') }}
              </el-dropdown-item>
              <el-dropdown-item command="decompileRefresh">
                <el-icon class="cc-mi"><refresh /></el-icon>
                {{ $t('app.decompileRefresh') }}
              </el-dropdown-item>
              <el-dropdown-item command="audit" divided>
                <el-icon class="cc-mi"><warning /></el-icon>
                {{ $t('app.menuAudit') }}
                <small>(Ctrl+Shift+A)</small>
              </el-dropdown-item>
              <el-dropdown-item command="patch">
                <el-icon class="cc-mi"><download /></el-icon>
                {{ $t('app.menuPatch') }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-dropdown trigger="click" popper-class="cc-menu-dropdown" @command="onMenu">
          <span class="cc-menu-link">{{ $t('app.menuView') }}</span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="viewSearch">
                <el-icon class="cc-mi"><search /></el-icon>
                {{ $t('app.viewSearch') }}
              </el-dropdown-item>
              <el-dropdown-item command="viewNav">
                <el-icon class="cc-mi"><position /></el-icon>
                {{ $t('app.viewNav') }}
              </el-dropdown-item>
              <el-dropdown-item command="viewHistory">
                <el-icon class="cc-mi"><clock /></el-icon>
                {{ $t('app.viewHistory') }}
              </el-dropdown-item>
              <el-dropdown-item command="zoomIn" divided>
                <el-icon class="cc-mi"><zoom-in /></el-icon>
                {{ $t('app.zoomIn') }}
              </el-dropdown-item>
              <el-dropdown-item command="zoomOut">
                <el-icon class="cc-mi"><zoom-out /></el-icon>
                {{ $t('app.zoomOut') }}
              </el-dropdown-item>
              <el-dropdown-item command="zoomReset">
                <el-icon class="cc-mi"><refresh /></el-icon>
                {{ $t('app.zoomReset') }}
              </el-dropdown-item>
              <el-dropdown-item command="themeLight" divided>
                <span class="cc-check">{{ store.theme === 'light' ? '✓' : '' }}</span>
                <el-icon class="cc-mi"><sunny /></el-icon>
                {{ $t('app.themeLight') }}
              </el-dropdown-item>
              <el-dropdown-item command="themeDark">
                <span class="cc-check">{{ store.theme === 'dark' ? '✓' : '' }}</span>
                <el-icon class="cc-mi"><moon /></el-icon>
                {{ $t('app.themeDark') }}
              </el-dropdown-item>
              <el-dropdown-item command="themeAurora">
                <span class="cc-check">{{ store.theme === 'aurora' ? '✓' : '' }}</span>
                <el-icon class="cc-mi"><magic-stick /></el-icon>
                {{ $t('app.themeAurora') }}
              </el-dropdown-item>
              <el-dropdown-item command="toggleAi" divided>
                <el-icon class="cc-mi"><star /></el-icon>
                {{ $t('app.ai') }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-dropdown trigger="click" popper-class="cc-menu-dropdown" @command="onMenu">
          <span class="cc-menu-link">{{ $t('app.menuHelp') }}</span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="usage">
                <el-icon class="cc-mi"><document /></el-icon>
                {{ $t('app.usage') }}
              </el-dropdown-item>
              <el-dropdown-item command="checkUpdate" divided>
                <el-icon class="cc-mi"><refresh /></el-icon>
                {{ $t('app.checkUpdate') }}
              </el-dropdown-item>
              <el-dropdown-item command="about">
                <el-icon class="cc-mi"><star /></el-icon>
                {{ $t('app.about') }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </nav>

      <!-- v3.19.2：从「文件 / 工具」菜单里提出来的常用操作，单独成组常驻顶栏 -->
      <div class="cc-actions">
        <button
          type="button"
          class="cc-qa cc-qa--open"
          :title="$t('app.openFile')"
          @click="onQuick($event, () => pickOpen('file'))"
        >
          <el-icon><folder-opened /></el-icon>
          <span class="cc-qa-txt">{{ $t('app.quickOpen') }}</span>
        </button>
        <button
          type="button"
          class="cc-qa cc-qa--save"
          :title="$t('app.save') + ' (Ctrl+S)'"
          :disabled="!store.activeTab"
          @click="onQuick($event, () => saveActive())"
        >
          <el-icon><files /></el-icon>
          <span class="cc-qa-txt">{{ $t('app.quickSave') }}</span>
        </button>
        <button
          type="button"
          class="cc-qa cc-qa--find"
          :title="$t('app.find') + ' (Ctrl+F)'"
          @click="onQuick($event, () => openFind('find'))"
        >
          <el-icon><search /></el-icon>
          <span class="cc-qa-txt">{{ $t('app.quickFind') }}</span>
        </button>
        <button
          type="button"
          class="cc-qa cc-qa--decompile"
          :title="$t('app.decompileAll')"
          :disabled="!store.hasProject"
          @click="onQuick($event, () => decompileAll(false))"
        >
          <el-icon><magic-stick /></el-icon>
          <span class="cc-qa-txt">{{ $t('app.quickDecompile') }}</span>
        </button>
        <button
          type="button"
          class="cc-qa cc-qa--patch"
          :title="$t('app.menuPatch')"
          :disabled="!store.hasProject"
          @click="onQuick($event, patchBack)"
        >
          <el-icon><edit-pen /></el-icon>
          <span class="cc-qa-txt">{{ $t('app.quickPatch') }}</span>
        </button>
      </div>

      <div class="cc-topbar-right">
        <!-- v3.19.2：常用操作提到顶栏，做成带文字的彩色按钮 + 涟漪/悬浮动效 -->
        <div class="cc-quick">
          <button
            type="button"
            class="cc-qa cc-qa--copy"
            :title="$t('app.copyFullPath')"
            :disabled="!store.activeTab"
            @click="onQuick($event, copyActivePath)"
          >
            <el-icon><document-copy /></el-icon>
            <span class="cc-qa-txt">{{ $t('app.quickCopyShort') }}</span>
          </button>
          <button
            type="button"
            class="cc-qa cc-qa--locate"
            :title="$t('app.openLocation')"
            :disabled="!store.activeTab"
            @click="onQuick($event, revealActiveFile)"
          >
            <el-icon><folder-opened /></el-icon>
            <span class="cc-qa-txt">{{ $t('app.quickLocateShort') }}</span>
          </button>
          <button
            type="button"
            class="cc-qa cc-qa--export"
            :title="$t('app.export')"
            :disabled="!store.hasProject"
            @click="onQuick($event, doExport)"
          >
            <el-icon><download /></el-icon>
            <span class="cc-qa-txt">{{ $t('app.quickExportShort') }}</span>
          </button>
          <button
            type="button"
            class="cc-qa cc-qa--print"
            :title="$t('app.print') + ' (Ctrl+P)'"
            :disabled="!store.activeTab"
            @click="onQuick($event, openPrint)"
          >
            <el-icon><printer /></el-icon>
            <span class="cc-qa-txt">{{ $t('app.quickPrintShort') }}</span>
          </button>
        </div>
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
        <FileTree @open-more="pickOpen('file')" @close-tabs="closeTabsWithFeedback" />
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
              <span>
                <b>Ctrl+F</b>
                查找
              </span>
              <span>
                <b>Ctrl+H</b>
                替换
              </span>
              <span>
                <b>Ctrl+G</b>
                跳行
              </span>
              <span>
                <b>F12</b>
                跳定义
              </span>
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
      <span v-if="openingName" class="cc-status-opening">◌ {{ openingName }}</span>
      <span
        v-else
        class="cc-status-path"
        :title="statusPath ? `${statusPath}（点击复制）` : $t('app.notOpen')"
        @click="statusPath && copyActivePath()"
      >
        {{ statusPath || $t('app.notOpen') }}
      </span>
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
        <div v-for="p in recentList" :key="p" class="cc-recent-item" :title="p" @click="openRecentPath(p)">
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
      <div v-if="updateState.status === 'downloading' || updateState.status === 'available'" class="cc-update-progress">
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
  gap: 12px;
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
  /* v3.19.2：顶栏按钮变多后不能被挤到换行 */
  flex: none;
  white-space: nowrap;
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
/* v3.19.2：顶栏按钮多，窄一点先省掉版本号（「关于」里仍可看） */
@media (max-width: 1360px) {
  .cc-ver {
    display: none;
  }
}

/* wxr 2026-12-06：顶栏改成 IDE 式纯文字菜单条（用户反馈按钮堆叠观感差） */
.cc-menubar {
  display: flex;
  align-items: center;
  gap: 2px;
  flex: none;
  white-space: nowrap;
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
  transition:
    background-color 0.15s,
    color 0.15s;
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

/* v3.19.2：菜单里提出来的常用操作组（打开/保存/查找/反编译/打补丁） */
.cc-actions {
  display: flex;
  align-items: center;
  gap: 5px;
  padding-left: 10px;
  border-left: 1px solid var(--el-border-color-lighter);
}
.cc-actions .cc-qa {
  padding: 0 8px;
}

/* v3.19.2：顶栏快捷操作组——带文字的彩色按钮，替掉原来 4 个灰不溜秋的小圆圈 */
.cc-quick {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-right: 10px;
  margin-right: 2px;
  border-right: 1px solid var(--el-border-color-lighter);
}

.cc-qa {
  --qa-c: var(--el-color-primary);
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 8px;
  border-radius: 9px;
  border: 1px solid color-mix(in srgb, var(--qa-c) 30%, transparent);
  background: color-mix(in srgb, var(--qa-c) 10%, transparent);
  color: color-mix(in srgb, var(--qa-c) 76%, var(--el-text-color-primary));
  font-family: inherit;
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  cursor: pointer;
  overflow: hidden;
  transition:
    transform 0.16s cubic-bezier(0.34, 1.56, 0.64, 1),
    box-shadow 0.22s ease,
    background-color 0.22s ease,
    border-color 0.22s ease,
    color 0.22s ease;
}

.cc-qa .el-icon {
  font-size: 16px;
  transition: transform 0.22s cubic-bezier(0.34, 1.56, 0.64, 1);
}

/* 悬浮：上浮 + 彩色投影 + 图标放大微转 */
.cc-qa:hover:not(:disabled) {
  transform: translateY(-1px);
  background: color-mix(in srgb, var(--qa-c) 19%, transparent);
  border-color: color-mix(in srgb, var(--qa-c) 55%, transparent);
  color: var(--qa-c);
  box-shadow: 0 5px 14px -5px color-mix(in srgb, var(--qa-c) 62%, transparent);
}
.cc-qa:hover:not(:disabled) .el-icon {
  transform: scale(1.18) rotate(-5deg);
}

/* 按下：回弹压扁 */
.cc-qa:active:not(:disabled) {
  transform: translateY(0) scale(0.94);
  box-shadow: none;
}

.cc-qa:focus-visible {
  outline: 2px solid color-mix(in srgb, var(--qa-c) 55%, transparent);
  outline-offset: 1px;
}

.cc-qa:disabled {
  opacity: 0.58;
  cursor: not-allowed;
  filter: grayscale(0.2);
}

/* 掠过式高光（纯装饰） */
.cc-qa::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(105deg, transparent 32%, color-mix(in srgb, #fff 62%, transparent) 48%, transparent 64%);
  transform: translateX(-130%);
  pointer-events: none;
}
.cc-qa:hover:not(:disabled)::after {
  animation: cc-qa-shine 0.72s ease-out;
}
@keyframes cc-qa-shine {
  to {
    transform: translateX(130%);
  }
}

/* 四个按钮各自的色：蓝 / 琥珀 / 绿 / 紫 */
.cc-qa--copy {
  --qa-c: var(--el-color-primary);
}
.cc-qa--locate {
  --qa-c: var(--el-color-warning);
}
.cc-qa--export {
  --qa-c: var(--el-color-success);
}
.cc-qa--print {
  --qa-c: #8b5cf6;
}

/* 菜单里提出来的五个：蓝 / 青 / 紫 / 橙 / 玫红
   注意：必须写在 .cc-qa 基础规则之后，同优先级下后者覆盖前者 */
.cc-qa--open {
  --qa-c: var(--el-color-primary);
}
.cc-qa--save {
  --qa-c: #0891b2;
}
.cc-qa--find {
  --qa-c: #7c3aed;
}
.cc-qa--decompile {
  --qa-c: var(--el-color-warning);
}
.cc-qa--patch {
  --qa-c: #e11d48;
}

/* 窄屏先丢文字，只留放大的彩色图标；再窄整组收起 */
@media (max-width: 1140px) {
  .cc-qa-txt {
    display: none;
  }
  .cc-qa {
    padding: 0 9px;
  }
}
@media (max-width: 980px) {
  .cc-actions,
  .cc-quick {
    display: none;
  }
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
  .cc-file-stats span:not(.cc-stat-size) {
    display: none;
  }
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
