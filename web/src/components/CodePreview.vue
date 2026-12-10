<script setup lang="ts">
/**
 * CodePreview.vue —— 只读语法高亮预览（v3.20.0）
 *
 * 给压缩包内文本条目 / 单类反编译源码用。以前 ArchiveViewer 用 <pre> 直接吐文本，
 * application.yml、logback.xml、反编译出来的 .java 全是一片黑字，用户反馈「都没有高亮」。
 *
 * 只读 Monaco，不带编辑、查找替换、保存链路，也不碰 store.activeTab——
 * 它是纯展示组件，props 进来什么就高亮什么。
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useAppStore } from '@/stores/app'
import '@/monaco-contribs'
import '@monaco-language/json/monaco.contribution.js'
import '@monaco-language/css/monaco.contribution.js'
import '@monaco-language/html/monaco.contribution.js'
import '@monaco-language/typescript/monaco.contribution.js'
import '@monaco-langs/java/register.js'
import '@monaco-langs/xml/register.js'
import '@monaco-langs/yaml/register.js'
import '@monaco-langs/ini/register.js'
import '@monaco-langs/shell/register.js'
import '@monaco-langs/javascript/register.js'
import '@monaco-langs/typescript/register.js'

import EditorWorker from 'monaco-editor/editor/editor.worker?worker'
import JsonWorker from 'monaco-editor/language/json/json.worker?worker'
import CssWorker from 'monaco-editor/language/css/css.worker?worker'
import HtmlWorker from 'monaco-editor/language/html/html.worker?worker'
import TsWorker from 'monaco-editor/language/typescript/ts.worker?worker'

const props = defineProps<{
  text: string
  language?: string
}>()

const store = useAppStore()
const host = ref<HTMLDivElement | null>(null)
let monaco: any = null
let editor: any = null
let disposed = false

function themeOf(th: string): string {
  if (th === 'light') return 'vs'
  if (th === 'aurora') return 'cc-aurora'
  return 'vs-dark'
}

async function ensureMonaco() {
  if (monaco) return monaco
  const mod = await import('@monaco-core')
  monaco = mod.default ?? mod
  const self = globalThis as any
  self.MonacoEnvironment = {
    getWorker(_: string, label: string) {
      if (label === 'json') return new JsonWorker()
      if (label === 'css' || label === 'scss' || label === 'less') return new CssWorker()
      if (label === 'html' || label === 'handlebars' || label === 'razor') return new HtmlWorker()
      if (label === 'typescript' || label === 'javascript') return new TsWorker()
      return new EditorWorker()
    },
  }
  return monaco
}

function sync() {
  if (!editor || disposed) return
  const next = props.text || ''
  if (editor.getValue() !== next) editor.setValue(next)
  const lang = props.language || 'plaintext'
  const model = editor.getModel()
  if (model && model.getLanguageId() !== lang) monaco.editor.setModelLanguage(model, lang)
  editor.setScrollTop(0)
}

onMounted(async () => {
  try {
    monaco = await ensureMonaco()
    if (disposed || !host.value) return
    editor = monaco.editor.create(host.value, {
      value: props.text || '',
      language: props.language || 'plaintext',
      theme: themeOf(store.theme),
      automaticLayout: true,
      readOnly: true,
      domReadOnly: true,
      minimap: { enabled: false },
      lineNumbers: 'on',
      renderLineHighlight: 'none',
      scrollBeyondLastLine: false,
      folding: true,
      fontSize: 12,
      lineHeight: 19,
      padding: { top: 8, bottom: 8 },
      wordWrap: 'off',
      overviewRulerLanes: 0,
      hideCursorInOverviewRuler: true,
      scrollbar: { verticalScrollbarSize: 9, horizontalScrollbarSize: 9 },
    })
    editor.updateOptions({ contextmenu: false })
  } catch (e) {
    console.error('CodePreview Monaco 加载失败', e)
  }
})

watch(
  () => [props.text, props.language],
  () => sync(),
)
watch(
  () => store.theme,
  (th) => {
    if (monaco) monaco.editor.setTheme(themeOf(th))
  },
)

onBeforeUnmount(() => {
  disposed = true
  if (editor) {
    editor.dispose()
    editor = null
  }
})
</script>

<template>
  <div ref="host" class="cc-code-preview" />
</template>

<style scoped>
.cc-code-preview {
  width: 100%;
  height: 100%;
  min-height: 120px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  overflow: hidden;
  background: var(--el-fill-color-blank);
}
</style>
