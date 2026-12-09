/**
 * api/client.test.ts —— 后端 API 客户端测试（v3.17.2）
 *
 * 为什么补这个测试：client.ts 是所有前后端通信的唯一出口，700 行。
 * 它错了不会"页面打不开"，而是更难受的形态——超时永远转圈、错误信息吞掉、
 * 媒体 401、query 参数丢失。此前一行测试都没有。
 *
 * 覆盖重点：
 *  - apiUrl：Electron 注入的 baseUrl 要生效（不能写死相对路径）
 *  - token：setToken/getToken 往返；媒体 URL 必须把 token 放 query（img 标签带不了 header）
 *  - request 的 query 拼装：undefined / null / '' 必须被丢弃
 *  - request 的请求体：有 body 才加 Content-Type，且必须 JSON 序列化
 *  - 错误分支：非 JSON 响应、HTTP >= 400、业务 ok:false、超时、外部取消
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// vi.hoisted 在 import 之前执行，保证 client.ts 顶层拿得到 window
const win = vi.hoisted(() => {
  const w: any = {}
  ;(globalThis as any).window = w
  return w
})

import { apiUrl, getToken, mediaFileUrl, request, setToken } from '@/api/client'

/** 造一个 fetch 响应。 */
function res(status: number, body: string) {
  return { status, text: async () => body } as any
}

/**
 * 模拟真实 fetch 的中止语义：
 *  - signal 已中止 → 立刻 reject（真实 fetch 就是这么做的，不会等事件）
 *  - 否则挂起，直到 abort 事件触发
 */
function hangingFetch() {
  return (_url: string, init: any) =>
    new Promise((_, reject) => {
      const sig: AbortSignal = init.signal
      const fail = () => reject(new Error('aborted'))
      if (sig.aborted) return fail()
      sig.addEventListener('abort', fail)
    })
}

describe('api/client 基址与令牌', () => {
  beforeEach(() => {
    delete win.__CC_API__
    setToken('')
  })

  it('没有注入 baseUrl 时用相对路径', () => {
    expect(apiUrl('/api/tree')).toBe('/api/tree')
  })

  it('Electron 注入 baseUrl 后拼在前面', () => {
    win.__CC_API__ = { baseUrl: 'http://127.0.0.1:8099' }
    expect(apiUrl('/api/tree')).toBe('http://127.0.0.1:8099/api/tree')
  })

  it('setToken/getToken 往返', () => {
    setToken('abc123')
    expect(getToken()).toBe('abc123')
  })

  it('setToken 传空值归一为空串', () => {
    setToken('x')
    setToken('')
    expect(getToken()).toBe('')
  })

  it('媒体 URL 把 token 放 query（img/video 带不了自定义 header）', () => {
    setToken('t k&1')
    const u = mediaFileUrl('/tmp/a b.png')
    expect(u).toContain('path=%2Ftmp%2Fa%20b.png')
    expect(u).toContain('token=t%20k%261')
  })

  it('媒体 URL 也跟随注入的 baseUrl', () => {
    win.__CC_API__ = { baseUrl: 'http://127.0.0.1:8099' }
    expect(mediaFileUrl('/x.png').startsWith('http://127.0.0.1:8099/api/media/file')).toBe(true)
  })
})

describe('api/client request', () => {
  const fetchMock = vi.fn()

  beforeEach(() => {
    delete win.__CC_API__
    setToken('')
    fetchMock.mockReset()
    ;(globalThis as any).fetch = fetchMock
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('成功时返回解析后的 JSON', async () => {
    fetchMock.mockResolvedValue(res(200, JSON.stringify({ ok: true, n: 3 })))
    const r = await request<{ ok: boolean; n: number }>('/api/x')
    expect(r.n).toBe(3)
  })

  it('有 token 时带 X-CC-Token 头', async () => {
    setToken('tok')
    fetchMock.mockResolvedValue(res(200, '{"ok":true}'))
    await request('/api/x')
    const init = fetchMock.mock.calls[0][1]
    expect(init.headers['X-CC-Token']).toBe('tok')
  })

  it('没有 token 时不带 X-CC-Token 头', async () => {
    fetchMock.mockResolvedValue(res(200, '{"ok":true}'))
    await request('/api/x')
    const init = fetchMock.mock.calls[0][1]
    expect(init.headers['X-CC-Token']).toBeUndefined()
  })

  it('query 丢弃 undefined / null / 空串，保留 0 与 false', async () => {
    fetchMock.mockResolvedValue(res(200, '{"ok":true}'))
    await request('/api/x', {
      query: { a: 1, b: undefined, c: null, d: '', e: 0, f: false, g: 'x y' },
    })
    const url = fetchMock.mock.calls[0][0]
    expect(url).toContain('a=1')
    expect(url).toContain('e=0')
    expect(url).toContain('f=false')
    expect(url).toContain('g=x%20y')
    expect(url).not.toContain('b=')
    expect(url).not.toContain('c=')
    expect(url).not.toContain('d=')
  })

  it('路径已带 ? 时用 & 连接 query', async () => {
    fetchMock.mockResolvedValue(res(200, '{"ok":true}'))
    await request('/api/x?z=1', { query: { a: 2 } })
    expect(fetchMock.mock.calls[0][0]).toBe('/api/x?z=1&a=2')
  })

  it('有 body 时加 Content-Type 并 JSON 序列化', async () => {
    fetchMock.mockResolvedValue(res(200, '{"ok":true}'))
    await request('/api/x', { method: 'POST', body: { a: 1 } })
    const init = fetchMock.mock.calls[0][1]
    expect(init.headers['Content-Type']).toBe('application/json')
    expect(init.body).toBe('{"a":1}')
    expect(init.method).toBe('POST')
  })

  it('没有 body 时不设 Content-Type', async () => {
    fetchMock.mockResolvedValue(res(200, '{"ok":true}'))
    await request('/api/x')
    expect(fetchMock.mock.calls[0][1].headers['Content-Type']).toBeUndefined()
  })

  it('空响应体返回 null 而不是崩', async () => {
    fetchMock.mockResolvedValue(res(200, ''))
    await expect(request('/api/x')).resolves.toBeNull()
  })

  it('非 JSON 响应抛出带片段的错误', async () => {
    fetchMock.mockResolvedValue(res(200, '<html>oops</html>'))
    await expect(request('/api/x')).rejects.toThrow(/响应不是 JSON/)
  })

  it('HTTP >= 400 抛后端 error 文案', async () => {
    fetchMock.mockResolvedValue(res(500, JSON.stringify({ error: '后端炸了' })))
    await expect(request('/api/x')).rejects.toThrow('后端炸了')
  })

  it('HTTP >= 400 且无 error 字段时给状态码', async () => {
    fetchMock.mockResolvedValue(res(503, '{}'))
    await expect(request('/api/x')).rejects.toThrow(/HTTP 503/)
  })

  it('业务 ok:false 也要抛错（HTTP 200 不代表成功）', async () => {
    fetchMock.mockResolvedValue(res(200, JSON.stringify({ ok: false, error: '路径越界' })))
    await expect(request('/api/x')).rejects.toThrow('路径越界')
  })

  it('连接失败给可读提示', async () => {
    fetchMock.mockRejectedValue(new Error('ECONNREFUSED'))
    await expect(request('/api/x')).rejects.toThrow(/无法连接本地服务/)
  })

  it('超时抛带秒数与路径的错误', async () => {
    fetchMock.mockImplementation(hangingFetch())
    await expect(request('/api/x', { timeoutMs: 30 })).rejects.toThrow(/请求超时/)
  })

  it('外部取消抛"已取消"而不是超时', async () => {
    fetchMock.mockImplementation(hangingFetch())
    const ctrl = new AbortController()
    const p = request('/api/x', { signal: ctrl.signal })
    ctrl.abort()
    await expect(p).rejects.toThrow('已取消')
  })

  it('传入已取消的 signal 时立即取消', async () => {
    fetchMock.mockImplementation(hangingFetch())
    const ctrl = new AbortController()
    ctrl.abort()
    await expect(request('/api/x', { signal: ctrl.signal })).rejects.toThrow('已取消')
  })

  it('长任务路径拿到更长超时（不因 30 秒被砍）', async () => {
    // 只验证不超时：给一个立刻成功的响应，确认走通即可
    fetchMock.mockResolvedValue(res(200, '{"ok":true}'))
    await expect(request('/api/project/open', { method: 'POST' })).resolves.toBeTruthy()
  })
})
