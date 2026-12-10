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
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import {
  ArrowDown,
  ArrowRight,
  Close,
  Search,
  Setting,
  FolderOpened,
  Document,
  Star,
  // wxr 2026-12-05：菜单项图标（用户反馈「菜单没有图标不完整」）
  Menu,
  EditPen,
  ZoomIn,
  Position,
  Cpu,
  Download,
  Clock,
  Files,
  // wxr 2026-12-06：视图菜单字号缩放/重置图标
  ZoomOut,
  Refresh,
  // wxr 2026-12-06：顶栏主题切换图标
  Sunny,
  Moon,
  MagicStick,
  SwitchButton,
  // wxr 2026-12-08：打印中心菜单图标
  Printer,
  // wxr 2026-12-10：顶栏快捷操作（复制完整路径）+ 审计按钮告警图标
  // 这两个以前只在模板里写、从没注册，Vue 找不到组件就渲染成空白圆——审计按钮一直是空心的
  DocumentCopy,
  Warning,
} from '@element-plus/icons-vue'

import App from './App.vue'
import i18n from './locales'
import './styles/main.css'

const app = createApp(App)
app.use(createPinia())
app.use(i18n)
/**
 * wxr 2026-12-05：Element Plus 必须显式指定中文语言包。
 * 不传 locale 时组件内置文案（分页「Total」、表格「No Data」、
 * 日期选择器月份/星期、上传提示等）默认是英文，会让界面中英混杂。
 * 这里固定中文为默认；用户在设置里切到其他语言时，界面主体文案由
 * vue-i18n 切换，Element Plus 组件文案保持中文（与产品默认中文一致）。
 */
app.use(ElementPlus, { locale: zhCn })

// v3.8.0 wxr：按需注册 Element Plus 图标（模板里直接用 <arrow-down /> 等）
// wxr 2026-12-05：Menu 改名 IconMenu 注册，避免和 HTML 原生 <menu> 标签冲突。
const ICONS = {
  ArrowDown,
  ArrowRight,
  Close,
  Search,
  Setting,
  FolderOpened,
  Document,
  Star,
  IconMenu: Menu,
  EditPen,
  ZoomIn,
  ZoomOut,
  Refresh,
  Position,
  Cpu,
  Download,
  Clock,
  Files,
  Sunny,
  Moon,
  MagicStick,
  SwitchButton,
  Printer,
  DocumentCopy,
  Warning,
}
for (const [name, comp] of Object.entries(ICONS)) {
  app.component(name, comp)
}

// wxr 2026-12-06：软件默认浅色主题；实际主题在 App.vue 里跟随 store.theme（设置/顶栏可切换），
// 不再按系统 prefers-color-scheme 决定，避免首屏深色闪烁。
document.documentElement.classList.remove('dark')

app.mount('#app')
