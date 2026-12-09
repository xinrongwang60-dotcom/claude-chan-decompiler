/**
 * useFileOpen —— 打开文件 / 工程 / 压缩包 / 办公文档 / 媒体 / 二进制的统一入口
 * （v3.17.2 从 App.vue 抽出）
 *
 * 这里集中了「一个路径到底该用哪种方式打开」的全部判断，判断顺序不能随便调：
 *
 *   1. 扩展名先给一个初判（kindOfPath）；
 *   2. 扩展名是 text / other 时，再按魔数嗅探一次 —— PDF、压缩包、class、dex
 *      伪装成 .txt 时也必须走正确链路，不能让后端把二进制吐成乱码；
 *   3. 嗅探不出类型但确实是二进制的，进十六进制查看器，而不是报错；
 *   4. 剩下的一律进「解包工程」流程（jar / war / apk / aar / zip / 目录 ...）。
 *
 * 嗅探失败永远不能挡住打开本身，所有 catch 都退回扩展名链路。
 */
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { baseName, kindOfPath } from '@/utils/fileKind'
import { api } from '@/api/client'
import { toast } from '@/composables/toast'
import type { useAppStore } from '@/stores/app'

type AppStore = ReturnType<typeof useAppStore>
type Translate = ReturnType<typeof useI18n>['t']

export function useFileOpen(store: AppStore, t: Translate) {
  /** v3.10.6：打开大文件时的状态栏反馈，避免用户以为没反应。 */
  const openingName = ref('')
  /** v3.14.0：拖放遮罩。 */
  const dragging = ref(false)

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
    try {
      await api.historyOpen(path)
    } catch {
      /* 历史备份失败不能挡住打开 */
    }
  }

  /** 统一打开反馈：新开 / 复用区分开，带动画通知卡；可点「定位」在文件管理器显示。 */
  function notifyOpened(name: string, label = '', reused = false, fullPath = '') {
    const suffix = label ? `${label} · ` : ''
    const w = window as any
    const canLocate = !!fullPath && !!w.ccElectron?.showItemInFolder
    const action = canLocate
      ? { label: t('app.openLocation'), run: () => w.ccElectron.showItemInFolder(fullPath) }
      : undefined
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
      if (
        kind === 'office' ||
        kind === 'image' ||
        kind === 'audio' ||
        kind === 'video' ||
        kind === 'pdf' ||
        kind === 'text' ||
        kind === 'archive' ||
        kind === 'binary'
      ) {
        const reused = isStandaloneOpen(path)
        try {
          if (kind === 'office') await store.openOffice(path)
          else if (kind === 'archive') await store.openArchive(path)
          // v3.10.6 修复：PDF 必须走媒体流式预览，不能当普通文本读。
          else if (kind === 'image' || kind === 'audio' || kind === 'video' || kind === 'pdf')
            await store.openMedia(path)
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
          const sniff = preSniff || (await api.sniffFile(path))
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
        try {
          await handleOpen(p)
          opened++
        } catch {
          /* 单个失败不影响其它 */
        }
      }
      if (opened > 0) openingName.value = ''
    } catch {
      /* 拉取失败不影响正常使用 */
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
      try {
        await handleOpen(p)
        ok++
      } catch {
        failed++
      }
    }
    if (paths.length > 1) {
      const summary = t('app.bulkOpenResult', { ok, failed })
      if (failed) toast.warning(t('app.bulkOpenTitle'), summary, { duration: 3000 })
      else toast.success(t('app.bulkOpenTitle'), summary, { duration: 2800 })
    }
  }

  return {
    openingName,
    dragging,
    filePathOf,
    kindName,
    isStandaloneOpen,
    notifyOpened,
    notifyClosed,
    openDemo,
    handleOpen,
    drainStartupFiles,
    onDragOver,
    onDragLeave,
    onDropFiles,
  }
}
