/**
 * main.ts —— Claude 大小姐反编译工坊 · Vue 前端入口
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代 Swing 侧 Main.java 的界面启动部分。
 * 后端 Java 进程由 Electron 主进程拉起（内嵌 JRE + ClaudeChan.jar），
 * 前端通过 window.__CC_API__ 拿到后端基址。
 */
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import { ArrowDown, ArrowRight, Close, Search, Setting, FolderOpened, Document, Star } from '@element-plus/icons-vue'

import App from './App.vue'
import i18n from './locales'
import './styles/main.css'

const app = createApp(App)
app.use(createPinia())
app.use(i18n)
app.use(ElementPlus)

// v3.8.0 wxr：按需注册 Element Plus 图标（模板里直接用 <arrow-down /> 等）
const ICONS = {
  ArrowDown,
  ArrowRight,
  Close,
  Search,
  Setting,
  FolderOpened,
  Document,
  Star,
}
for (const [name, comp] of Object.entries(ICONS)) {
  app.component(name, comp)
}

// v3.8.0 wxr：跟随系统偏好选择深/浅色主题
const prefersDark = window.matchMedia?.('(prefers-color-scheme: dark)')?.matches
if (prefersDark) document.documentElement.classList.add('dark')

app.mount('#app')
