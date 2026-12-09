/**
 * vitest.config.ts —— 前端单元测试配置（v3.16.0）
 *
 * 只测纯逻辑（utils / stores / api 的纯函数），不依赖浏览器 DOM，
 * 因此用 node 环境即可，跑得快。组件级测试后续可按需切 jsdom。
 */
import { defineConfig } from 'vitest/config'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  test: {
    environment: 'node',
    include: ['src/**/*.test.ts'],
    coverage: {
      provider: 'v8',
      reporter: ['text', 'html'],
      include: ['src/utils/**', 'src/api/**', 'src/stores/**'],
    },
  },
})
