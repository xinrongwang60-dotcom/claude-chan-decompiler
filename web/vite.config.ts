/**
 * Claude 大小姐反编译工坊 · Vue 3 前端构建配置
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写计划：后端 Java 逻辑不动，前端用 Vue3 + Element Plus 重写。
 * 开发期用 proxy 把 /api 转发到本地 Java 桥接服务。
 * 后端端口用 .env 的 CC_API_PORT 覆盖（默认 17860，与 Java 侧默认探测段一致）。
 */
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const apiPort = env.CC_API_PORT || '17860'

  return {
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
        // v3.9.0：monaco 0.58 的 exports 通配在 Vite 下解析不到 register 子路径，
        // 直接把语言定义目录做成别名，静态/动态 import 都能命中真实文件。
        '@monaco-langs': fileURLToPath(new URL('./node_modules/monaco-editor/esm/vs/languages/definitions', import.meta.url)),
        // 轻量编辑器入口：monaco-editor 主入口会一次导入全部 84 种语言，
        // 走 editor.api 才能做到语言按需加载。
        '@monaco-core': fileURLToPath(new URL('./node_modules/monaco-editor/esm/vs/editor/editor.api.js', import.meta.url)),
        '@monaco-editor-core': fileURLToPath(new URL('./node_modules/monaco-editor/esm/vs/editor', import.meta.url)),
        // JSON/CSS/HTML/TS 语言服务（校验、补全、折叠）不在 basic-languages 里
        '@monaco-language': fileURLToPath(new URL('./node_modules/monaco-editor/esm/vs/language', import.meta.url)),
      },
    },
    // Electron 打包时用相对路径加载资源
    base: './',
    server: {
      port: 5180,
      strictPort: false,
      proxy: {
        // /api 转发到 Java 后端桥接服务
        '/api': {
          target: `http://127.0.0.1:${apiPort}`,
          changeOrigin: false,
        },
      },
    },
    build: {
      outDir: 'dist',
      emptyOutDir: true,
      chunkSizeWarningLimit: 5000,
      rollupOptions: {
        output: {
          manualChunks(id: string) {
            // v3.8.0 wxr：monaco 与 element-plus 体积大，单独分包，
            // 让首屏只加载业务代码，编辑器按需再拉。
            // v3.9.0：语言定义不能被塞进 monaco 主包，否则按需加载失去意义
            if (id.includes('node_modules/monaco-editor')) {
              if (id.includes('/languages/definitions/')) return undefined
              return 'monaco'
            }
            if (id.includes('node_modules/@element-plus')) return 'element'
            if (id.includes('node_modules/element-plus')) return 'element'
            if (
              id.includes('node_modules/vue') ||
              id.includes('node_modules/pinia') ||
              id.includes('node_modules/vue-i18n') ||
              id.includes('node_modules/@intlify')
            ) {
              return 'vendor'
            }
            return undefined
          },
        },
      },
    },
  }
})
