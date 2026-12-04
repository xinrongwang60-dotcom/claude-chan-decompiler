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
import { api, bootstrap, type TreeFile, type NavTarget } from '@/api/client'
import { i18n } from '@/locales'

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

    /** 标签页 */
    tabs: [] as TabItem[],
    activeTabKey: '',

    /** AI 面板显隐（默认关闭，与 v3.8.0 Swing 侧策略一致） */
    aiVisible: false,

    /** 引擎 */
    engines: [] as { name: string; available: boolean; reason: string }[],
    currentEngine: '',

    /** 界面偏好 */
    lang: 'zh',
    fontSize: 13,
    scale: 100,
    theme: 'dark',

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
        this.theme = cfg.theme || 'dark'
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

    /** 打开一个文件到标签页。 */
    async openFile(rel: string) {
      const exist = this.tabs.find((t) => t.rel === rel)
      if (exist) {
        this.activeTabKey = exist.key
        return exist
      }
      const r = await api.readFile(rel)
      const tab: TabItem = {
        key: `${rel}#${Date.now()}`,
        rel,
        title: rel.split('/').pop() || rel,
        text: r.text ?? '',
        dirty: false,
        binary: !!r.binary,
      }
      this.tabs.push(tab)
      this.activeTabKey = tab.key
      return tab
    },

    /** 关闭标签页。 */
    closeTab(key: string) {
      const i = this.tabs.findIndex((t) => t.key === key)
      if (i < 0) return
      this.tabs.splice(i, 1)
      if (this.activeTabKey === key) {
        const next = this.tabs[Math.min(i, this.tabs.length - 1)]
        this.activeTabKey = next ? next.key : ''
      }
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
      await api.writeFile(t.rel, t.text)
      t.dirty = false
    },

    /** 保存全部。 */
    async saveAll() {
      for (const t of this.tabs) {
        if (t.dirty) await api.writeFile(t.rel, t.text)
        t.dirty = false
      }
    },

    /** 切换 AI 面板。 */
    toggleAi() {
      this.aiVisible = !this.aiVisible
    },
  },
})
