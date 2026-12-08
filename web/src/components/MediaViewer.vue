<script setup lang="ts">
/**
 * MediaViewer.vue —— 图片 / 音频 / 视频只读预览（v3.9.0）
 *
 * 关键性能点：不读文件字节、不生成 blob，src 直接指向 /api/media/file；
 * 后端按 Range 流式输出，拖动视频进度条不会把整个文件塞进内存。
 */
import { computed, ref, watch } from 'vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()

const tab = computed(() => store.activeTab)
const url = computed(() => tab.value?.mediaUrl || '')
const kind = computed(() => tab.value?.kind || '')
const mime = computed(() => tab.value?.mime || '')

const scale = ref(1)
const rotate = ref(0)
const error = ref('')

/** v3.10.0：视频观看模式。fit=适应窗口，cover=铺满裁剪，original=原始尺寸 */
const videoFit = ref<'fit' | 'cover' | 'original'>('fit')
const videoTheater = ref(false)
const videoRef = ref<HTMLVideoElement | null>(null)
const videoClass = computed(() => [
  'cc-media-video',
  videoFit.value === 'cover' ? 'cc-video-cover' : '',
  videoFit.value === 'original' ? 'cc-video-original' : '',
])

watch(() => store.activeTabKey, () => {
  scale.value = 1
  rotate.value = 0
  error.value = ''
  videoFit.value = 'fit'
  videoTheater.value = false
})

const imgStyle = computed(() => ({
  transform: `scale(${scale.value}) rotate(${rotate.value}deg)`,
}))

function zoom(delta: number) {
  scale.value = Math.max(0.25, Math.min(4, Math.round((scale.value + delta) * 100) / 100))
}
function reset() {
  scale.value = 1
  rotate.value = 0
}
function onWheel(e: WheelEvent) {
  zoom(e.deltaY < 0 ? 0.1 : -0.1)
}
function onError() {
  error.value = '媒体加载失败：文件可能损坏，或当前浏览器不支持该编码格式；mkv/avi 等容器取决于浏览器解码能力'
}
function fullscreen() {
  const v: any = videoRef.value
  if (!v) return
  if (v.requestFullscreen) v.requestFullscreen()
  else if (v.webkitEnterFullscreen) v.webkitEnterFullscreen()
}
function fmtSize(n?: number): string {
  if (!n || n < 0) return ''
  if (n >= 1048576) return (n / 1048576).toFixed(2) + ' MB'
  if (n >= 1024) return (n / 1024).toFixed(1) + ' KB'
  return n + ' B'
}
const kindLabel = computed(() => {
  if (kind.value === 'image') return '图片'
  if (kind.value === 'audio') return '音频'
  if (kind.value === 'video') return '视频'
  return '媒体'
})
</script>

<template>
  <div v-if="tab && url" class="cc-media">
    <div v-if="!(videoTheater && kind === 'video')" class="cc-media-bar">
      <span class="cc-media-tag">{{ kindLabel }}</span>
      <span class="cc-media-name" :title="tab.title">{{ tab.title }}</span>
      <span v-if="tab.sizeBytes" class="cc-media-meta">{{ fmtSize(tab.sizeBytes) }}</span>
      <span v-if="mime" class="cc-media-meta">{{ mime }}</span>
      <span class="cc-media-note">流式预览 · 拖动进度条不占内存</span>
      <a class="cc-media-link" :href="url" target="_blank" rel="noreferrer">新窗口打开</a>
    </div>

    <template v-if="kind === 'image'">
      <div class="cc-media-tools">
        <button @click="zoom(-0.1)">缩小</button>
        <button @click="zoom(0.1)">放大</button>
        <button @click="rotate -= 90">左转</button>
        <button @click="rotate += 90">右转</button>
        <button @click="reset">重置</button>
        <span class="cc-media-zoom">{{ Math.round(scale * 100) }}%</span>
        <span class="cc-media-hint">滚轮缩放 · 自动适应窗口</span>
      </div>
      <div class="cc-media-stage" @wheel.prevent="onWheel">
        <img
          :key="url"
          :src="url"
          :alt="tab.title"
          :style="imgStyle"
          class="cc-media-image"
          @error="onError"
        />
      </div>
    </template>

    <template v-else-if="kind === 'video'">
      <div v-if="!videoTheater" class="cc-media-tools cc-video-tools">
        <button :class="{ on: videoFit === 'fit' }" @click="videoFit = 'fit'">适应窗口</button>
        <button :class="{ on: videoFit === 'cover' }" @click="videoFit = 'cover'">铺满裁剪</button>
        <button :class="{ on: videoFit === 'original' }" @click="videoFit = 'original'">原始尺寸</button>
        <button @click="fullscreen">全屏播放</button>
        <button @click="videoTheater = !videoTheater">{{ videoTheater ? '退出沉浸' : '沉浸模式' }}</button>
        <span class="cc-media-hint">{{ videoFit === 'cover' ? '画面铺满，可能裁掉边缘' : '支持拖动进度条与倍速' }}</span>
      </div>
      <div class="cc-media-stage cc-video-stage">
        <video
          :key="url"
          ref="videoRef"
          :src="url"
          :type="mime"
          :class="videoClass"
          controls
          preload="metadata"
          playsinline
          @error="onError"
          @dblclick="fullscreen"
        >当前浏览器不支持视频播放</video>
        <button v-if="videoTheater" class="cc-video-exit" title="退出沉浸模式" @click="videoTheater = false">×</button>
      </div>
    </template>

    <div v-else-if="kind === 'audio'" class="cc-media-stage cc-media-center">
      <div class="cc-audio-card">
        <div class="cc-audio-name">{{ tab.title }}</div>
        <audio
          :key="url"
          :src="url"
          :type="mime"
          controls
          preload="metadata"
          class="cc-media-audio"
          @error="onError"
        >当前浏览器不支持音频播放</audio>
      </div>
    </div>

    <div v-if="error" class="cc-media-error">{{ error }}</div>
  </div>
  <div v-else class="cc-media-idle">当前没有打开的媒体文件</div>
</template>

<style scoped>
.cc-media {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--el-bg-color);
  color: var(--el-text-color-primary);
}
.cc-media-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
  height: 34px;
  padding: 0 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  font-size: 12px;
}
.cc-media-tag {
  padding: 2px 8px;
  border-radius: 10px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}
.cc-media-name {
  max-width: 32%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cc-media-meta, .cc-media-note {
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.cc-media-note { margin-left: auto; }
.cc-media-link {
  color: var(--el-color-primary);
  text-decoration: none;
  white-space: nowrap;
}
.cc-media-tools {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: none;
  padding: 7px 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  background: var(--el-fill-color-lighter);
}
.cc-media-tools button {
  padding: 3px 10px;
  border: 1px solid var(--el-border-color);
  border-radius: 5px;
  background: var(--el-bg-color);
  color: var(--el-text-color-regular);
  font-size: 12px;
  cursor: pointer;
}
.cc-media-tools button:hover { color: var(--el-color-primary); }
.cc-media-zoom {
  min-width: 44px;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  color: var(--el-text-color-regular);
}
.cc-media-hint {
  margin-left: auto;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.cc-media-stage {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
  background:
    linear-gradient(45deg, var(--el-fill-color-lighter) 25%, transparent 25%),
    linear-gradient(-45deg, var(--el-fill-color-lighter) 25%, transparent 25%),
    linear-gradient(45deg, transparent 75%, var(--el-fill-color-lighter) 75%),
    linear-gradient(-45deg, transparent 75%, var(--el-fill-color-lighter) 75%);
  background-size: 20px 20px;
  background-position: 0 0, 0 10px, 10px -10px, -10px 0;
}
.cc-media-center { align-items: center; }
.cc-media-image {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
  transition: transform 0.12s ease-out;
  box-shadow: 0 6px 24px rgba(0, 0, 0, 0.18);
}
.cc-video-tools { background: var(--el-bg-color-overlay); }
.cc-video-tools button.on {
  border-color: var(--el-color-primary);
  color: var(--el-color-primary);
  font-weight: 600;
}
/* v3.10.0：视频用纯黑沉浸舞台，去掉棋盘格；镜头尽量占满可视区 */
.cc-video-stage {
  position: relative;
  padding: 0;
  align-items: stretch;
  justify-content: stretch;
  overflow: hidden;
  background: #000;
}
.cc-media-video {
  display: block;
  width: 100%;
  height: 100%;
  max-width: none;
  max-height: none;
  object-fit: contain;
  background: #000;
}
.cc-media-video.cc-video-cover { object-fit: cover; }
.cc-media-video.cc-video-original {
  width: auto;
  height: auto;
  max-width: 100%;
  max-height: 100%;
  margin: auto;
}
.cc-video-exit {
  position: absolute;
  top: 12px;
  right: 16px;
  width: 34px;
  height: 34px;
  border: 1px solid rgba(255, 255, 255, 0.35);
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.45);
  color: #fff;
  font-size: 20px;
  line-height: 1;
  cursor: pointer;
}
.cc-video-exit:hover { background: rgba(0, 0, 0, 0.72); }
.cc-audio-card {
  width: min(560px, 100%);
  padding: 24px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 12px;
  background: var(--el-bg-color-overlay);
  box-shadow: 0 8px 28px rgba(0, 0, 0, 0.12);
}
.cc-audio-name {
  margin-bottom: 14px;
  font-size: 14px;
  font-weight: 600;
  text-align: center;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cc-media-audio { width: 100%; }
.cc-media-error {
  flex: none;
  padding: 8px 12px;
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
  font-size: 12px;
}
.cc-media-idle {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
</style>
