/**
 * useUpdater —— 桌面端自动更新桥接（v3.17.2 从 App.vue 抽出）
 *
 * 设计要点：主进程持有唯一的更新状态机，前端只是「显示 + 触发」。
 * 因此这里不轮询、不自己算版本，只做三件事：
 *   1. 订阅主进程事件（onUpdateEvent）并把快照合并进本地 ref；
 *   2. 页面加载后补拉一次 getUpdateState，避免错过启动期事件；
 *   3. 把「状态 → 卡片文案」的映射收敛成 computed，模板里不再写 if。
 */
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { toast } from '@/composables/toast'
import type { useAppStore } from '@/stores/app'

type AppStore = ReturnType<typeof useAppStore>
type Translate = ReturnType<typeof useI18n>['t']

export interface UpdateState {
  status:
    | 'idle'
    | 'unsupported'
    | 'checking'
    | 'available'
    | 'downloading'
    | 'downloaded'
    | 'installing'
    | 'not-available'
    | 'error'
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

function blankState(): UpdateState {
  return {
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
  }
}

export function useUpdater(store: AppStore, t: Translate) {
  const updateState = ref<UpdateState>(blankState())
  const updateDismissed = ref(false)
  let unsubUpdate: (() => void) | null = null

  const updateProgress = computed(() => Math.max(0, Math.min(100, Math.round(updateState.value.percent || 0))))

  const updateCardVisible = computed(() => {
    const st = updateState.value
    const s = st.status
    // 后台检查失败（网络不通等）不打扰用户；只有手动检查失败才显示错误卡。
    const errorVisible = s === 'error' && st.manual
    return (
      !updateDismissed.value &&
      (s === 'available' || s === 'downloading' || s === 'downloaded' || s === 'installing' || errorVisible)
    )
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

  /** 接收主进程事件。只在状态切换时重新展开提示，避免下载进度每 1% 都重弹一次。 */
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

  /** 页面加载后补齐主进程已经产生的更新状态。 */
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
      const names = store.tabs
        .filter((x) => x.dirty)
        .map((x) => x.title || x.key)
        .join('、')
      try {
        await ElMessageBox.confirm(t('app.updateDirty', { names }), t('app.updateInstall'), {
          type: 'warning',
          confirmButtonText: t('app.updateInstall'),
          cancelButtonText: t('app.cancel'),
        })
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

  function disposeUpdater() {
    if (unsubUpdate) {
      try {
        unsubUpdate()
      } catch {
        /* ignore */
      }
      unsubUpdate = null
    }
  }

  return {
    updateState,
    updateProgress,
    updateCardVisible,
    updateTitle,
    updateDetail,
    applyUpdateState,
    initUpdateBridge,
    checkUpdates,
    installUpdate,
    dismissUpdate,
    openUpdateRelease,
    disposeUpdater,
  }
}
