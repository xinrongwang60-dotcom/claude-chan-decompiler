/**
 * useShortcuts —— 全局快捷键与「跳转到行」/「查找替换」开关（v3.17.2 从 App.vue 抽出）
 *
 * 约定：输入框里按 Ctrl+F / Ctrl+H 也必须生效（用户明确反馈过"Ctrl+F/H 没反应"），
 * 所以监听挂在 window 上并统一 preventDefault，不判断 e.target。
 */
import { ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { toast } from '@/composables/toast'
import type { Ref } from 'vue'
import type { useAppStore } from '@/stores/app'

type AppStore = ReturnType<typeof useAppStore>
type Translate = ReturnType<typeof useI18n>['t']

export interface ShortcutDeps {
  store: AppStore
  t: Translate
  showNav: Ref<boolean>
  saveActive: () => void
  saveAsActive: () => void
  saveAll: () => void
  closeActive: () => void
  openAudit: () => void
  openPrint: () => void
}

export function useShortcuts(deps: ShortcutDeps) {
  const { store, t, showNav } = deps
  const findDlg = ref(false)
  const findMode = ref<'find' | 'replace'>('find')

  function openFind(mode: 'find' | 'replace') {
    findMode.value = mode
    findDlg.value = true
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

  /**
   * 全局快捷键。
   * Ctrl+F 查找 / Ctrl+H 替换 / Ctrl+G 跳行 / Ctrl+S 保存 / Ctrl+Shift+S 另存为
   * Ctrl+Alt+S 保存全部 / Ctrl+Shift+A 安全审计 / Ctrl+P 打印 / Ctrl+W 关闭 / F12 跳定义
   */
  function onGlobalKey(e: KeyboardEvent) {
    const ctrl = e.ctrlKey || e.metaKey
    const k = e.key.toLowerCase()
    if (ctrl && k === 'f') {
      e.preventDefault()
      openFind('find')
    } else if (ctrl && k === 'h') {
      e.preventDefault()
      openFind('replace')
    } else if (ctrl && k === 'g') {
      e.preventDefault()
      promptGoto()
    } else if (ctrl && k === 's') {
      e.preventDefault()
      if (e.shiftKey) deps.saveAsActive()
      else if (e.altKey) deps.saveAll()
      else deps.saveActive()
    } else if (ctrl && e.shiftKey && k === 'a') {
      // v3.17.0：Ctrl+Shift+A 一键安全审计
      e.preventDefault()
      deps.openAudit()
    } else if (ctrl && k === 'p') {
      // v3.11.0：Ctrl+P 打开应用内打印中心，不再走浏览器默认打印。
      e.preventDefault()
      deps.openPrint()
    } else if (ctrl && k === 'w') {
      e.preventDefault()
      deps.closeActive()
    } else if (e.key === 'F12') {
      e.preventDefault()
      showNav.value = !showNav.value
    }
  }

  return { findDlg, findMode, openFind, promptGoto, onGlobalKey }
}
