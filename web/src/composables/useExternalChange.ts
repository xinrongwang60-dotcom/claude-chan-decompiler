/**
 * useExternalChange —— 外部文件改动检测（v3.17.2 从 App.vue 抽出）
 *
 * 轮询当前活动标签在磁盘上的 mtime/size，与打开时记录的基线比较；
 * 变化时提示用户重新加载。同一个标签只提示一次，直到内容被重载或再次保存。
 *
 * 为什么只盯「当前活动标签」：一次打开几十个标签并发 stat 会把后端打满，
 * 其余标签切过去时由 store.checkDiskChanged 惰性建立基线即可。
 */
import { ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { toast } from '@/composables/toast'
import type { useAppStore } from '@/stores/app'

type AppStore = ReturnType<typeof useAppStore>
type Translate = ReturnType<typeof useI18n>['t']

export function useExternalChange(store: AppStore, t: Translate) {
  let timer: number | null = null
  const warned = new Set<string>()
  let checking = false

  async function checkExternalChange() {
    if (checking) return
    const tab = store.activeTab
    if (!tab || tab.dirty) return // 未保存的改动优先，交给用户自己处理
    checking = true
    try {
      if (!(await store.checkDiskChanged(tab))) {
        warned.delete(tab.key)
        return
      }
      if (warned.has(tab.key)) return
      warned.add(tab.key)
      const name = tab.title
      const readonly = tab.kind !== 'text' && tab.kind !== 'binary'
      const message = readonly ? t('app.externalChangedReadonly', { name }) : t('app.externalChanged', { name })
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
        if (e === 'cancel' || e === 'close') {
          /* 用户忽略，保留标记不再提示 */
        }
      }
    } catch {
      /* 检测失败静默 */
    } finally {
      checking = false
    }
  }

  function onWindowFocus() {
    void checkExternalChange()
  }

  function startExternalCheck() {
    if (timer != null) return
    if (store.activeTab) void store.attachDiskStat(store.activeTab)
    timer = window.setInterval(() => {
      void checkExternalChange()
    }, 4000)
    window.addEventListener('focus', onWindowFocus)
  }

  function stopExternalCheck() {
    if (timer != null) {
      window.clearInterval(timer)
      timer = null
    }
    window.removeEventListener('focus', onWindowFocus)
    warned.clear()
  }

  return { checkExternalChange, startExternalCheck, stopExternalCheck }
}
