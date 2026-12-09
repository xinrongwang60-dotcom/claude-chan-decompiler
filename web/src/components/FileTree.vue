<script setup lang="ts">
/**
 * FileTree.vue —— Claude 大小姐反编译工坊 · 文件树组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-09（v3.15.0）
 *
 * v3.8.0 重写：替代 Swing 侧左侧 JTree，支持按包路径分组、关键字过滤、
 * 后缀分色。v3.15.0：活动标签是压缩包时，左侧直接展示压缩包目录树，
 * 逐级展开、点击条目在中间预览——不再是空白的「尚未打开文件」。
 */
import { computed, nextTick, ref, watch } from 'vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
const filter = ref('')
const treeRef = ref<any>(null)
/** v3.15.0：当前活动标签是压缩包时，左侧展示压缩包目录树。 */
const arc = computed(() => (store.activeTab?.kind === 'archive' ? store.activeTab?.archive || null : null))
const isArchive = computed(() => !!arc.value)
/** 当前树的节点总数（工程文件数或压缩包条目数） */
const nodeCount = computed(() => isArchive.value ? (arc.value?.entries.length || 0) : store.tree.length)
/** v3.13.0：超过该节点数时默认只展开顶层目录，避免大文件夹一次渲染卡死。 */
const BIG_TREE = 600
const bigTree = computed(() => nodeCount.value > BIG_TREE)
/** 默认展开的 key（顶层目录），随树数据/过滤变化刷新。 */
const expandedKeys = ref<string[]>([])

/** 树节点 */
interface Node {
  key: string
  label: string
  path: string
  isLeaf: boolean
  children?: Node[]
  ext?: string
  isClass?: boolean
}

const EXT_COLOR: Record<string, string> = {
  java: '#b1562f',
  xml: '#3a8ea5',
  json: '#8a6d3b',
  yml: '#7a9a4f',
  properties: '#7a9a4f',
  sql: '#5b6bb5',
  js: '#b0a13b',
  css: '#a05bb5',
  md: '#6b7a8f',
  class: '#8f5bb5',
}

/** 顶层目录 key（用于「只展开顶层」与大树降级的默认展开集）。 */
function topKeys(nodes: Node[]): string[] {
  return nodes.filter((n) => !n.isLeaf).map((n) => n.key)
}

/** 由文件/条目列表构建树（工程文件 / 压缩包条目统一处理）。 */
const tree = computed<Node[]>(() => {
  const kw = filter.value.trim().toLowerCase()
  type Flat = { path: string; ext?: string; isClass?: boolean; dir?: boolean }
  let files: Flat[]
  if (isArchive.value) {
    // v3.15.0：压缩包显式目录条目（含空目录）也要保留
    files = (arc.value?.entries || []).map((e) => {
      const name = e.name || e.path.split('/').filter(Boolean).pop() || ''
      const dot = name.lastIndexOf('.')
      return {
        path: e.path.replace(/\/$/, ''),
        dir: e.dir,
        ext: !e.dir && dot > 0 ? name.slice(dot + 1) : undefined,
        isClass: !e.dir && /\.class$/i.test(name),
      }
    })
  } else {
    files = store.tree.map((f) => ({ path: f.path, ext: f.ext, isClass: f.class }))
  }
  if (kw) files = files.filter((f) => f.path.toLowerCase().includes(kw))

  // 先登记所有「确认为目录」的路径：显式目录条目 + 文件路径的中间分段
  const dirPaths = new Set<string>()
  for (const f of files) {
    if (f.dir) dirPaths.add(f.path)
    const parts = f.path.split('/')
    for (let i = 1; i < parts.length; i++) dirPaths.add(parts.slice(0, i).join('/'))
  }
  const root: Node = { key: 'root', label: '', path: '', isLeaf: false, children: [] }
  const map = new Map<string, Node>([['', root]])
  for (const f of files) {
    if (f.dir) continue // 目录已由 dirPaths 统一创建
    const segs = f.path.split('/')
    let acc = ''
    let parent = root
    for (let i = 0; i < segs.length; i++) {
      const seg = segs[i]
      acc = acc ? acc + '/' + seg : seg
      const isLeaf = i === segs.length - 1 && !dirPaths.has(acc)
      let node = map.get(acc)
      if (!node) {
        node = {
          key: acc,
          label: seg,
          path: acc,
          isLeaf,
          children: isLeaf ? undefined : [],
          ext: isLeaf ? f.ext : undefined,
          isClass: isLeaf ? f.isClass : undefined,
        }
        map.set(acc, node)
        parent.children!.push(node)
      }
      parent = node
    }
  }
  // 补建没有任何文件下的空目录（显式目录条目）
  for (const d of dirPaths) {
    if (map.has(d)) continue
    const segs = d.split('/')
    let acc = ''
    let parent = root
    for (let i = 0; i < segs.length; i++) {
      const seg = segs[i]
      acc = acc ? acc + '/' + seg : seg
      let node = map.get(acc)
      if (!node) {
        node = { key: acc, label: seg, path: acc, isLeaf: false, children: [] }
        map.set(acc, node)
        parent.children!.push(node)
      }
      parent = node
    }
  }
  return root.children!
})

/** 后缀分色。 */
function extColor(ext?: string): string {
  if (!ext) return ''
  return EXT_COLOR[ext.toLowerCase()] || 'var(--el-text-color-secondary)'
}

/** 收集所有非叶节点 key（展开全部用）。 */
function allDirKeys(nodes: Node[], out: string[] = []): string[] {
  for (const n of nodes) {
    if (!n.isLeaf) { out.push(n.key); if (n.children) allDirKeys(n.children, out) }
  }
  return out
}

/** 把展开集即时应用到树实例（Element Plus 的 default-expanded-keys 只认首屏）。 */
function applyExpanded(keys: string[]) {
  expandedKeys.value = keys
  void nextTick(() => {
    const map = treeRef.value?.store?.nodesMap
    if (!map) return
    const want = new Set(keys)
    for (const k in map) {
      const node = map[k]
      if (node.isLeaf) continue
      if (want.has(k)) { if (!node.expanded) node.expand() }
      else if (node.expanded) node.collapse()
    }
  })
}

/** 刷新展开集：过滤时展开命中项的所有祖先；否则大树只展开顶层、小树全展开。 */
function refreshExpanded() {
  const nodes = tree.value
  const kw = filter.value.trim().toLowerCase()
  if (kw) {
    const keys = new Set<string>()
    const walk = (list: Node[], chain: string[]) => {
      for (const n of list) {
        const next = chain.concat(n.key)
        if (n.isLeaf) {
          if (n.path.toLowerCase().includes(kw)) for (const k of next.slice(0, -1)) keys.add(k)
        } else if (n.children) walk(n.children, next)
      }
    }
    walk(nodes, [])
    applyExpanded([...keys])
    return
  }
  applyExpanded(bigTree.value ? topKeys(nodes) : allDirKeys(nodes))
}

/** 展开全部 / 折叠全部（大树展开全部前提示，避免一次渲染上千节点）。 */
function expandAll() { applyExpanded(allDirKeys(tree.value)) }
function collapseAll() { applyExpanded([]) }

/** 点击树节点：压缩包走选中预览，工程文件走 openFile。 */
function onNodeClick(n: Node) {
  if (!n.isLeaf) return
  if (isArchive.value && store.activeTab) {
    store.selectArchiveEntry(store.activeTab.key, n.path)
  } else {
    void store.openFile(n.path)
  }
}

/** 定位当前选中项 / 活动标签。 */
function revealActive() {
  const t = store.activeTab
  let rel = isArchive.value
    ? (arc.value?.selected || '')
    : (t?.rel || '')
  if (rel.startsWith('doc:')) rel = rel.slice(4)
  if (!rel) return
  const parts = rel.split(/[\\/]/)
  const keys: string[] = []
  let acc = ''
  for (let i = 0; i < parts.length - 1; i++) {
    acc = acc ? acc + '/' + parts[i] : parts[i]
    keys.push(acc)
  }
  applyExpanded(keys)
}

// 树数据或过滤条件变化时重算展开集（工程树 / 压缩包树都覆盖）
watch([() => store.tree.length, () => arc.value?.entries.length, () => arc.value?.chain.length, filter, isArchive],
  () => { void nextTick(refreshExpanded) }, { immediate: true })
</script>

<template>
  <div class="cc-tree">
    <div class="cc-tree-head">
      <div v-if="isArchive" class="cc-tree-archive-title" :title="arc?.name">
        <span class="cc-tree-archive-tag">压缩包</span>
        <span class="cc-tree-archive-name">{{ arc?.name }}</span>
        <span class="cc-tree-archive-count">{{ nodeCount }}</span>
      </div>
      <el-input v-model="filter" size="small" :placeholder="$t('tree.filter')" clearable />
      <div class="cc-tree-tools">
        <el-button size="small" text :title="$t('tree.expandAll')" @click="expandAll">{{ $t('tree.expandAll') }}</el-button>
        <el-button size="small" text :title="$t('tree.collapseAll')" @click="collapseAll">{{ $t('tree.collapseAll') }}</el-button>
        <el-button size="small" text :title="$t('tree.reveal')" @click="revealActive">{{ $t('tree.reveal') }}</el-button>
      </div>
      <div v-if="bigTree && !filter" class="cc-tree-tip">{{ $t('tree.bigHint', { n: nodeCount }) }}</div>
    </div>
    <div class="cc-tree-body">
      <el-empty v-if="!nodeCount" :description="$t('tree.empty')" :image-size="60" />
      <el-tree
        v-else
        ref="treeRef"
        :data="tree"
        node-key="key"
        :props="{ label: 'label', children: 'children' }"
        :default-expanded-keys="expandedKeys"
        :current-node-key="isArchive ? (arc?.selected || undefined) : undefined"
        highlight-current
        :expand-on-click-node="true"
        @node-click="onNodeClick"
      >
        <template #default="{ data }">
          <span class="cc-tree-node">
            <span class="cc-tree-name" :style="{ color: data.isLeaf ? extColor(data.ext) : '' }">
              {{ data.label }}
            </span>
            <span v-if="data.isClass" class="cc-tree-badge">class</span>
          </span>
        </template>
      </el-tree>
    </div>
  </div>
</template>

<style scoped>
.cc-tree {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.cc-tree-head {
  padding: 8px;
  flex: none;
}
.cc-tree-archive-title {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 7px;
  font-size: 11px;
  min-width: 0;
}
.cc-tree-archive-tag {
  flex: none;
  padding: 1px 5px;
  border-radius: 3px;
  color: #fff;
  background: var(--el-color-primary);
  font-size: 10px;
}
.cc-tree-archive-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-primary);
  font-weight: 600;
}
.cc-tree-archive-count {
  flex: none;
  color: var(--el-text-color-secondary);
}
.cc-tree-tools { display: flex; gap: 2px; margin-top: 4px; }
.cc-tree-tools .el-button { padding: 2px 4px; height: auto; font-size: 11px; }
.cc-tree-tip { font-size: 10px; color: var(--el-color-warning); margin-top: 4px; line-height: 1.4; }

.cc-tree-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 0 4px 8px;
}

.cc-tree-node {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
}

.cc-tree-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cc-tree-badge {
  font-size: 10px;
  padding: 0 4px;
  border-radius: 3px;
  background: var(--el-fill-color);
  color: var(--el-text-color-secondary);
}
</style>
