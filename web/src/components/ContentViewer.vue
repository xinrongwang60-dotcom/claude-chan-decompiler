<script setup lang="ts">
/**
 * ContentViewer.vue —— 按标签内容类型分发到专用查看器（v3.9.0）
 *
 * text / binary -> CodeEditor（Monaco）
 * office        -> OfficeViewer（Word 段落、Excel 工作表、PPT 幻灯片）
 * image/audio/video -> MediaViewer（Range 流式，不把文件读进内存）
 */
import { computed } from 'vue'
import { useAppStore } from '@/stores/app'
import CodeEditor from './CodeEditor.vue'
import OfficeViewer from './OfficeViewer.vue'
import MediaViewer from './MediaViewer.vue'

const store = useAppStore()

const viewer = computed(() => {
  const kind = store.activeTab?.kind
  if (kind === 'office') return OfficeViewer
  if (kind === 'image' || kind === 'audio' || kind === 'video') return MediaViewer
  return CodeEditor
})
</script>

<template>
  <component :is="viewer" />
</template>
