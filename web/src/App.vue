<script setup lang="ts">
/**
 * App.vue —— Claude 大小姐反编译工坊 · Vue 前端主界面
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代原 Swing MainFrame.java（约 4400 行）的界面骨架。
 * 布局：左文件树 / 中标签页+代码区 / 右 AI 面板（默认关闭，按需展开）。
 */
import { computed, onMounted, ref } from 'vue'
import { useAppStore } from '@/stores/app'
import FileTree from '@/components/FileTree.vue'
import CodeEditor from '@/components/CodeEditor.vue'
import AiPanel from '@/components/AiPanel.vue'
import FindReplaceDialog from '@/components/FindReplaceDialog.vue'
import SearchPanel from '@/components/SearchPanel.vue'
import NavPanel from '@/components/NavPanel.vue'
import SettingsDialog from '@/components/SettingsDialog.vue'
import EnginePanel from '@/components/EnginePanel.vue'
import HistoryPanel from '@/components/HistoryPanel.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '@/api/client'

const store = useAppStore()
const findDlg = ref(false)
const findMode = ref<'find' | 'replace'>('find')
const showSearch = ref(false)
const showNav = ref(false)
const dragging = ref(false)
const showSettings = ref(false)
const showHistory = ref(false)
const showEngine = ref(false)

const dirtyLabel = computed(() => {
  const n = store.dirtyCount
  return n > 0 ? ` (${n} 个未保存)` : ''
})

onMounted(async () => {
  await store.init()
  window.addEventListener('dragover', (e) => {
    e.preventDefault()
    dragging.value = true
  })
  window.addEventListener('dragleave', (e) => {
    if (e.target === document.documentElement) dragging.value = false
  })
  window.addEventListener('drop', async (e) => {
    e.preventDefault()
    dragging.value = false
    const f = e.dataTransfer?.files?.[0]
    // Electron 下 File 带 path 属性；浏览器下走 webUtils
    const path = await filePathOf(f)
    if (path) await handleOpen(path)
  })
  // v3.8.0 wxr：全局快捷键（与 Swing 侧保持一致）
  window.addEventListener('keydown', onGlobalKey)
})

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

/** 打开文件/工程（Electron 下能拿到真实路径，浏览器下退化提示）。 */
async function handleOpen(path: string) {
  try {
    await store.openProject(path)
    ElMessage.success(`已打开：${path}`)
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/**
 * 全局快捷键。
 * Ctrl+F 查找 / Ctrl+H 替换 / Ctrl+G 跳行 / F12 跳定义 / Ctrl+S 保存全部
 * 注意：输入框里按 Ctrl+F 之类仍应生效（用户明确要求过"Ctrl+F/H 没反应"）。
 */
function onGlobalKey(e: KeyboardEvent) {
  const ctrl = e.ctrlKey || e.metaKey
  if (ctrl && e.key.toLowerCase() === 'f') {
    e.preventDefault()
    openFind('find')
  } else if (ctrl && e.key.toLowerCase() === 'h') {
    e.preventDefault()
    openFind('replace')
  } else if (ctrl && e.key.toLowerCase() === 'g') {
    e.preventDefault()
    promptGoto()
  } else if (ctrl && e.key.toLowerCase() === 's') {
    e.preventDefault()
    saveAll()
  } else if (e.key === 'F12') {
    e.preventDefault()
    showNav.value = !showNav.value
  }
}

/** 跳转到指定行。 */
function promptGoto() {
  const t = store.activeTab
  if (!t) {
    ElMessage.warning('请先打开一个文件')
    return
  }
  ElMessageBox.prompt('行号', '跳转到行', { inputValue: '1' })
    .then(async ({ value }) => {
      const n = parseInt(String(value).trim(), 10)
      if (!n || n < 1) {
        ElMessage.warning('行号无效')
        return
      }
      const r = await api.navLine(t.rel, '')
      const line = r.line || n
      window.dispatchEvent(
        new CustomEvent('cc-goto-line', { detail: { line: Math.min(line, n) } }),
      )
      ElMessage.success(`已跳转到第 ${n} 行`)
    })
    .catch(() => {
      /* 用户取消 */
    })
}

function openFind(mode: 'find' | 'replace') {
  findMode.value = mode
  findDlg.value = true
}

/** 菜单命令分发。 */
function onMenu(cmd: string) {
  switch (cmd) {
    case 'open':
      pickOpen()
      break
    case 'save':
      saveAll()
      break
    case 'find':
      openFind('find')
      break
    case 'replace':
      openFind('replace')
      break
    case 'search':
      showSearch.value = !showSearch.value
      break
    case 'nav':
      showNav.value = !showNav.value
      break
    case 'history':
      showHistory.value = !showHistory.value
      break
    case 'engine':
      showEngine.value = !showEngine.value
      break
    case 'export':
      doExport()
      break
    case 'settings':
      showSettings.value = true
      break
  }
}

/** 导出 Gradle 工程。 */
async function doExport() {
  if (!store.hasProject) {
    ElMessage.warning('请先打开工程')
    return
  }
  try {
    const { value } = await ElMessageBox.prompt('导出目录（绝对路径）', '导出 Gradle 工程', {
      inputValue: 'D:\\out-project',
      inputPlaceholder: 'D:\\out-project',
    })
    if (!value) return
    const r = await api.exportGradle(value.trim())
    ElMessage.success(`已导出到 ${r.dir}（依赖 ${r.deps.length} 个）`)
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(e?.message || String(e))
  }
}

/** 打开工程（Electron 弹窗选文件，浏览器退化提示）。 */
async function pickOpen() {
  const w = window as any
  if (w.ccElectron && w.ccElectron.pickFile) {
    const p = await w.ccElectron.pickFile()
    if (p) await handleOpen(p)
    return
  }
  ElMessage.info('请直接把文件拖进窗口')
}

async function saveAll() {
  try {
    await store.saveAll()
    ElMessage.success('已全部保存')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

async function beforeUnload(e: BeforeUnloadEvent) {
  if (store.dirtyCount > 0) {
    e.preventDefault()
    e.returnValue = ''
  }
}
</script>

<template>
  <div class="cc-app" :style="{ fontSize: store.fontSize + 'px' }" @beforeunload="beforeUnload">
    <!-- 顶栏 -->
    <header class="cc-topbar">
      <div class="cc-brand">
        <span class="cc-logo">CC</span>
        <span class="cc-title">Claude 大小姐反编译工坊</span>
        <span class="cc-ver">v{{ store.version }}</span>
      </div>
      <div class="cc-topbar-actions">
        <el-dropdown trigger="click" popper-class="cc-menu-dropdown" @command="onMenu">
          <el-button size="small" class="cc-menu-btn">
            <el-icon class="cc-menu-ic"><icon-menu /></el-icon>
            <span>{{ $t('app.menu') }}</span>
            <el-icon class="cc-caret"><arrow-down /></el-icon>
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="open">
                <el-icon class="cc-mi"><folder-opened /></el-icon>{{ $t('app.open') }}
              </el-dropdown-item>
              <el-dropdown-item command="save">
                <el-icon class="cc-mi"><files /></el-icon>{{ $t('app.saveAll') }}
              </el-dropdown-item>
              <el-dropdown-item command="find" divided>
                <el-icon class="cc-mi"><search /></el-icon>{{ $t('app.find') }}
              </el-dropdown-item>
              <el-dropdown-item command="replace">
                <el-icon class="cc-mi"><edit-pen /></el-icon>{{ $t('app.replace') }}
              </el-dropdown-item>
              <el-dropdown-item command="search" divided>
                <el-icon class="cc-mi"><zoom-in /></el-icon>{{ $t('app.search') }}
              </el-dropdown-item>
              <el-dropdown-item command="nav">
                <el-icon class="cc-mi"><position /></el-icon>{{ $t('app.nav') }}
              </el-dropdown-item>
              <el-dropdown-item command="engine" divided>
                <el-icon class="cc-mi"><cpu /></el-icon>{{ $t('app.engine') }}
              </el-dropdown-item>
              <el-dropdown-item command="export">
                <el-icon class="cc-mi"><download /></el-icon>{{ $t('app.export') }}
              </el-dropdown-item>
              <el-dropdown-item command="history" divided>
                <el-icon class="cc-mi"><clock /></el-icon>{{ $t('app.history') }}
              </el-dropdown-item>
              <el-dropdown-item command="settings">
                <el-icon class="cc-mi"><setting /></el-icon>{{ $t('app.settings') }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button
          size="small"
          class="cc-ai-btn"
          :type="store.aiVisible ? 'primary' : 'default'"
          @click="store.toggleAi()"
        >
          <span>{{ $t('app.ai') }}</span>
        </el-button>
      </div>
    </header>

    <!-- 主体 -->
    <div class="cc-body">
      <!-- 左：文件树 -->
      <aside class="cc-left">
        <FileTree />
        <div v-if="showSearch" class="cc-left-panel">
          <SearchPanel @close="showSearch = false" />
        </div>
        <div v-if="showNav" class="cc-left-panel">
          <NavPanel @close="showNav = false" />
        </div>
        <div v-if="showEngine" class="cc-left-panel">
          <EnginePanel @close="showEngine = false" />
        </div>
        <div v-if="showHistory" class="cc-left-panel">
          <HistoryPanel @close="showHistory = false" />
        </div>
      </aside>

      <!-- 中：标签页 + 代码区 -->
      <main class="cc-main">
        <div v-if="!store.hasProject" class="cc-empty">
          <div class="cc-empty-card">
            <div class="cc-empty-mark">✦</div>
            <h2>{{ $t('app.welcomeTitle') }}</h2>
            <p class="cc-empty-sub">{{ $t('app.welcomeSub') }}</p>
            <ul class="cc-empty-list">
              <li>{{ $t('app.welcome1') }}</li>
              <li>{{ $t('app.welcome2') }}</li>
              <li>{{ $t('app.welcome3') }}</li>
              <li>{{ $t('app.welcome4') }}</li>
            </ul>
            <div class="cc-empty-keys">
              <span><b>Ctrl+F</b> 查找</span>
              <span><b>Ctrl+H</b> 替换</span>
              <span><b>Ctrl+G</b> 跳行</span>
              <span><b>F12</b> 跳定义</span>
            </div>
          </div>
        </div>

        <template v-else>
          <el-tabs
            v-if="store.tabs.length"
            v-model="store.activeTabKey"
            type="card"
            class="cc-tabs"
            @tab-remove="store.closeTab"
          >
            <el-tab-pane
              v-for="t in store.tabs"
              :key="t.key"
              :name="t.key"
              :label="t.title + (t.dirty ? ' *' : '')"
            />
          </el-tabs>
          <div class="cc-editor">
            <CodeEditor />
          </div>
        </template>
      </main>

      <!-- 右：AI 面板（默认关闭） -->
      <aside v-if="store.aiVisible" class="cc-right">
        <AiPanel />
      </aside>
    </div>

    <!-- 状态栏 -->
    <footer class="cc-statusbar">
      <span>{{ store.inputPath || $t('app.notOpen') }}</span>
      <span class="cc-status-sep">·</span>
      <span>{{ store.classCount }} {{ $t('app.classes') }}</span>
      <span class="cc-status-sep">·</span>
      <span>{{ $t('app.engineLabel') }} {{ store.currentEngine || '-' }}</span>
      <span class="cc-status-right">{{ dirtyLabel }}</span>
    </footer>

    <!-- 查找替换对话框 -->
    <FindReplaceDialog v-model="findDlg" :mode="findMode" />

    <!-- 设置中心 -->
    <SettingsDialog v-model="showSettings" />

    <!-- 拖放高亮 -->
    <div v-if="dragging" class="cc-drop-mask">{{ $t('app.dropHint') }}</div>
  </div>
</template>

<style scoped>
.cc-app {
  display: flex;
  flex-direction: column;
  height: 100vh;
  overflow: hidden;
  background: var(--el-bg-color-page);
  color: var(--el-text-color-primary);
}

.cc-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 44px;
  padding: 0 12px;
  background: var(--el-bg-color);
  border-bottom: 1px solid var(--el-border-color-light);
  flex: none;
}

.cc-brand {
  display: flex;
  align-items: center;
  gap: 8px;
}

.cc-logo {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.cc-title {
  font-size: 14px;
  font-weight: 500;
}

.cc-ver {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.cc-topbar-actions {
  display: flex;
  gap: 6px;
}

/* wxr 2026-12-05：菜单按钮图标 + 下拉项图标（用户反馈「菜单没有图标不完整」） */
.cc-menu-btn :deep(span) {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.cc-menu-ic {
  font-size: 14px;
  margin-right: 4px;
  vertical-align: -2px;
}

.cc-caret {
  font-size: 12px;
  margin-left: 2px;
  opacity: 0.7;
}

/* 下拉菜单被 teleport 到 body，scoped 样式命不中，必须用 :global */
:global(.cc-menu-dropdown .el-dropdown-menu__item) {
  min-width: 178px;
  padding-right: 16px;
}

:global(.cc-menu-dropdown .el-dropdown-menu__item .cc-mi) {
  margin-right: 8px;
  font-size: 14px;
  vertical-align: -2px;
  color: var(--el-text-color-regular);
}

:global(.cc-menu-dropdown .el-dropdown-menu__item:hover .cc-mi) {
  color: var(--el-color-primary);
}

.cc-body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.cc-left {
  width: 280px;
  flex: none;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--el-border-color-light);
  overflow: hidden;
  background: var(--el-bg-color);
}

.cc-left-panel {
  height: 45%;
  border-top: 1px solid var(--el-border-color-light);
  overflow: auto;
}

.cc-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.cc-tabs {
  flex: none;
  margin: 0;
}

.cc-editor {
  flex: 1;
  min-height: 0;
}

.cc-right {
  width: 420px;
  flex: none;
  border-left: 1px solid var(--el-border-color-light);
  background: var(--el-bg-color);
  overflow: hidden;
}

.cc-statusbar {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 26px;
  padding: 0 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-bg-color);
  border-top: 1px solid var(--el-border-color-light);
  flex: none;
}

.cc-status-sep {
  opacity: 0.5;
}

.cc-status-right {
  margin-left: auto;
}

.cc-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.cc-empty-card {
  max-width: 560px;
  text-align: left;
}

.cc-empty-mark {
  font-size: 28px;
  color: var(--el-color-primary);
  margin-bottom: 8px;
}

.cc-empty-card h2 {
  margin: 0 0 6px;
  font-size: 18px;
  font-weight: 500;
}

.cc-empty-sub {
  margin: 0 0 14px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}

.cc-empty-list {
  margin: 0 0 16px;
  padding-left: 18px;
  line-height: 1.9;
  color: var(--el-text-color-regular);
}

.cc-empty-keys {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.cc-empty-keys b {
  color: var(--el-color-primary);
  font-weight: 500;
}

.cc-drop-mask {
  position: absolute;
  inset: 44px 0 26px 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: var(--el-color-primary);
  background: color-mix(in srgb, var(--el-color-primary) 12%, transparent);
  border: 2px dashed var(--el-color-primary);
  pointer-events: none;
  z-index: 2000;
}
</style>
