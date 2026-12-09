/**
 * toast.ts —— 全局美观通知（v3.14.0）
 *
 * 替代零散的 ElMessage：统一的成功/信息/警告/错误卡片，带动画与进度条。
 * 用法：toast.success('已打开', 'C:\\path\\file.txt') / toast.info(...) 等。
 * 组件 ToastHost.vue 在 App.vue 挂载一次即可。
 */
export type ToastType = 'success' | 'info' | 'warning' | 'error'

/** 卡片内可选操作按钮（v3.14.1） */
export interface ToastAction {
  label: string
  run: () => void | Promise<void>
}

export interface ToastOptions {
  duration?: number
  /** 副标题是否是可复制的路径（点击可复制） */
  copyable?: boolean
  /** 卡片内操作按钮，点击后执行并关闭卡片 */
  action?: ToastAction
}

export interface ToastItem {
  id: number
  type: ToastType
  title: string
  detail?: string
  duration: number
  copyable?: boolean
  action?: ToastAction
}

const items: ToastItem[] = []
const listeners = new Set<() => void>()
let seq = 0
/** 最多同时显示几条，避免刷屏 */
const MAX = 5

function emit() {
  for (const fn of listeners) fn()
}
function subscribe(fn: () => void): () => void {
  listeners.add(fn)
  return () => listeners.delete(fn)
}

function push(type: ToastType, title: string, detail?: string, opts?: ToastOptions) {
  const item: ToastItem = {
    id: ++seq,
    type,
    title: String(title ?? ''),
    detail: detail ? String(detail) : undefined,
    duration: opts?.duration ?? 3200,
    copyable: !!opts?.copyable,
    action: opts?.action,
  }
  items.push(item)
  while (items.length > MAX) items.shift()
  emit()
  return item.id
}

function dismiss(id: number) {
  const i = items.findIndex((x) => x.id === id)
  if (i >= 0) {
    items.splice(i, 1)
    emit()
  }
}

function clear() {
  items.length = 0
  emit()
}

export const toast = {
  items,
  subscribe,
  dismiss,
  clear,
  success: (title: string, detail?: string, opts?: ToastOptions) => push('success', title, detail, opts),
  info: (title: string, detail?: string, opts?: ToastOptions) => push('info', title, detail, opts),
  warning: (title: string, detail?: string, opts?: ToastOptions) => push('warning', title, detail, opts),
  error: (title: string, detail?: string, opts?: ToastOptions) => push('error', title, detail, opts),
}
