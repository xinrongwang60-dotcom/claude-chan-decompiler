/**
 * stores/app.ts —— Claude 大小姐反编译工坊 · Vue 前端全局状态
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 管理：当前工程、文件树、打开的标签页、AI 面板显隐、引擎状态、主题字号。
 */

import { defineStore } from 'pinia'
import { api, bootstrap, mediaFileUrl, type TreeFile, type NavTarget } from '@/api/client'
import { i18n } from '@/locales'

export type ContentKind = 'text' | 'office' | 'image' | 'audio' | 'video' | 'pdf' | 'binary' | 'archive'

export interface ArchiveEntry {
  path: string
  name: string
  dir: boolean
  size: number
  kind: string
}

export interface ArchiveViewData {
  path: string
  name: string
  chain: string[]
  current: string
  entries: ArchiveEntry[]
  total: number
  truncated: boolean
  /** 当前选中的条目路径 */
  selected?: string
}

export interface OfficeCell {
  ref: string
  v: string
  t: string
  /** 公式正文（已还原 shared / array 公式）；不存在则为普通值单元格 */
  f?: string
  /** 原始样式序号 */
  s?: string
}

export interface OfficeMergedRange {
  ref: string
  r1: number
  c1: number
  r2: number
  c2: number
}

export interface OfficeSheet {
  name: string
  /** visible / hidden / veryHidden */
  state?: string
  /** 使用区域，如 A1:D120 */
  dimension?: string
  rows: string[][]
  /** 与 rows 并行的富单元格矩阵，含公式与类型 */
  cells?: (OfficeCell | null)[][]
  merged?: OfficeMergedRange[]
  formulaCount?: number
  /** v3.10.7：工作表内嵌图片部件 */
  images?: string[]
  truncated?: boolean
  error?: string
}

export interface OfficeViewData {
  kind: 'word' | 'excel' | 'ppt' | 'odf' | 'epub'
  text: string
  blocks?: {
    type: string
    text?: string
    style?: string
    label?: string
    rows?: string[][]
    src?: string
    name?: string
    chart?: OfficeChart
  }[]
  sheets?: OfficeSheet[]
  slides?: {
    index: number
    lines: string[]
    notes?: string[]
    error?: string
    images?: string[]
    charts?: { src: string; chart: OfficeChart }[]
  }[]
  chapters?: { title: string; lines: string[] }[]
  attachments?: { path: string; name: string; size: number; kind: string }[]
  /** v3.10.7：没有 drawing 关系时，工作簿级兜底图片 */
  images?: string[]
  warnings?: string[]
  formulaCount?: number
}

export interface OfficeChart {
  title: string
  series: { name: string; categories: string[]; values: string[] }[]
}

/**
 * v3.17.0：工作区根。
 * 一个根 = 用户打开的某个 jar / apk / 目录 / 单文件；左侧树按根分组展示。
 */
export interface RootItem {
  id: string
  path: string
  name: string
  /** folder / apk / dex / class / archive / file */
  kind: string
  classCount: number
  fileCount: number
  singleFile: boolean
  active: boolean
}

export interface TabItem {
  /** 唯一 key */
  key: string
  /** 工程内相对路径 */
  rel: string
  /** 显示名 */
  title: string
  /** 文件内容 */
  text: string
  /** 是否被修改过（未保存） */
  dirty: boolean
  /** 是否为二进制/不可编辑 */
  binary: boolean
  /** wxr 2026-12-06：当前文件编码（保存按此编码写回） */
  encoding: string
  /** v3.9.0：原始文件字节数（右上角统计用，后端返回，前端不重复读磁盘） */
  sizeBytes?: number
  /** v3.9.0：内容类型，决定用 Monaco / OfficeViewer / MediaViewer */
  kind: ContentKind
  /** 媒体或办公文档的 MIME（用于 Viewer 提示） */
  mime?: string
  /** 独立打开的本地文件原始路径；工程内文件为空 */
  sourcePath?: string
  /** 办公文档结构化数据 */
  office?: OfficeViewData
  /** 媒体流式 URL（带 query token，后端支持 Range） */
  mediaUrl?: string
  /** 压缩包浏览状态 */
  archive?: ArchiveViewData
  /**
   * v3.18.0：压缩包内条目标签的归属信息（打开它的那个包 + 逐级 chain + 条目名）。
   * 单独存一份而不是从 rel 里解析——rel 用 `!` 分隔，而 Windows 路径与条目名都可能含 `!`，
   * 解析必然出错；结构化的三个字段才是唯一可靠来源。
   */
  archiveOrigin?: { path: string; chain: string[]; entry: string }
  /** v3.10.2：按内容嗅探到的 Monaco 语言 ID（无扩展名文件靠它高亮） */
  detectedLang?: string
  /** 按内容嗅探到的可读标签 */
  detectedLabel?: string
  /** v3.13.1：打开时的磁盘指纹（mtime+size），用于检测外部改动；无路径的标签为空 */
  diskMtime?: number
  diskSize?: number
}

/** v3.13.1：标签对应的磁盘定位参数（独立文件用 path，工程内文件用 rel）。 */
function tabDiskLoc(t: TabItem): { path?: string; rel?: string } | null {
  if (t.sourcePath) return { path: t.sourcePath }
  if (t.rel && !t.rel.startsWith('bin:')) return { rel: t.rel }
  return null
}

export const useAppStore = defineStore('app', {
  state: () => ({
    ready: false,
    version: '',
    error: '',

    /** 工程信息 */
    inputPath: '',
    tree: [] as TreeFile[],
    classCount: 0,

    /** v3.17.0：已打开的工作区根（多 jar / 多文件） */
    roots: [] as RootItem[],
    activeRootId: '',

    /** 标签页 */
    tabs: [] as TabItem[],
    activeTabKey: '',

    /** AI 面板显隐（默认关闭，与 v3.8.0 Swing 侧策略一致） */
    aiVisible: false,

    /** 引擎 */
    engines: [] as { name: string; available: boolean; reason: string }[],
    currentEngine: '',

    /** 界面偏好（wxr 2026-12-06：默认浅色，跟随设置里的主题选择） */
    lang: 'zh',
    fontSize: 13,
    scale: 100,
    theme: 'light',

    /** 导航结果 */
    navTargets: [] as NavTarget[],
  }),

  getters: {
    activeTab(state): TabItem | undefined {
      return state.tabs.find((t) => t.key === state.activeTabKey)
    },
    dirtyCount(state): number {
      return state.tabs.filter((t) => t.dirty).length
    },
    hasProject(state): boolean {
      return !!state.inputPath
    },
  },

  actions: {
    /** 应用启动：拉令牌 + 基础配置。 */
    async init() {
      try {
        const b = await bootstrap()
        this.version = b.version || (await api.ping()).version
        const cfg = await api.config()
        this.lang = cfg.lang || 'zh'
        this.fontSize = cfg.fontSize || 13
        this.scale = cfg.scale || 100
        // 与 state 默认值保持一致：新装用户是浅色主题，不是暗色
        this.theme = cfg.theme || 'light'
        // v3.8.0 wxr：语言与后端配置对齐（Swing 侧切过的语言这里也生效）
        if (cfg.lang) {
          this.lang = cfg.lang
          ;(i18n.global.locale as any).value = cfg.lang
        }
        this.ready = true
        // v3.8.0 wxr：刷新页面后恢复后端仍持有的工程上下文（否则界面显示"未打开文件"）
        await this.restoreProject()
      } catch (e: any) {
        this.error = e?.message || String(e)
      }
    },

    /**
     * v3.8.0 wxr：恢复后端已打开的工程。
     * 后端 Session 是常驻的，页面刷新/重载不会丢工程，只是前端不知道它还在。
     */
    async restoreProject() {
      try {
        const info = await api.projectInfo()
        if (info && info.input) {
          this.inputPath = info.input
          this.classCount = info.classCount || 0
          await this.refreshTree()
          await this.loadWorkspace()
          await this.loadEngines()
        }
      } catch {
        // 后端没有打开工程是正常情况，不算错误
      }
    },

    /** 打开工程（路径）。 */
    async openProject(path: string) {
      this.error = ''
      try {
        const r = await api.openProject(path)
        this.inputPath = path
        this.classCount = r.classCount
        await this.refreshTree()
        await this.loadWorkspace()
        await this.loadEngines()
        return r
      } catch (e: any) {
        this.error = e?.message || String(e)
        throw e
      }
    },

    /** 刷新文件树。 */
    async refreshTree() {
      const r = await api.tree()
      this.tree = r.files || []
      this.classCount = r.classCount || 0
    },

    /** v3.17.0：刷新工作区根列表（多 jar / 多文件）。 */
    async loadWorkspace() {
      try {
        const r = await api.workspaceList()
        this.roots = r.roots || []
        this.activeRootId = r.activeId || ''
      } catch {
        // 老后端没有 workspace 接口时静默降级为单工程模式
        this.roots = []
        this.activeRootId = ''
      }
    },

    /** v3.17.0：切换到另一个根（只换指针，秒切，不重新解包）。 */
    async activateRoot(id: string) {
      if (!id || id === this.activeRootId) return
      const r = await api.workspaceActivate(id)
      this.activeRootId = r.activeId || id
      this.inputPath = r.input || this.inputPath
      for (const x of this.roots) x.active = x.id === this.activeRootId
      await this.refreshTree()
    },

    /** v3.17.0：关闭某个根；关活动根时后端自动切到下一个。 */
    async closeRoot(id: string) {
      const r = await api.workspaceClose(id)
      this.activeRootId = r.activeId || ''
      this.inputPath = r.input || ''
      await this.loadWorkspace()
      if (this.inputPath) {
        await this.refreshTree()
      } else {
        this.tree = []
        this.classCount = 0
      }
    },

    /** 载入引擎信息。 */
    async loadEngines() {
      const r = await api.engines()
      this.engines = r.engines || []
      this.currentEngine = r.current
    },

    /** 切换引擎。 */
    async useEngine(name: string) {
      const r = await api.useEngine(name)
      this.currentEngine = r.engine
      await this.refreshTree()
    },

    /**
     * wxr 2026-12-06：统一 rel 口径。
     * 搜索/引用/导航返回的是反编译后的 .java 相对路径，而文件树和读取接口用 .class；
     * 这里优先映射回树里存在的 .class，避免跳转报「找不到 class 文件: xxx.java」。
     */
    normalizeRel(rel: string): string {
      const r = (rel || '').replace(/\\/g, '/')
      if (!r.endsWith('.java')) return r
      const cls = r.slice(0, -5) + '.class'
      if (this.tree.some((f) => f.path === cls)) return cls
      return r
    },

    /**
     * v3.13.0：打开工程树/文件夹树里的文件。
     * 先嗅探真实类型再分流——否则 dll/exe 会被 TextLoader 读成「0 个字符」的空白页，
     * docx/png/mp4 在文件夹树里也会当文本打开。这样每一级目录的文件都能正确查看。
     */
    async openFile(rel: string) {
      rel = this.normalizeRel(rel)
      const exist = this.tabs.find((t) => t.rel === rel)
      if (exist) {
        this.activeTabKey = exist.key
        return exist
      }
      // v3.13.0：嗅探到的磁盘真实路径回填到标签，历史面板据此关联版本历史。
      let realPath = ''
      // .class / .java 仍走反编译链路，不嗅探（保持原有语义）
      if (!rel.endsWith('.class') && !rel.endsWith('.java')) {
        try {
          const sniff = await api.sniffRel(rel)
          const real = sniff.path || ''
          realPath = real
          if (sniff.kind === 'pdf' || sniff.kind === 'image' || sniff.kind === 'audio' || sniff.kind === 'video') {
            if (real) return this.openMedia(real)
          }
          if (sniff.kind === 'archive') {
            if (real) return this.openArchive(real)
          }
          if (sniff.kind === 'office') {
            if (real) return this.openOffice(real)
          }
          // 原生二进制：dll/exe/so 等， sniff.binary 且不是上面几类
          if (sniff.binary && sniff.kind !== 'text') {
            return this.openBinary(real || rel, sniff.size, rel)
          }
        } catch {
          // 嗅探失败退回原文本链路，不影响 jar 内文件
        }
      }
      const r = await api.readFile(rel)
      const tab: TabItem = {
        key: `${rel}#${Date.now()}`,
        rel,
        title: rel.split('/').pop() || rel,
        text: r.text ?? '',
        dirty: false,
        binary: !!r.binary,
        encoding: r.encoding || 'UTF-8',
        sizeBytes: r.size,
        kind: r.binary ? 'binary' : 'text',
        sourcePath: realPath,
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** 独立文件标签复用：rel 用 doc: 前缀与工程内文件区分。 */
    standaloneTabBase(path: string) {
      const rel = 'doc:' + path
      const parts = path.split(/[\\/]/)
      return { rel, title: parts[parts.length - 1] || path }
    },

    /** 兼容旧调用：普通文本直接打开。 */
    async openDocument(path: string) {
      return this.openTextDocument(path)
    },

    /** 普通文本：可编辑并按原编码保存回本地路径。 */
    async openTextDocument(path: string) {
      const base = this.standaloneTabBase(path)
      const exist = this.tabs.find((t) => t.rel === base.rel)
      if (exist) {
        this.activeTabKey = exist.key
        return exist
      }
      const r = await api.readDocument(path)
      // v3.11.1 wxr：后端按魔数拦下二进制后，这里做最终分流，绝不再把乱码塞进编辑器。
      if (r.binary || (r as any).blocked) {
        const sniffKind = (r as any).kind || 'binary'
        if (sniffKind === 'pdf') return this.openMedia(path)
        if (sniffKind === 'archive') return this.openArchive(path)
        if (sniffKind === 'class' || sniffKind === 'dex') return this.openProject(path)
        throw new Error((r.label || '二进制文件') + '不能按文本打开，请使用对应的预览或反编译入口')
      }
      const tab: TabItem = {
        key: `${base.rel}#${Date.now()}`,
        rel: base.rel,
        title: base.title,
        text: r.text ?? '',
        dirty: false,
        binary: !!r.binary,
        encoding: r.encoding || 'UTF-8',
        sizeBytes: r.size,
        kind: 'text',
        mime: 'text/plain',
        sourcePath: path,
        detectedLang: r.lang,
        detectedLabel: r.label,
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** 办公文档：结构化只读预览，绝不把抽取文本写回 docx/xlsx/pptx。 */
    async openOffice(path: string) {
      const base = this.standaloneTabBase(path)
      const exist = this.tabs.find((t) => t.rel === base.rel)
      if (exist) {
        this.activeTabKey = exist.key
        return exist
      }
      const r = await api.analyzeDocument(path)
      const tab: TabItem = {
        key: `${base.rel}#${Date.now()}`,
        rel: base.rel,
        title: base.title,
        text: r.text ?? '',
        dirty: false,
        binary: true,
        encoding: '-',
        sizeBytes: r.size,
        kind: 'office',
        mime: 'application/vnd.openxmlformats-officedocument',
        sourcePath: path,
        office: r,
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** v3.10.0：打开压缩包为左侧树浏览标签。 */
    async openArchive(path: string) {
      const base = this.standaloneTabBase(path)
      const exist = this.tabs.find((t) => t.rel === base.rel)
      if (exist) {
        this.activeTabKey = exist.key
        return exist
      }
      const r = await api.archiveTree(path, [])
      const tab: TabItem = {
        key: `${base.rel}#${Date.now()}`,
        rel: base.rel,
        title: base.title,
        text: '',
        dirty: false,
        binary: true,
        encoding: '-',
        kind: 'archive',
        sourcePath: path,
        archive: {
          path,
          name: r.name || base.title,
          chain: [],
          current: r.current,
          entries: r.entries || [],
          total: r.total || 0,
          truncated: !!r.truncated,
        },
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** v3.15.0：选中压缩包内条目（左侧树与中间预览共享）。 */
    selectArchiveEntry(key: string, path: string) {
      const t = this.tabs.find((x) => x.key === key)
      if (t?.archive) t.archive.selected = path
    },

    /** 压缩包内"进入下一级压缩包"：把当前条目压入 chain 并重新列目录。 */
    async enterArchive(key: string, entry: string) {
      const t = this.tabs.find((x) => x.key === key)
      if (!t?.archive) return
      const chain = t.archive.chain.concat([entry])
      const r = await api.archiveTree(t.archive.path, chain)
      t.archive.chain = chain
      t.archive.current = r.current
      t.archive.entries = r.entries || []
      t.archive.total = r.total || 0
      t.archive.truncated = !!r.truncated
      t.archive.selected = undefined
    },

    /** 返回上一级压缩包。 */
    async leaveArchive(key: string) {
      const t = this.tabs.find((x) => x.key === key)
      if (!t?.archive || !t.archive.chain.length) return
      const chain = t.archive.chain.slice(0, -1)
      const r = await api.archiveTree(t.archive.path, chain)
      t.archive.chain = chain
      t.archive.current = r.current
      t.archive.entries = r.entries || []
      t.archive.total = r.total || 0
      t.archive.truncated = !!r.truncated
      t.archive.selected = undefined
    },

    /** 压缩包内文本文件：读成独立标签（v3.18.0 起可直接编辑并原地回写）。 */
    async openArchiveText(key: string, entry: string) {
      const t = this.tabs.find((x) => x.key === key)
      if (!t?.archive) return
      const r = await api.archiveRead(t.archive.path, t.archive.chain, entry)
      const rel = `archive:${t.archive.path}!${t.archive.chain.join('!')}!${entry}`
      const tab: TabItem = {
        key: `${rel}#${Date.now()}`,
        rel,
        title: entry.split(/[\\/]/).pop() || entry,
        text: r.text || '',
        dirty: false,
        binary: false,
        encoding: r.encoding || 'UTF-8',
        sizeBytes: r.size,
        kind: 'text',
        mime: 'text/plain',
        archiveOrigin: { path: t.archive.path, chain: t.archive.chain.slice(), entry },
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** 压缩包内办公文档：结构化预览（只读，sourcePath 为空）。 */
    async openArchiveOffice(key: string, entry: string) {
      const t = this.tabs.find((x) => x.key === key)
      if (!t?.archive) return
      const r = await api.archiveAnalyze(t.archive.path, t.archive.chain, entry)
      const rel = `archive:${t.archive.path}!${t.archive.chain.join('!')}!${entry}`
      const tab: TabItem = {
        key: `${rel}#${Date.now()}`,
        rel,
        title: entry.split(/[\\/]/).pop() || entry,
        text: r.text || '',
        dirty: false,
        binary: true,
        encoding: '-',
        sizeBytes: r.size,
        kind: 'office',
        office: r as unknown as OfficeViewData,
        archiveOrigin: { path: t.archive.path, chain: t.archive.chain.slice(), entry },
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** v3.10.0：XLSX 单元格写回后，用分析结果刷新当前标签，不重复打开新标签。 */
    async editOfficeCell(key: string, sheet: string, ref: string, value: string, formula: boolean) {
      const t = this.tabs.find((x) => x.key === key)
      if (!t || t.kind !== 'office' || !t.sourcePath) throw new Error('当前不是可编辑的办公文档')
      const r = await api.editDocumentCell(t.sourcePath, sheet, ref, value, formula)
      const fresh = await api.analyzeDocument(t.sourcePath)
      t.office = fresh as unknown as OfficeViewData
      t.text = fresh.text || ''
      t.sizeBytes = fresh.size ?? t.sizeBytes
      t.dirty = false
      return r
    },

    /**
     * v3.13.0：原生二进制（dll/exe/so/dylib...）十六进制查看标签。
     * @param sourcePath 绝对路径（工程树文件由 sniff 解析出的真实路径）
     * @param size 文件字节数
     * @param rel 工程内 rel（用于二进制接口兜底），传空则用 sourcePath
     */
    async openBinary(sourcePath: string, size = 0, rel = '') {
      const key = 'bin:' + (sourcePath || rel)
      const exist = this.tabs.find((t) => t.rel === key)
      if (exist) {
        this.activeTabKey = exist.key
        return exist
      }
      const title = (sourcePath || rel).split(/[\\/]/).pop() || '二进制'
      const tab: TabItem = {
        key: `${key}#${Date.now()}`,
        rel: key,
        title,
        text: '',
        dirty: false,
        binary: true,
        encoding: 'hex',
        sizeBytes: size,
        kind: 'binary',
        sourcePath: sourcePath || '',
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** 图片/音频/视频：只存流式 URL，文件字节不进前端内存。 */
    async openMedia(path: string) {
      const base = this.standaloneTabBase(path)
      const exist = this.tabs.find((t) => t.rel === base.rel)
      if (exist) {
        this.activeTabKey = exist.key
        return exist
      }
      const r = await api.mediaInfo(path)
      const tab: TabItem = {
        key: `${base.rel}#${Date.now()}`,
        rel: base.rel,
        title: base.title,
        text: '',
        dirty: false,
        binary: true,
        encoding: '-',
        sizeBytes: r.size,
        kind: r.kind,
        mime: r.mime,
        sourcePath: path,
        mediaUrl: mediaFileUrl(path),
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** 关闭标签页。 */
    closeTab(key: string) {
      this.closeTabs([key])
    },

    /**
     * wxr 2026-12-06：批量关闭标签页。
     * 关闭后若当前激活标签被移除，优先选原位置右侧的第一个，否则选最后一个。
     */
    closeTabs(keys: string[]) {
      if (!keys.length) return
      const drop = new Set(keys)
      const active = this.activeTabKey
      const old = this.tabs
      const activeIdx = old.findIndex((t) => t.key === active)
      this.tabs = old.filter((t) => !drop.has(t.key))
      if (!drop.has(active)) return
      if (!this.tabs.length) {
        this.activeTabKey = ''
        return
      }
      // v3.17.2 修复：此前用「旧数组下标」直接索引「过滤后的新数组」，
      // 批量关闭（含激活项左侧的标签）时会跳过右邻、误选更靠后的标签。
      // 正确语义是「原激活项右侧第一个仍存活的标签」，右侧没有才退回最后一个。
      let next = ''
      for (let i = activeIdx + 1; i < old.length; i++) {
        if (!drop.has(old[i].key)) {
          next = old[i].key
          break
        }
      }
      if (!next) next = this.tabs[this.tabs.length - 1].key
      this.activeTabKey = next
    },

    /** 关闭除指定标签外的其他标签。 */
    closeOtherTabs(key: string) {
      this.closeTabs(this.tabs.filter((t) => t.key !== key).map((t) => t.key))
    },

    /** 关闭指定标签左侧的全部标签。 */
    closeLeftTabs(key: string) {
      const i = this.tabs.findIndex((t) => t.key === key)
      if (i <= 0) return
      this.closeTabs(this.tabs.slice(0, i).map((t) => t.key))
    },

    /** 关闭指定标签右侧的全部标签。 */
    closeRightTabs(key: string) {
      const i = this.tabs.findIndex((t) => t.key === key)
      if (i < 0 || i >= this.tabs.length - 1) return
      this.closeTabs(this.tabs.slice(i + 1).map((t) => t.key))
    },

    /** 关闭全部标签。 */
    closeAllTabs() {
      this.closeTabs(this.tabs.map((t) => t.key))
    },

    /** 更新标签内容（编辑时）。 */
    updateText(key: string, text: string) {
      const t = this.tabs.find((x) => x.key === key)
      if (!t) return
      if (t.text !== text) {
        t.text = text
        t.dirty = true
      }
    },

    /** 保存当前标签。 */
    async saveTab(key: string) {
      const t = this.tabs.find((x) => x.key === key)
      if (!t) return
      if (t.kind === 'office') throw new Error('办公文档为只读预览，请用原软件修改')
      if (t.kind === 'image' || t.kind === 'audio' || t.kind === 'video' || t.kind === 'pdf')
        throw new Error('媒体 / PDF 文件为只读预览')
      // v3.18.0：压缩包内文本条目改为**原地回写**，保存即生效。
      // 以前这里直接抛「只读预览」，用户改一行 META-INF 配置也只能解压重打包。
      if (t.archiveOrigin) {
        const o = t.archiveOrigin
        const r = await api.archiveWrite(o.path, o.chain, o.entry, t.text, t.encoding)
        t.dirty = false
        t.sizeBytes = r.size
        // 通知左侧树与压缩包预览：条目大小变了，别继续显示旧值
        window.dispatchEvent(
          new CustomEvent('cc-archive-changed', {
            detail: { path: o.path, entry: o.entry, size: r.size },
          }),
        )
        return
      }
      if (t.rel.startsWith('archive:')) throw new Error('压缩包内文件缺少归属信息，请重新打开后再编辑')
      await api.writeFile(t.rel, t.text, t.encoding)
      t.dirty = false
      // v3.13.1：保存后刷新基线，避免自己的写回被误判成「外部改动」。
      void this.refreshDiskStat(t)
    },

    /** 保存全部：单个失败不影响其余文件，最后汇总错误。 */
    async saveAll() {
      const failed: string[] = []
      for (const t of this.tabs) {
        if (!t.dirty) continue
        try {
          await this.saveTab(t.key)
        } catch (e: any) {
          failed.push(t.title + '：' + (e?.message || String(e)))
        }
      }
      if (failed.length) {
        throw new Error(
          failed.length + ' 个文件保存失败：\n' + failed.slice(0, 5).join('\n') + (failed.length > 5 ? '\n…' : ''),
        )
      }
    },

    /**
     * wxr 2026-12-06：按新编码重新读取当前文件（编码转换）。
     * 会丢弃未保存修改，调用方负责先确认。
     */
    async reloadEncoding(encoding: string) {
      const t = this.activeTab
      if (!t || (t.kind !== 'text' && t.kind !== 'binary')) return
      const r = await api.readFile(t.rel, encoding)
      t.text = r.text ?? ''
      t.encoding = r.encoding || encoding
      t.dirty = false
      window.dispatchEvent(new Event('cc-reload-text'))
    },

    /** v3.13.1：给标签记录当前磁盘指纹（打开时建立基线）。 */
    async attachDiskStat(t: TabItem) {
      if (t.diskMtime != null) return
      const loc = tabDiskLoc(t)
      if (!loc) return
      try {
        const st = await api.statFile(loc)
        t.diskMtime = st.mtime
        t.diskSize = st.size
      } catch {
        /* 取不到指纹就跳过检测，不影响编辑 */
      }
    },

    /** v3.13.1：磁盘指纹刷新动作——把当前内容重新写回基线（保存后调用）。 */
    async refreshDiskStat(t: TabItem) {
      const loc = tabDiskLoc(t)
      if (!loc) return
      try {
        const st = await api.statFile(loc)
        t.diskMtime = st.mtime
        t.diskSize = st.size
      } catch {
        /* ignore */
      }
    },

    /**
     * v3.13.1：检测单个标签是否在外部被改动。
     * 返回 true 表示磁盘 mtime/size 与记录的基线不同。
     */
    async checkDiskChanged(t: TabItem): Promise<boolean> {
      const loc = tabDiskLoc(t)
      if (!loc) return false
      if (t.diskMtime == null) {
        await this.attachDiskStat(t)
        return false
      }
      try {
        const st = await api.statFile(loc)
        return st.mtime !== t.diskMtime || st.size !== t.diskSize
      } catch {
        return false
      }
    },

    /**
     * v3.13.1：从磁盘重新加载当前标签内容（会丢弃未保存修改，调用方负责确认）。
     * 支持文本与二进制；office/media/archive 这类只读预览返回 false，提示用户重新打开。
     */
    async reloadFromDisk(t: TabItem): Promise<boolean> {
      if (t.kind !== 'text' && t.kind !== 'binary') return false
      try {
        let r: any
        if (t.sourcePath) r = await api.readDocument(t.sourcePath)
        else r = await api.readFile(t.rel)
        t.text = r.text ?? ''
        t.dirty = false
        t.sizeBytes = r.size
        await this.refreshDiskStat(t)
        if (t.kind === 'text') {
          t.detectedLang = r.lang || t.detectedLang
          window.dispatchEvent(new Event('cc-reload-text'))
        } else if (t.kind === 'binary') {
          // v3.14.0：二进制被外部改动重载后，让查看器重新拉取头信息与分页
          window.dispatchEvent(new Event('cc-reload-binary'))
        }
        return true
      } catch {
        return false
      }
    },

    /** 切换 AI 面板。 */
    toggleAi() {
      this.aiVisible = !this.aiVisible
    },
  },
})
