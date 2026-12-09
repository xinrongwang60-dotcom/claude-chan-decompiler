/**
 * stores/app.test.ts —— 全局状态核心逻辑测试（v3.17.2）
 *
 * 为什么补这个测试：stores/app.ts 838 行，装着标签页生命周期、路径归一、
 * 工作区多根这些"错了就丢用户数据/丢未保存改动"的逻辑，而此前一行测试都没有，
 * 全靠手工点。这里只测纯状态逻辑，不碰网络。
 *
 * 覆盖重点（都是真踩过或容易踩的坑）：
 *  - normalizeRel：反斜杠归一；.java 在树里存在同名 .class 时改走 class 链路
 *  - 关闭标签后的激活项接替规则（右侧优先，越界夹取）
 *  - closeOther / closeLeft / closeRight / closeAll 的边界（首尾、不存在）
 *  - updateText：内容没变不置脏；找不到 key 不崩
 *  - standaloneTabBase：Windows/POSIX 路径取文件名
 *  - getters：activeTab / dirtyCount / hasProject
 */
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

// 这些 action 不触网，但模块顶层会 import client，屏蔽掉避免真实 fetch
const apiMock = vi.hoisted(() => ({
  writeFile: vi.fn(),
  archiveWrite: vi.fn(),
}))

vi.mock('@/api/client', () => ({
  api: apiMock,
  bootstrap: vi.fn(),
  mediaFileUrl: (p: string) => `/api/media/file?path=${encodeURIComponent(p)}`,
}))

import { useAppStore, type TabItem } from '@/stores/app'

/** 造一个最小可用的标签页。 */
function tab(key: string, over: Partial<TabItem> = {}): TabItem {
  return {
    key,
    rel: key,
    title: key,
    text: '',
    dirty: false,
    binary: false,
    encoding: 'UTF-8',
    kind: 'text',
    ...over,
  }
}

/** 按给定 key 列表铺好标签，并激活指定项。 */
function seed(store: ReturnType<typeof useAppStore>, keys: string[], active: string) {
  store.tabs = keys.map((k) => tab(k))
  store.activeTabKey = active
}

describe('stores/app 标签页生命周期', () => {
  let store: ReturnType<typeof useAppStore>

  beforeEach(() => {
    setActivePinia(createPinia())
    store = useAppStore()
  })

  it('关闭非激活标签时，激活项不变', () => {
    seed(store, ['a', 'b', 'c'], 'b')
    store.closeTab('a')
    expect(store.tabs.map((t) => t.key)).toEqual(['b', 'c'])
    expect(store.activeTabKey).toBe('b')
  })

  it('关闭激活标签时，接替为原位置右侧的第一个', () => {
    seed(store, ['a', 'b', 'c'], 'b')
    store.closeTab('b')
    expect(store.tabs.map((t) => t.key)).toEqual(['a', 'c'])
    expect(store.activeTabKey).toBe('c')
  })

  it('关闭最后一个激活标签时，接替为新的最后一项', () => {
    seed(store, ['a', 'b', 'c'], 'c')
    store.closeTab('c')
    expect(store.activeTabKey).toBe('b')
  })

  it('关光所有标签后激活项为空串', () => {
    seed(store, ['a'], 'a')
    store.closeTab('a')
    expect(store.tabs).toEqual([])
    expect(store.activeTabKey).toBe('')
  })

  it('关闭不存在的 key 不改变任何状态', () => {
    seed(store, ['a', 'b'], 'a')
    store.closeTab('zzz')
    expect(store.tabs.map((t) => t.key)).toEqual(['a', 'b'])
    expect(store.activeTabKey).toBe('a')
  })

  it('批量关闭空数组是 no-op', () => {
    seed(store, ['a'], 'a')
    store.closeTabs([])
    expect(store.tabs.map((t) => t.key)).toEqual(['a'])
  })

  it('批量关闭包含激活项时也能正确接替', () => {
    seed(store, ['a', 'b', 'c', 'd'], 'b')
    store.closeTabs(['a', 'b'])
    expect(store.tabs.map((t) => t.key)).toEqual(['c', 'd'])
    expect(store.activeTabKey).toBe('c')
  })

  it('closeOtherTabs 只留目标项并激活它', () => {
    seed(store, ['a', 'b', 'c'], 'a')
    store.closeOtherTabs('c')
    expect(store.tabs.map((t) => t.key)).toEqual(['c'])
    expect(store.activeTabKey).toBe('c')
  })

  it('closeLeftTabs 关掉左侧、保留目标项', () => {
    seed(store, ['a', 'b', 'c'], 'c')
    store.closeLeftTabs('c')
    expect(store.tabs.map((t) => t.key)).toEqual(['c'])
  })

  it('closeLeftTabs 对首项是 no-op', () => {
    seed(store, ['a', 'b'], 'a')
    store.closeLeftTabs('a')
    expect(store.tabs.map((t) => t.key)).toEqual(['a', 'b'])
  })

  it('closeLeftTabs 对不存在的 key 是 no-op', () => {
    seed(store, ['a', 'b'], 'a')
    store.closeLeftTabs('nope')
    expect(store.tabs).toHaveLength(2)
  })

  it('closeRightTabs 关掉右侧、保留目标项', () => {
    seed(store, ['a', 'b', 'c'], 'a')
    store.closeRightTabs('a')
    expect(store.tabs.map((t) => t.key)).toEqual(['a'])
  })

  it('closeRightTabs 对末项是 no-op', () => {
    seed(store, ['a', 'b'], 'b')
    store.closeRightTabs('b')
    expect(store.tabs).toHaveLength(2)
  })

  it('closeAllTabs 清空并复位激活项', () => {
    seed(store, ['a', 'b', 'c'], 'b')
    store.closeAllTabs()
    expect(store.tabs).toEqual([])
    expect(store.activeTabKey).toBe('')
  })
})

describe('stores/app 内容编辑', () => {
  let store: ReturnType<typeof useAppStore>

  beforeEach(() => {
    setActivePinia(createPinia())
    store = useAppStore()
  })

  it('updateText 改内容会置脏', () => {
    seed(store, ['a'], 'a')
    store.updateText('a', 'hello')
    expect(store.tabs[0].text).toBe('hello')
    expect(store.tabs[0].dirty).toBe(true)
  })

  it('updateText 内容相同不置脏（避免误报未保存）', () => {
    store.tabs = [tab('a', { text: 'same' })]
    store.updateText('a', 'same')
    expect(store.tabs[0].dirty).toBe(false)
  })

  it('updateText 找不到 key 不崩', () => {
    store.tabs = [tab('a')]
    expect(() => store.updateText('nope', 'x')).not.toThrow()
    expect(store.tabs[0].dirty).toBe(false)
  })
})

describe('stores/app 路径归一', () => {
  let store: ReturnType<typeof useAppStore>

  beforeEach(() => {
    setActivePinia(createPinia())
    store = useAppStore()
  })

  it('反斜杠统一成正斜杠', () => {
    expect(store.normalizeRel('a\\b\\c.java')).toBe('a/b/c.java')
  })

  it('空值归一为空串', () => {
    expect(store.normalizeRel('')).toBe('')
  })

  it('非 .java 原样返回', () => {
    expect(store.normalizeRel('a/b/pom.xml')).toBe('a/b/pom.xml')
  })

  it('.java 在树里有同名 .class 时改走 class 链路', () => {
    store.tree = [{ path: 'a/b/Foo.class', name: 'Foo.class' } as any]
    expect(store.normalizeRel('a/b/Foo.java')).toBe('a/b/Foo.class')
  })

  it('.java 在树里没有同名 .class 时保持 .java', () => {
    store.tree = [{ path: 'a/b/Bar.class', name: 'Bar.class' } as any]
    expect(store.normalizeRel('a/b/Foo.java')).toBe('a/b/Foo.java')
  })

  it('standaloneTabBase 取 Windows 路径的文件名', () => {
    const r = store.standaloneTabBase('C:\\Users\\me\\报告.docx')
    expect(r.rel).toBe('doc:C:\\Users\\me\\报告.docx')
    expect(r.title).toBe('报告.docx')
  })

  it('standaloneTabBase 取 POSIX 路径的文件名', () => {
    const r = store.standaloneTabBase('/tmp/a/b.txt')
    expect(r.title).toBe('b.txt')
  })
})

describe('stores/app getters', () => {
  let store: ReturnType<typeof useAppStore>

  beforeEach(() => {
    setActivePinia(createPinia())
    store = useAppStore()
  })

  it('activeTab 命中激活项', () => {
    seed(store, ['a', 'b'], 'b')
    expect(store.activeTab?.key).toBe('b')
  })

  it('activeTab 未命中为 undefined', () => {
    seed(store, ['a'], 'zzz')
    expect(store.activeTab).toBeUndefined()
  })

  it('dirtyCount 只数脏标签', () => {
    store.tabs = [tab('a', { dirty: true }), tab('b'), tab('c', { dirty: true })]
    expect(store.dirtyCount).toBe(2)
  })

  it('hasProject 跟随 inputPath', () => {
    expect(store.hasProject).toBe(false)
    store.inputPath = '/x/y.jar'
    expect(store.hasProject).toBe(true)
  })
})

/**
 * v3.18.0：包内条目保存回写。
 *
 * 这是本轮唯一会**覆盖用户原始压缩包**的路径，一旦走错分支就是数据事故：
 *  - 带 archiveOrigin 的标签必须走 archiveWrite（原地回写），不能走 writeFile（工程内写盘）；
 *  - 回写成功后要清脏、更新 sizeBytes，并广播事件让左侧树同步；
 *  - 回写失败必须保持 dirty=true，不能假装存成功了；
 *  - rel 是 archive: 但没有归属信息时，宁可报错也不要猜路径。
 */
describe('stores/app 包内条目保存', () => {
  let store: ReturnType<typeof useAppStore>

  beforeEach(() => {
    setActivePinia(createPinia())
    store = useAppStore()
    apiMock.writeFile.mockReset()
    apiMock.archiveWrite.mockReset()
    // node 环境没有 window；回写成功后会 dispatchEvent 通知树刷新，
    // 这里给一个最小 EventTarget 即可（不引入 jsdom，保持测试轻量）
    if (!(globalThis as any).window) (globalThis as any).window = new EventTarget()
  })

  const arcTab = () =>
    tab('k1', {
      rel: 'archive:D:/a/b.jar!!META-INF/MANIFEST.MF#1',
      title: 'MANIFEST.MF',
      text: 'Main-Class: A\n',
      dirty: true,
      sizeBytes: 3,
      archiveOrigin: { path: 'D:/a/b.jar', chain: [], entry: 'META-INF/MANIFEST.MF' },
    })

  it('带 archiveOrigin 时走原地回写而不是工程写盘', async () => {
    const t = arcTab()
    store.tabs = [t]
    store.activeTabKey = t.key
    apiMock.archiveWrite.mockResolvedValue({ ok: true, size: 14, encoding: 'UTF-8', totalEntries: 3 })

    await store.saveTab(t.key)

    expect(apiMock.archiveWrite).toHaveBeenCalledTimes(1)
    expect(apiMock.archiveWrite).toHaveBeenCalledWith(
      'D:/a/b.jar',
      [],
      'META-INF/MANIFEST.MF',
      'Main-Class: A\n',
      'UTF-8',
    )
    expect(apiMock.writeFile).not.toHaveBeenCalled()
  })

  it('回写成功后清脏并同步条目大小', async () => {
    const t = arcTab()
    store.tabs = [t]
    apiMock.archiveWrite.mockResolvedValue({ ok: true, size: 42, encoding: 'UTF-8', totalEntries: 3 })

    await store.saveTab(t.key)

    expect(t.dirty).toBe(false)
    expect(t.sizeBytes).toBe(42)
  })

  it('回写成功后广播 cc-archive-changed，供左侧树刷新', async () => {
    const t = arcTab()
    store.tabs = [t]
    apiMock.archiveWrite.mockResolvedValue({ ok: true, size: 7, encoding: 'UTF-8', totalEntries: 1 })

    const seen: any[] = []
    const onEvt = (e: Event) => seen.push((e as CustomEvent).detail)
    window.addEventListener('cc-archive-changed', onEvt)
    try {
      await store.saveTab(t.key)
    } finally {
      window.removeEventListener('cc-archive-changed', onEvt)
    }

    expect(seen).toHaveLength(1)
    expect(seen[0]).toEqual({ path: 'D:/a/b.jar', entry: 'META-INF/MANIFEST.MF', size: 7 })
  })

  it('回写失败时保持脏标记，不能假装保存成功', async () => {
    const t = arcTab()
    store.tabs = [t]
    apiMock.archiveWrite.mockRejectedValue(new Error('压缩包内找不到条目'))

    await expect(store.saveTab(t.key)).rejects.toThrow('找不到条目')
    expect(t.dirty).toBe(true)
  })

  it('rel 是 archive: 但缺归属信息时直接报错，不猜路径', async () => {
    const t = tab('k2', { rel: 'archive:D:/a/b.jar!!x.txt', dirty: true })
    store.tabs = [t]

    await expect(store.saveTab(t.key)).rejects.toThrow('缺少归属信息')
    expect(apiMock.archiveWrite).not.toHaveBeenCalled()
    expect(apiMock.writeFile).not.toHaveBeenCalled()
  })

  it('普通工程内文件仍然走 writeFile', async () => {
    const t = tab('k3', { rel: 'com/demo/A.java', dirty: true, text: 'class A{}' })
    store.tabs = [t]
    apiMock.writeFile.mockResolvedValue({ ok: true })

    await store.saveTab(t.key)

    expect(apiMock.writeFile).toHaveBeenCalledWith('com/demo/A.java', 'class A{}', 'UTF-8')
    expect(apiMock.archiveWrite).not.toHaveBeenCalled()
  })
})
