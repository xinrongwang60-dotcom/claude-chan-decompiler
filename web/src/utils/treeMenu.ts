/**
 * treeMenu.ts —— 左侧文件树右键菜单的「节点 → 路径 / 标签」映射（v3.18.1）
 *
 * 单独抽出来是因为这里有两条很容易写错的规则，写在组件里没法测：
 *
 * 1. **复制路径与定位路径不是同一个值**。
 *    压缩包内条目复制的是 `包路径!条目路径`（用户要的就是这个），
 *    但「在文件夹中显示」只能把外层压缩包交给系统——传带 `!` 的串过去必然失败。
 *
 * 2. **节点不一定有对应标签**。
 *    压缩包树里的条目全部属于当前压缩包标签（条目本身不开独立标签）；
 *    工作区根按 sourcePath / archive.path 匹配；工程内文件按 rel 匹配。
 *    匹配不到就必须返回空串，让菜单把「关闭」类动作置灰——而不是顺手关掉别人的标签。
 */
import { joinPath } from '@/composables/useTabs'

/** 树节点的最小形态（组件里的 TreeNode 满足它）。 */
export interface TreeNodeLike {
  path: string
  isRoot?: boolean
}

export interface TreePathsCtx {
  /** 当前左侧是否在展示压缩包目录树 */
  isArchive: boolean
  /** 该压缩包的磁盘路径 */
  archivePath?: string
  /** 工程根目录 */
  inputPath?: string
  /** 节点是工作区根时，该根的磁盘路径 */
  rootPath?: string
}

/** 节点的「复制用路径」与「定位用路径」。 */
export function treeNodePaths(n: TreeNodeLike, ctx: TreePathsCtx): { display: string; locate: string } {
  if (n.isRoot) {
    const p = ctx.rootPath || ''
    return { display: p, locate: p }
  }
  if (ctx.isArchive) {
    const base = ctx.archivePath || ''
    return { display: base ? base + '!' + n.path : n.path, locate: base || n.path }
  }
  const full = joinPath(ctx.inputPath || '', n.path)
  return { display: full, locate: full }
}

/** 标签的最小形态。 */
export interface TabLike {
  key: string
  rel: string
  sourcePath?: string
  archive?: { path?: string }
}

export interface TreeTabCtx {
  isArchive: boolean
  activeTabKey: string
  tabs: TabLike[]
  inputPath?: string
  /** 节点是工作区根时，该根的磁盘路径 */
  rootPath?: string
}

/**
 * 统一分隔符后再比较。
 * 树里的 rel 来自后端，一律是 `/`（压缩包条目风格）；而独立打开的文件的
 * sourcePath 是系统原生路径（Windows 下是 `\`）。不归一化的话
 * `D:\proj\c/C.java` 与 `D:\proj\c\C.java` 会被判成两个不同文件，
 * 右键菜单就会把「关闭」错误置灰。
 */
function samePath(a: string, b: string): boolean {
  const norm = (p: string) => p.replace(/[\\/]+/g, '/')
  return !!a && !!b && norm(a) === norm(b)
}

/** 与节点关联的标签 key；没有则返回空串。 */
export function treeNodeTabKey(n: TreeNodeLike, ctx: TreeTabCtx): string {
  if (n.isRoot) {
    const p = ctx.rootPath || ''
    if (!p) return ''
    const tab = ctx.tabs.find((x) => samePath(x.sourcePath || '', p) || samePath(x.archive?.path || '', p))
    return tab?.key || ''
  }
  if (ctx.isArchive) return ctx.activeTabKey
  const full = joinPath(ctx.inputPath || '', n.path)
  const tab = ctx.tabs.find((x) => x.rel === n.path || x.rel === 'doc:' + n.path || samePath(x.sourcePath || '', full))
  return tab?.key || ''
}

/** 按动作算出要关闭的标签 key 集合（关不掉的返回空数组）。 */
export function tabsToClose(
  action: 'close' | 'others' | 'left' | 'right' | 'all',
  tabs: TabLike[],
  index: number,
): string[] {
  if (action === 'all') return tabs.map((x) => x.key)
  if (index < 0 || index >= tabs.length) return []
  const key = tabs[index].key
  if (action === 'close') return [key]
  if (action === 'others') return tabs.filter((x) => x.key !== key).map((x) => x.key)
  if (action === 'left') return tabs.slice(0, index).map((x) => x.key)
  return tabs.slice(index + 1).map((x) => x.key)
}
