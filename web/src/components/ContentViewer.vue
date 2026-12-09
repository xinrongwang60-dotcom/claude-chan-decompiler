<script setup lang="ts">
/**
 * ContentViewer.vue —— 按标签内容类型分发到专用查看器（v3.9.0）
 *
 * text / binary -> CodeEditor（Monaco）
 * office        -> OfficeViewer（Word 段落、Excel 工作表、PPT 幻灯片）
 * image/audio/video -> MediaViewer（Range 流式，不把文件读进内存）
 * archive           -> ArchiveViewer（左侧树逐级浏览压缩包内容）
 */
import { computed } from 'vue'
import { useAppStore } from '@/stores/app'
import CodeEditor from './CodeEditor.vue'
import OfficeViewer from './OfficeViewer.vue'
import MediaViewer from './MediaViewer.vue'
import PdfViewer from './PdfViewer.vue'
import ArchiveViewer from './ArchiveViewer.vue'
import BinaryViewer from './BinaryViewer.vue'

const store = useAppStore()

const viewer = computed(() => {
  const kind = store.activeTab?.kind
  if (kind === 'office') return OfficeViewer
  if (kind === 'image' || kind === 'audio' || kind === 'video') return MediaViewer
  if (kind === 'pdf') return PdfViewer
  if (kind === 'archive') return ArchiveViewer
  // v3.13.0：原生二进制走十六进制查看而不是空白编辑器
  if (kind === 'binary') return BinaryViewer
  return CodeEditor
})
</script>

<template>
  <component :is="viewer" />
</template>
