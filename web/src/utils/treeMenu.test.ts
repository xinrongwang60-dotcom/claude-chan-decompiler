/**
 * treeMenu.test.ts —— 左侧文件树右键菜单的映射规则（v3.18.1）
 *
 * 这几条都是「写错了不报错、但行为很别扭」的类型：
 * 复制路径少了 `包!` 前缀、定位路径带了 `!` 导致系统找不到文件、
 * 树里右键一个没打开的文件却把别人的标签关掉。
 */
import { describe, expect, it } from 'vitest'
import { tabsToClose, treeNodePaths, treeNodeTabKey, type TabLike } from './treeMenu'

const WIN_ROOT = 'D:\\projects\\demo'

describe('treeNodePaths', () => {
  it('压缩包内条目：复制用「包!条目」，定位仍指向外层包', () => {
    const r = treeNodePaths({ path: 'com/example/Demo.class' }, { isArchive: true, archivePath: 'D:\\jars\\demo.jar' })
    expect(r.display).toBe('D:\\jars\\demo.jar!com/example/Demo.class')
    // 带 ! 的串交给系统必然定位失败，必须只给包路径
    expect(r.locate).toBe('D:\\jars\\demo.jar')
  })

  it('压缩包内目录节点同样带 ! 前缀', () => {
    const r = treeNodePaths({ path: 'com/example' }, { isArchive: true, archivePath: '/opt/a.jar' })
    expect(r.display).toBe('/opt/a.jar!com/example')
    expect(r.locate).toBe('/opt/a.jar')
  })

  it('压缩包路径缺失时退回条目自身，不产生孤零零的 !', () => {
    const r = treeNodePaths({ path: 'a.txt' }, { isArchive: true, archivePath: '' })
    expect(r.display).toBe('a.txt')
    expect(r.locate).toBe('a.txt')
  })

  it('工作区根：直接给根路径', () => {
    const r = treeNodePaths({ path: '', isRoot: true }, { isArchive: false, rootPath: 'D:\\jars\\x.jar' })
    expect(r.display).toBe('D:\\jars\\x.jar')
    expect(r.locate).toBe('D:\\jars\\x.jar')
  })

  it('工程内文件：根目录 + 相对路径，分隔符跟随根目录', () => {
    const r = treeNodePaths({ path: 'cn/wxr/Main.java' }, { isArchive: false, inputPath: WIN_ROOT })
    expect(r.display).toBe('D:\\projects\\demo\\cn/wxr/Main.java')
  })

  it('已经是绝对路径的 rel 不再拼接', () => {
    const r = treeNodePaths({ path: 'D:\\other\\A.java' }, { isArchive: false, inputPath: WIN_ROOT })
    expect(r.display).toBe('D:\\other\\A.java')
  })
})

describe('treeNodeTabKey', () => {
  const tabs: TabLike[] = [
    { key: 't1', rel: 'a/A.java' },
    { key: 't2', rel: 'doc:b/B.java' },
    { key: 't3', rel: 'bin:x', sourcePath: 'D:\\projects\\demo\\c\\C.java' },
    { key: 't4', rel: 'archive:demo.jar', archive: { path: 'D:\\jars\\demo.jar' } },
  ]
  const base = { isArchive: false, activeTabKey: 't1', tabs, inputPath: WIN_ROOT }

  it('工程文件按 rel 命中', () => {
    expect(treeNodeTabKey({ path: 'a/A.java' }, base)).toBe('t1')
  })

  it('兼容 doc: 前缀的历史写法', () => {
    expect(treeNodeTabKey({ path: 'b/B.java' }, base)).toBe('t2')
  })

  it('独立打开的绝对路径文件按 sourcePath 命中', () => {
    expect(treeNodeTabKey({ path: 'c/C.java' }, base)).toBe('t3')
  })

  it('没打开过的文件返回空串（菜单据此置灰，不能误关别人的标签）', () => {
    expect(treeNodeTabKey({ path: 'z/Z.java' }, base)).toBe('')
  })

  it('压缩包树里所有条目都归当前压缩包标签', () => {
    expect(treeNodeTabKey({ path: 'any/entry.txt' }, { ...base, isArchive: true, activeTabKey: 't4' })).toBe('t4')
  })

  it('工作区根按 sourcePath / archive.path 命中', () => {
    expect(treeNodeTabKey({ path: '', isRoot: true }, { ...base, rootPath: 'D:\\jars\\demo.jar' })).toBe('t4')
  })

  it('工作区根没有对应标签时返回空串', () => {
    expect(treeNodeTabKey({ path: '', isRoot: true }, { ...base, rootPath: 'D:\\jars\\none.jar' })).toBe('')
  })
})

describe('tabsToClose', () => {
  const tabs: TabLike[] = [
    { key: 'a', rel: '' },
    { key: 'b', rel: '' },
    { key: 'c', rel: '' },
  ]

  it('关闭自己', () => {
    expect(tabsToClose('close', tabs, 1)).toEqual(['b'])
  })

  it('关闭其他：排除自己', () => {
    expect(tabsToClose('others', tabs, 1)).toEqual(['a', 'c'])
  })

  it('关闭左侧 / 右侧按索引切分', () => {
    expect(tabsToClose('left', tabs, 2)).toEqual(['a', 'b'])
    expect(tabsToClose('right', tabs, 0)).toEqual(['b', 'c'])
  })

  it('两端没有可关的返回空数组', () => {
    expect(tabsToClose('left', tabs, 0)).toEqual([])
    expect(tabsToClose('right', tabs, 2)).toEqual([])
  })

  it('全部关闭不受索引影响', () => {
    expect(tabsToClose('all', tabs, -1)).toEqual(['a', 'b', 'c'])
  })

  it('索引无效时除 all 外都不动', () => {
    expect(tabsToClose('close', tabs, -1)).toEqual([])
    expect(tabsToClose('others', tabs, 9)).toEqual([])
  })
})
