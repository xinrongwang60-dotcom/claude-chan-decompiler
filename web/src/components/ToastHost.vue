<script setup lang="ts">
/**
 * ToastHost.vue —— 全局美观通知宿主（v3.14.0）
 *
 * 右上角堆叠卡片：类型图标 + 彩色条 + 标题/详情 + 自动消失进度条 + 滑入动画。
 * 数据来自 composables/toast.ts，App.vue 挂载一次即可。
 */
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast, type ToastItem, type ToastType } from '@/composables/toast'

const { t } = useI18n()
const list = ref<ToastItem[]>([])
let unsub: (() => void) | null = null

function sync() { list.value = toast.items.slice() }

function iconOf(type: ToastType): string {
  return type === 'success' ? '✓' : type === 'error' ? '✕' : type === 'warning' ? '!' : 'i'
}

function close(id: number) { toast.dismiss(id) }

/** 进度条动画结束时关闭该卡片——纯 CSS 驱动，零 JS 定时器。 */
function onProgressEnd(item: ToastItem, e: AnimationEvent) {
  // 只认进度条自身动画（DOM 上监听器绑定在进度条元素，图标是兄弟节点不会冒泡到这里）
  if (e.target === e.currentTarget) close(item.id)
}

async function copyDetail(item: ToastItem) {
  if (!item.copyable || !item.detail) return
  try {
    await navigator.clipboard.writeText(item.detail)
    toast.success(t('app.copiedTitle'), item.detail, { duration: 1600 })
  } catch { /* 复制失败不打扰 */ }
}

onMounted(() => {
  sync()
  unsub = toast.subscribe(sync)
})
onBeforeUnmount(() => {
  if (unsub) unsub()
})
</script>

<template>
  <TransitionGroup name="toast" tag="div" class="toast-host">
    <div
      v-for="item in list"
      :key="item.id"
      class="toast-card"
      :class="'toast-' + item.type"
    >
      <span class="toast-icon">{{ iconOf(item.type) }}</span>
      <div class="toast-main">
        <div class="toast-title">{{ item.title }}</div>
        <div
          v-if="item.detail"
          class="toast-detail"
          :class="{ 'toast-copyable': item.copyable }"
          :title="item.copyable ? t('app.clickToCopy') : item.detail"
          @click="copyDetail(item)"
        >{{ item.detail }}</div>
      </div>
      <button class="toast-close" aria-label="关闭" @click="close(item.id)">×</button>
      <span
        class="toast-progress"
        :style="{ animationDuration: item.duration + 'ms' }"
        @animationend="onProgressEnd(item, $event)"
      />
    </div>
  </TransitionGroup>
</template>

<style scoped>
.toast-host {
  position: fixed;
  top: 18px;
  right: 18px;
  z-index: 9999;
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: min(380px, calc(100vw - 36px));
  pointer-events: none;
}

.toast-card {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 12px 14px 14px;
  overflow: hidden;
  pointer-events: auto;
  cursor: default;
  border: 1px solid var(--el-border-color-light);
  border-left: 3px solid var(--toast-accent);
  border-radius: 10px;
  background: var(--el-bg-color-overlay);
  box-shadow: 0 8px 28px rgba(0, 0, 0, 0.18), 0 2px 8px rgba(0, 0, 0, 0.08);
  backdrop-filter: blur(8px);
}

.toast-success { --toast-accent: var(--el-color-success); }
.toast-info { --toast-accent: var(--el-color-primary); }
.toast-warning { --toast-accent: var(--el-color-warning); }
.toast-error { --toast-accent: var(--el-color-danger); }

.toast-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
  width: 22px;
  height: 22px;
  margin-top: 1px;
  border-radius: 50%;
  color: #fff;
  font-size: 13px;
  font-weight: 700;
  line-height: 1;
  background: var(--toast-accent);
  animation: toast-pop 0.36s cubic-bezier(0.34, 1.56, 0.64, 1);
}

.toast-main { flex: 1; min-width: 0; }

.toast-title {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.5;
  color: var(--el-text-color-primary);
  word-break: break-word;
}

.toast-detail {
  margin-top: 3px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
  word-break: break-all;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.toast-copyable { cursor: pointer; }
.toast-copyable:hover { color: var(--el-color-primary); text-decoration: underline; }

.toast-close {
  flex: none;
  border: 0;
  background: transparent;
  color: var(--el-text-color-placeholder);
  font-size: 16px;
  line-height: 1;
  padding: 2px 4px;
  cursor: pointer;
  opacity: 0;
  transition: opacity 0.2s ease, color 0.2s ease;
}
.toast-card:hover .toast-close { opacity: 1; }
.toast-close:hover { color: var(--el-color-danger); }

.toast-progress {
  position: absolute;
  left: 0;
  bottom: 0;
  height: 2px;
  width: 100%;
  transform-origin: left center;
  background: var(--toast-accent);
  opacity: 0.6;
  animation-name: toast-shrink;
  animation-timing-function: linear;
  animation-fill-mode: forwards;
}
.toast-card:hover .toast-progress { animation-play-state: paused; }

/* 进入/离开动画 */
.toast-enter-active { transition: all 0.4s cubic-bezier(0.21, 1.11, 0.81, 0.99); }
.toast-leave-active { transition: all 0.28s cubic-bezier(0.55, 0, 1, 0.45); }
.toast-enter-from { opacity: 0; transform: translateX(40px) scale(0.92); }
.toast-leave-to { opacity: 0; transform: translateX(30px) scale(0.95); }
.toast-move { transition: transform 0.3s ease; }

@keyframes toast-pop {
  0% { transform: scale(0.2); opacity: 0; }
  100% { transform: scale(1); opacity: 1; }
}
@keyframes toast-shrink {
  from { transform: scaleX(1); }
  to { transform: scaleX(0); }
}
</style>
