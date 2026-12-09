<script setup lang="ts">
/**
 * ToastHost.vue —— 全局美观通知宿主（v3.14.1）
 *
 * 右上角堆叠卡片：类型图标 + 彩色条 + 标题/详情 + 自动消失进度条。
 * v3.14.1 加「点击感」：悬停抬升、按压下沉、点击涟漪扩散、图标弹跳、
 * 成功打勾描边动画、关闭按钮反馈、可点击卡片手型与操作按钮。
 * 数据来自 composables/toast.ts，App.vue 挂载一次即可。
 */
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast, type ToastItem, type ToastType } from '@/composables/toast'

const { t } = useI18n()
const list = ref<ToastItem[]>([])
let unsub: (() => void) | null = null

/** 每张卡片的涟漪：{id -> 涟漪列表}，点击时在鼠标位置生成一圈扩散。 */
const ripples = ref<Record<number, { key: number; x: number; y: number }[]>>({})
let rippleSeq = 0

function sync() {
  list.value = toast.items.slice()
}

function iconOf(type: ToastType): string {
  return type === 'success' ? '✓' : type === 'error' ? '✕' : type === 'warning' ? '!' : 'i'
}

function close(id: number) {
  toast.dismiss(id)
}

/** 进度条动画结束时关闭该卡片——纯 CSS 驱动，零 JS 定时器。 */
function onProgressEnd(item: ToastItem, e: AnimationEvent) {
  if (e.target === e.currentTarget) close(item.id)
}

/** 点击卡片任意位置生成涟漪（点击感），位置取鼠标相对卡片坐标。 */
function spawnRipple(item: ToastItem, e: MouseEvent) {
  const el = e.currentTarget as HTMLElement
  const rect = el.getBoundingClientRect()
  const x = e.clientX - rect.left
  const y = e.clientY - rect.top
  const arr = ripples.value[item.id] || (ripples.value[item.id] = [])
  arr.push({ key: ++rippleSeq, x, y })
  // 涟漪动画结束后由 @animationend -> clearRipple 清理
}
function clearRipple(itemId: number, key: number) {
  const cur = ripples.value[itemId]
  if (cur) ripples.value[itemId] = cur.filter((r) => r.key !== key)
}

async function copyDetail(item: ToastItem) {
  if (!item.copyable || !item.detail) return
  try {
    await navigator.clipboard.writeText(item.detail)
    toast.success(t('app.copiedTitle'), item.detail, { duration: 1600 })
  } catch {
    /* 复制失败不打扰 */
  }
}

/** 卡片主体点击：有 action 先执行 action，否则可复制时复制详情。 */
function onCardClick(item: ToastItem, e: MouseEvent) {
  spawnRipple(item, e)
  if (item.action) {
    void runAction(item)
    return
  }
  if (item.copyable) void copyDetail(item)
}
/** 执行卡片操作按钮并关闭（供主体点击与按钮点击共用）。 */
async function runAction(item: ToastItem) {
  try {
    if (item.action) await item.action.run()
  } catch {
    /* 操作失败不崩 UI */
  }
  close(item.id)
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
      :class="['toast-' + item.type, { 'toast-clickable': item.copyable || item.action }]"
      @click="onCardClick(item, $event)"
    >
      <!-- 涟漪层 -->
      <span
        v-for="r in ripples[item.id] || []"
        :key="r.key"
        class="toast-ripple"
        :style="{ left: r.x + 'px', top: r.y + 'px' }"
        @animationend="clearRipple(item.id, r.key)"
      />
      <span class="toast-icon" :class="'toast-icon-' + item.type">{{ iconOf(item.type) }}</span>
      <div class="toast-main">
        <div class="toast-title">{{ item.title }}</div>
        <div
          v-if="item.detail"
          class="toast-detail"
          :class="{ 'toast-copyable': item.copyable }"
          :title="item.copyable ? t('app.clickToCopy') : item.detail"
        >
          {{ item.detail }}
        </div>
        <button v-if="item.action" class="toast-action" @click.stop="runAction(item)">{{ item.action.label }}</button>
      </div>
      <button class="toast-close" :aria-label="t('app.toastClose')" @click.stop="close(item.id)">×</button>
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
  gap: 11px;
  padding: 13px 12px 15px 14px;
  overflow: hidden;
  pointer-events: auto;
  cursor: default;
  border: 1px solid var(--el-border-color-light);
  border-left: 3px solid var(--toast-accent);
  border-radius: 11px;
  background: var(--el-bg-color-overlay);
  box-shadow:
    0 8px 28px rgba(0, 0, 0, 0.18),
    0 2px 8px rgba(0, 0, 0, 0.08);
  backdrop-filter: blur(8px);
  transition:
    transform 0.22s cubic-bezier(0.34, 1.3, 0.64, 1),
    box-shadow 0.22s ease,
    border-color 0.22s ease;
  will-change: transform;
}

/* 悬停抬升 + 阴影加深 + 彩色氛围光 */
.toast-card:hover {
  transform: translateY(-3px);
  border-color: var(--toast-accent);
  box-shadow:
    0 14px 38px rgba(0, 0, 0, 0.24),
    0 0 0 1px color-mix(in srgb, var(--toast-accent) 30%, transparent),
    0 2px 10px rgba(0, 0, 0, 0.1);
}
/* 按下下沉——点击感 */
.toast-card:active {
  transform: translateY(-1px) scale(0.985);
}
.toast-clickable {
  cursor: pointer;
}

.toast-success {
  --toast-accent: var(--el-color-success);
}
.toast-info {
  --toast-accent: var(--el-color-primary);
}
.toast-warning {
  --toast-accent: var(--el-color-warning);
}
.toast-error {
  --toast-accent: var(--el-color-danger);
}

.toast-icon {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
  width: 24px;
  height: 24px;
  margin-top: 1px;
  border-radius: 50%;
  color: #fff;
  font-size: 14px;
  font-weight: 700;
  line-height: 1;
  background: var(--toast-accent);
  box-shadow: 0 2px 8px color-mix(in srgb, var(--toast-accent) 45%, transparent);
  animation: toast-pop 0.42s cubic-bezier(0.34, 1.7, 0.64, 1);
  transition: transform 0.22s cubic-bezier(0.34, 1.5, 0.64, 1);
}
.toast-card:hover .toast-icon {
  transform: scale(1.12) rotate(-8deg);
}

/* 成功图标打勾描边动画 */
.toast-icon-success {
  font-size: 0;
}
.toast-icon-success::after {
  content: '✓';
  font-size: 15px;
  animation: toast-check 0.4s ease 0.12s both;
}
@keyframes toast-check {
  from {
    opacity: 0;
    transform: scale(0.5) rotate(-20deg);
  }
  to {
    opacity: 1;
    transform: scale(1) rotate(0);
  }
}

.toast-main {
  position: relative;
  z-index: 1;
  flex: 1;
  min-width: 0;
}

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
  transition: color 0.2s ease;
}
.toast-copyable:hover {
  color: var(--el-color-primary);
}

.toast-action {
  position: relative;
  z-index: 2;
  margin-top: 7px;
  padding: 3px 10px;
  font-size: 11px;
  border: 1px solid var(--toast-accent);
  border-radius: 6px;
  color: var(--toast-accent);
  background: transparent;
  cursor: pointer;
  transition:
    background 0.18s ease,
    color 0.18s ease,
    transform 0.15s ease;
}
.toast-action:hover {
  background: var(--toast-accent);
  color: #fff;
}
.toast-action:active {
  transform: scale(0.92);
}

.toast-close {
  position: relative;
  z-index: 2;
  flex: none;
  border: 0;
  border-radius: 50%;
  background: transparent;
  color: var(--el-text-color-placeholder);
  font-size: 16px;
  line-height: 1;
  width: 20px;
  height: 20px;
  padding: 0;
  cursor: pointer;
  opacity: 0;
  transition:
    opacity 0.2s ease,
    color 0.2s ease,
    background 0.2s ease,
    transform 0.15s ease;
}
.toast-card:hover .toast-close {
  opacity: 1;
}
.toast-close:hover {
  color: #fff;
  background: var(--el-color-danger);
  transform: rotate(90deg);
}
.toast-close:active {
  transform: rotate(90deg) scale(0.85);
}

.toast-progress {
  position: absolute;
  z-index: 1;
  left: 0;
  bottom: 0;
  height: 2px;
  width: 100%;
  transform-origin: left center;
  background: var(--toast-accent);
  opacity: 0.55;
  animation-name: toast-shrink;
  animation-timing-function: linear;
  animation-fill-mode: forwards;
}
.toast-card:hover .toast-progress {
  animation-play-state: paused;
}

/* 点击涟漪 */
.toast-ripple {
  position: absolute;
  z-index: 0;
  width: 12px;
  height: 12px;
  margin: -6px 0 0 -6px;
  border-radius: 50%;
  background: var(--toast-accent);
  opacity: 0.35;
  pointer-events: none;
  animation: toast-ripple 0.6s ease-out forwards;
}
@keyframes toast-ripple {
  from {
    transform: scale(0.5);
    opacity: 0.4;
  }
  to {
    transform: scale(26);
    opacity: 0;
  }
}

/* 进入/离开动画 */
.toast-enter-active {
  transition: all 0.45s cubic-bezier(0.21, 1.25, 0.51, 1);
}
.toast-leave-active {
  transition: all 0.3s cubic-bezier(0.55, 0, 1, 0.45);
}
.toast-enter-from {
  opacity: 0;
  transform: translateX(48px) scale(0.88);
}
.toast-leave-to {
  opacity: 0;
  transform: translateX(36px) scale(0.92);
}
.toast-move {
  transition: transform 0.32s cubic-bezier(0.34, 1.2, 0.64, 1);
}

@keyframes toast-pop {
  0% {
    transform: scale(0.2);
    opacity: 0;
  }
  100% {
    transform: scale(1);
    opacity: 1;
  }
}
@keyframes toast-shrink {
  from {
    transform: scaleX(1);
  }
  to {
    transform: scaleX(0);
  }
}
</style>
