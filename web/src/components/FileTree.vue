<script setup lang="ts">
/**
 * FileTree.vue —— Claude 大小姐反编译工坊 · 文件树组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-09（v3.17.0）
 *
 * 【演进】
 * v3.8.0  替代 Swing 侧 JTree：按包路径分组、关键字过滤、后缀分色
 * v3.15.0 活动标签是压缩包时，左侧直接展示压缩包目录树
 * v3.17.0 多工程工作区：可同时打开多个 jar / apk / 目录 / 单文件，
 *         左侧按「根」分组展示，点击根即切换活动工程（只换指针，秒切）
 *
 * 【为什么不是一次把所有根的树都展开】
 * 一个 fat jar 动辄上万条目，多个根同时铺开会让首屏渲染爆炸。
 * 采用 IDE 通行做法：根始终可见，只有活动根展开其包结构，其余折叠待命。
 */
import { computed, nextTick, ref, watch } from 'vue'
import { useAppStore } from '@/stores/app'

const emit = defineEmits<{ (e: 'openMore'): void }>()

const store = useAppStore()
const filter = ref('')
const treeRef = ref<any>(null)
/** v3.15.0：当前活动标签是压缩包时，左侧展示压缩包目录树。 */
const arc = computed(() => (store.activeTab?.kind === 'archive' ? store.activeTab?.archive || null : null))
const isArchive = computed(() => !!arc.value)

/** v3.17.0：工作区多根模式（打开 2 个及以上根时启用）。 */
const multi = computed(() => !isArchive.value && store.roots.length >= 2)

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
  /** v3.17.0：工作区根节点 */
  isRoot?: boolean
  rootId?: string
  active?: boolean
  count?: number
  kind?: string
}

const EXT_COLOR: Record<string, string> = {
  java: '#b1562f',
  xml: '#3a8ea5',
  json: '#8a6d3b',
  yml: '#7a9a4f',
  properties: '#7a9a4f',
  sql: '#5b6bb5',
  js: '#b0a13a',
  css: '#a05bb5',
  md: '#6b7a8f',
  class: '#8f5bb5',
  kt: '#a05bb5',
  dex: '#8f5bb5',
}

/** 扁平条目（工程文件 / 压缩包条目统一形态）。 */
interface Flat {
  path: string
  ext?: string
  isClass?: boolean
  dir?: boolean
}

/** 当前活动根的工程文件。 */
function projectFiles(): Flat[] {
  return store.tree.map((f) => ({ path: f.path, ext: f.ext, isClass: f.class }))
}

/** 压缩包条目（含显式目录条目，保留空目录）。 */
function archiveFiles(): Flat[] {
  return (arc.value?.entries || []).map((e) => {
    const name = e.name || e.path.split('/').filter(Boolean).pop() || ''
    const dot = name.lastIndexOf('.')
    return {
      path: e.path.replace(/\/$/, ''),
      dir: e.dir,
      ext: !e.dir && dot > 0 ? name.slice(dot + 1) : undefined,
      isClass: !e.dir && /\.class$/i.test(name),
    }
  })
}

/** 由扁平条目构建包结构树。 */
function buildTree(files: Flat[]): Node[] {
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
}

/** 树数据：压缩包 > 多根工作区 > 单工程。 */
const tree = computed<Node[]>(() => {
  const kw = filter.value.trim().toLowerCase()
  if (isArchive.value) {
    let files = archiveFiles()
    if (kw) files = files.filter((f) => f.path.toLowerCase().includes(kw))
    return buildTree(files)
  }
  if (multi.value) {
    return store.roots.map((r) => ({
      key: 'root:' + r.id,
      label: r.name,
      path: '',
      isLeaf: false,
      isRoot: true,
      rootId: r.id,
      active: r.active,
      count: r.classCount,
      kind: r.kind,
      // 只有活动根铺开包结构；其余折叠待命（点一下就切过去）
      children: r.active ? buildTree(kw ? projectFiles().filter((f) => f.path.toLowerCase().includes(kw)) : projectFiles()) : [],
    }))
  }
  let files = projectFiles()
  if (kw) files = files.filter((f) => f.path.toLowerCase().includes(kw))
  return buildTree(files)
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

/** 多根模式下，活动根的 key（用于展开它）。 */
function activeRootKey(): string[] {
  if (!multi.value) return []
  const r = store.roots.find((x) => x.active)
  return r ? ['root:' + r.id] : []
}

/** 刷新展开集：过滤时展开命中项的所有祖先；否则大树只展开顶层、小树全展开。 */
function refreshExpanded() {
  const nodes = tree.value
  const kw = filter.value.trim().toLowerCase()
  const base = activeRootKey()
  if (kw) {
    const keys = new Set<string>(base)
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
  applyExpanded(base.concat(bigTree.value ? topKeys(nodes) : allDirKeys(nodes)))
}

/** 顶层目录 key（用于「只展开顶层」与大树降级的默认展开集）。 */
function topKeys(nodes: Node[]): string[] {
  return nodes.filter((n) => !n.isLeaf).map((n) => n.key)
}

/** 展开全部 / 折叠全部（大树展开全部前提示，避免一次渲染上千节点）。 */
function expandAll() { applyExpanded(activeRootKey().concat(allDirKeys(tree.value))) }
function collapseAll() { applyExpanded(activeRootKey()) }

/** 点击树节点：根 → 切工程；压缩包条目 → 选中预览；工程文件 → openFile。 */
function onNodeClick(n: Node) {
  if (n.isRoot) {
    if (n.rootId) void store.activateRoot(n.rootId)
    return
  }
  if (!n.isLeaf) return
  if (isArchive.value && store.activeTab) {
    store.selectArchiveEntry(store.activeTab.key, n.path)
  } else {
    void store.openFile(n.path)
  }
}

/** 关闭某个根（阻止冒泡，避免顺手切过去）。 */
async function closeRoot(id: string) {
  try {
    await store.closeRoot(id)
  } catch {
    /* 关闭失败保持原状，后端会返回原因 */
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
  const keys: string[] = activeRootKey()
  let acc = ''
  for (let i = 0; i < parts.length - 1; i++) {
    acc = acc ? acc + '/' + parts[i] : parts[i]
    keys.push(acc)
  }
  applyExpanded(keys)
}

/** 根节点图标：目录 / 压缩包 / apk / 其他。 */
function rootKindLabel(kind?: string): string {
  if (kind === 'folder') return '目录'
  if (kind === 'apk') return 'APK'
  if (kind === 'dex') return 'DEX'
  if (kind === 'class') return 'CLASS'
  if (kind === 'archive') return '包'
  return '文件'
}

// 树数据或过滤条件变化时重算展开集（工程树 / 压缩包树 / 多根都覆盖）
watch(
  [() => store.tree.length, () => arc.value?.entries.length, () => arc.value?.chain.length,
    () => store.roots.length, () => store.activeRootId, filter, isArchive],
  () => { void nextTick(refreshExpanded) },
  { immediate: true },
)
</script>

<template>
  <div class="cc-tree">
    <div class="cc-tree-head">
      <div v-if="isArchive" class="cc-tree-archive-title" :title="arc?.name">
        <span class="cc-tree-archive-tag">压缩包</span>
        <span class="cc-tree-archive-name">{{ arc?.name }}</span>
        <span class="cc-tree-archive-count">{{ nodeCount }}</span>
      </div>
      <div v-else-if="multi" class="cc-tree-roots-title">
        <span class="cc-tree-roots-label">已打开</span>
        <span class="cc-tree-roots-count">{{ store.roots.length }}</span>
        <el-button
          size="small"
          text
          class="cc-tree-add"
          title="再打开一个文件 / 目录"
          @click="emit('openMore')"
        >+ 添加</el-button>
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
      <el-empty v-if="!nodeCount && !multi" :description="$t('tree.empty')" :image-size="60" />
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
          <!-- v3.17.0：工作区根节点 -->
          <span v-if="data.isRoot" class="cc-root" :class="{ active: data.active }">
            <span class="cc-root-dot" />
            <el-icon class="cc-root-icon">
              <folder-opened v-if="data.kind === 'folder'" />
              <files v-else-if="data.kind === 'archive' || data.kind === 'apk'" />
              <document v-else />
            </el-icon>
            <span class="cc-root-name" :title="data.label">{{ data.label }}</span>
            <span class="cc-root-kind">{{ rootKindLabel(data.kind) }}</span>
            <span class="cc-root-count">{{ data.count }}</span>
            <el-icon
              class="cc-root-close"
              title="关闭这个根"
              @click.stop="closeRoot(data.rootId)"
            ><close /></el-icon>
          </span>
          <!-- 普通文件 / 目录节点 -->
          <span v-else class="cc-tree-node">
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

/* v3.17.0：多根标题 */
.cc-tree-roots-title {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 7px;
  font-size: 11px;
}
.cc-tree-roots-label {
  color: var(--el-text-color-secondary);
  letter-spacing: .5px;
}
.cc-tree-roots-count {
  padding: 0 6px;
  border-radius: 9px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-variant-numeric: tabular-nums;
}
.cc-tree-add {
  margin-left: auto;
  padding: 0 4px;
  height: auto;
  font-size: 11px;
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

/* ---------- v3.17.0 根节点 ---------- */
.cc-root {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-width: 0;
  padding-right: 2px;
}
.cc-root-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  flex: none;
  background: var(--el-border-color);
  transition: background .2s, box-shadow .2s;
}
.cc-root.active .cc-root-dot {
  background: var(--el-color-success);
  box-shadow: 0 0 0 3px var(--el-color-success-light-9);
}
.cc-root-icon {
  flex: none;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.cc-root.active .cc-root-icon { color: var(--el-color-primary); }
.cc-root-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
  font-size: 12.5px;
  color: var(--el-text-color-primary);
}
.cc-root.active .cc-root-name { color: var(--el-color-primary); }
.cc-root-kind {
  flex: none;
  font-size: 9px;
  padding: 0 4px;
  border-radius: 3px;
  background: var(--el-fill-color);
  color: var(--el-text-color-secondary);
  letter-spacing: .3px;
}
.cc-root-count {
  flex: none;
  font-size: 10px;
  color: var(--el-text-color-placeholder);
  font-variant-numeric: tabular-nums;
}
.cc-root-close {
  flex: none;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  opacity: 0;
  transition: opacity .15s, color .15s;
}
.cc-root:hover .cc-root-close { opacity: 1; }
.cc-root-close:hover { color: var(--el-color-danger); }
</style>
