/**
 * vite-env.d.ts —— Claude 大小姐反编译工坊 · Vue 前端类型声明
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 wxr：补 Vite 客户端类型（?worker / ?raw / ?url 等资源查询后缀），
 * 否则 monaco 的 worker import 会被 TS 判为"找不到模块"。
 */

/// <reference types="vite/client" />

declare module '*?worker' {
  const workerConstructor: {
    new (options?: { name?: string }): Worker
  }
  export default workerConstructor
}

declare module '*?worker&inline' {
  const workerConstructor: {
    new (options?: { name?: string }): Worker
  }
  export default workerConstructor
}

declare module '*?raw' {
  const content: string
  export default content
}

declare module '*?url' {
  const url: string
  export default url
}

/**
 * v3.9.0 wxr：Monaco 语言按需加载用的路径别名。
 * 这些 register.js 是纯副作用模块，没有类型声明；按 any 处理即可。
 */
declare module '@monaco-core' {
  const monaco: any
  export default monaco
}
declare module '@monaco-langs/*' {
  const register: any
  export default register
}
declare module '@monaco-language/*' {
  const contribution: any
  export default contribution
}
declare module '@monaco-editor-core/*' {
  const contribution: any
  export default contribution
}
