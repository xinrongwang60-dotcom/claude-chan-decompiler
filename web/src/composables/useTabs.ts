/**
 * useTabs —— 标签页的关闭 / 保存 / 复制路径 / 定位 / 右键菜单（v3.17.2 从 App.vue 抽出）
 *
 * 三条容易被踩的约定，抽取时原样保留：
 * 1. **关闭前一定要留版**：dirty 标签在关闭时落一个编辑版本（v3.12.0），
 *    否则「打开 → 改 → 关」的改动会凭空消失，用户会当成丢文件。
 * 2. **路径有 display / locate 两套**：压缩包内条目复制的是「包!条目」，
 *    但「在文件夹中显示」只能选中外层压缩包，两者不能混用。
 * 3. **右键菜单用 fixed 定位**，坐标取鼠标位置，并在 nextTick 后做视口内夹取，
 *    否则靠近右下角时菜单会被裁掉。
 */
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { api } from '@/api/client'
import { toast } from '@/composables/toast'
import type { TabItem, useAppStore } from '@/stores/app'

type AppStore = ReturnType<typeof useAppStore>
type Translate = ReturnType<typeof useI18n>['t']

/** 判断字符串是否已经是绝对路径（Windows 盘符 / UNC / POSIX）。 */
export function isAbsolutePath(p: string): boolean {
  return /^[A-Za-z]:[\\/]/.test(p) || p.startsWith('\\\\') || p.startsWith('/')
}

/** 拼接工程根目录与相对路径，保留原路径的分隔符风格。 */
export function joinPath(root: string, rel: string): string {
  if (!root) return ''
  if (isAbsolutePath(rel)) return rel
  const sep = root.includes('\\') && !root.includes('/') ? '\\' : '/'
  return root.replace(/[\\/]+$/, '') + sep + rel.replace(/^[\\/]+/, '')
}

/** 剪贴板写入：优先 Electron 主进程，浏览器再退到 Clipboard API / execCommand。 */
export async function copyText(text: string): Promise<boolean> {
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

export function useTabs(store: AppStore, t: Translate, notifyClosed: (names: string[]) => void) {
  const mainRef = useTemplateRef<HTMLElement>('mainRef')
  const tabMenuRef = useTemplateRef<HTMLElement>('tabMenuRef')
  /** wxr 2026-12-06：标签右键菜单状态（fixed 定位，坐标取鼠标位置）。 */
  const tabMenu = ref({ visible: false, x: 0, y: 0, key: '' })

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

  /** 单个/批量关闭前的未保存确认；把具体文件名列出来，别只说“有 N 个”。 */
  async function confirmClose(keys: string[]): Promise<boolean> {
    const dirtyTabs = store.tabs.filter((t) => keys.includes(t.key) && t.dirty)
    if (!dirtyTabs.length) return true
    const shown = dirtyTabs
      .slice(0, 3)
      .map((x) => x.title)
      .join('、')
    const names = dirtyTabs.length > 3 ? `${shown} 等 ${dirtyTabs.length} 个文件` : shown
    try {
      await ElMessageBox.confirm(t('app.closeDirtyDetail', { names, n: dirtyTabs.length }), t('app.closeDirtyTitle'), {
        type: 'warning',
        confirmButtonText: t('app.closeConfirm'),
        cancelButtonText: t('app.cancel'),
      })
      return true
    } catch {
      return false
    }
  }

  /** 统一关闭流程：确认 → 留版 → 关闭 → 轻量提示。 */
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
      try {
        await api.historySession(p, t.text, '关闭时自动留版')
      } catch {
        /* 留版失败不挡关闭 */
      }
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
    void copyPathOf(store.activeTabKey)
  }
  function revealActiveFile() {
    void revealPathOf(store.activeTabKey)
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

  return {
    mainRef,
    tabMenuRef,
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
    confirmClose,
    closeTabsWithFeedback,
    copyPathOf,
    revealPathOf,
    copyActivePath,
    revealActiveFile,
    saveAll,
    saveActive,
    saveAsActive,
    closeActive,
  }
}
