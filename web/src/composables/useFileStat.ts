/**
 * useFileStat —— 顶栏「文件统计」小组件逻辑（v3.17.2 从 App.vue 抽出）
 *
 * 性能约定（v3.9.0 wxr 定下，抽取时原样保留）：
 * - 原始大小直接取后端返回的字节数，不重复读磁盘；
 * - 行数 / 字符数只在「切标签」和「停止输入 350ms 后」各算一次，
 *   绝不在每次按键时全量扫文本，否则十万行文件会明显掉帧。
 */
import { computed, ref, watch } from 'vue'
import type { useAppStore } from '@/stores/app'

type AppStore = ReturnType<typeof useAppStore>

interface FileStat {
  key: string
  sizeBytes: number
  lines: number
  chars: number
  textLen: number
  stamp: string
}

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

/** 字节数格式化（1024 进制，与资源管理器口径一致）。 */
export function fmtSize(n: number): string {
  if (!n || n < 0) return '—'
  if (n >= 1048576) return (n / 1048576).toFixed(2) + ' MB'
  if (n >= 1024) return (n / 1024).toFixed(1) + ' KB'
  return n + ' B'
}

/** 计数格式化：万 / 亿，避免状态栏被长数字撑开。 */
export function fmtCount(n: number): string {
  if (n >= 100000000) return (n / 100000000).toFixed(1) + '亿'
  if (n >= 10000) return (n / 10000).toFixed(1) + '万'
  return String(n)
}

export function useFileStat(store: AppStore) {
  const statCache = new Map<string, FileStat>()
  const fileStat = ref<FileStat | null>(null)
  let statTimer = 0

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
  watch(
    () => store.activeTab?.text,
    () => {
      clearTimeout(statTimer)
      statTimer = window.setTimeout(refreshStat, 350)
    },
  )
  watch(() => [store.activeTab?.sizeBytes, store.activeTab?.encoding], refreshStat)

  /** 悬停提示：把「这个数字是怎么来的」说清楚。 */
  const statTitle = computed(() => {
    const t = store.activeTab
    const s = fileStat.value
    if (!t || !s) return '当前文件统计'
    const kindLine =
      t.kind === 'office'
        ? '办公文档（结构化只读预览）'
        : t.kind === 'image' || t.kind === 'audio' || t.kind === 'video'
          ? '媒体文件（' + (t.mime || '流式预览') + '）'
          : '文本'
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

  /** 组件卸载时清掉定时器与缓存，避免热更新后残留旧文本。 */
  function disposeFileStat() {
    clearTimeout(statTimer)
    statCache.clear()
  }

  return { fileStat, statTitle, refreshStat, disposeFileStat }
}
