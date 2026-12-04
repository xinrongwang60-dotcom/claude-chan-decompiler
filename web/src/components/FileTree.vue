<script setup lang="ts">
/**
 * FileTree.vue —— Claude 大小姐反编译工坊 · 文件树组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代 Swing 侧左侧 JTree，支持按包路径分组、关键字过滤、
 * 后缀分色（与 Swing v3.6.0 的"文件名/后缀高亮"体验一致）。
 */
import { computed, ref } from 'vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
const filter = ref('')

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

/** 由扁平文件列表构建树。 */
const tree = computed<Node[]>(() => {
  const kw = filter.value.trim().toLowerCase()
  const files = kw
    ? store.tree.filter((f) => f.path.toLowerCase().includes(kw))
    : store.tree
  const root: Node = { key: 'root', label: '', path: '', isLeaf: false, children: [] }
  const map = new Map<string, Node>([['', root]])
  for (const f of files) {
    const segs = f.path.split('/')
    let acc = ''
    let parent = root
    for (let i = 0; i < segs.length; i++) {
      const seg = segs[i]
      acc = acc ? acc + '/' + seg : seg
      const isLeaf = i === segs.length - 1
      let node = map.get(acc)
      if (!node) {
        node = {
          key: acc,
          label: seg,
          path: acc,
          isLeaf,
          children: isLeaf ? undefined : [],
          ext: isLeaf ? f.ext : undefined,
          isClass: isLeaf ? f.class : undefined,
        }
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
</script>

<template>
  <div class="cc-tree">
    <div class="cc-tree-head">
      <el-input v-model="filter" size="small" :placeholder="$t('tree.filter')" clearable />
    </div>
    <div class="cc-tree-body">
      <el-empty v-if="!store.tree.length" :description="$t('tree.empty')" :image-size="60" />
      <el-tree
        v-else
        :data="tree"
        node-key="key"
        :props="{ label: 'label', children: 'children' }"
        default-expand-all
        highlight-current
        :expand-on-click-node="false"
        @node-click="(n: Node) => n.isLeaf && store.openFile(n.path)"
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
