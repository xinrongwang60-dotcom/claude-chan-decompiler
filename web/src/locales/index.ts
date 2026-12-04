/**
 * locales/index.ts —— Claude 大小姐反编译工坊 · Vue 前端多语言装配
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 wxr：12 语言（与 Swing 侧保持一致）。
 * 中文 + 英文为完整翻译，其余 10 种当前回退英文（见 tools/gen_locales.py 说明）。
 */
import { createI18n } from 'vue-i18n'
import zh from './zh'
import en from './en'
import ja from './ja'
import ko from './ko'
import fr from './fr'
import de from './de'
import es from './es'
import ru from './ru'
import pt from './pt'
import vi from './vi'
import id from './id'
import zhTW from './zh-TW'

export const LANGS = [
  { code: 'zh', name: '简体中文' },
  { code: 'zh-TW', name: '繁體中文' },
  { code: 'en', name: 'English' },
  { code: 'ja', name: '日本語' },
  { code: 'ko', name: '한국어' },
  { code: 'fr', name: 'Français' },
  { code: 'de', name: 'Deutsch' },
  { code: 'es', name: 'Español' },
  { code: 'ru', name: 'Русский' },
  { code: 'pt', name: 'Português' },
  { code: 'vi', name: 'Tiếng Việt' },
  { code: 'id', name: 'Bahasa Indonesia' },
]

export const i18n = createI18n({
  legacy: false,
  globalInjection: true,
  locale: 'zh',
  fallbackLocale: 'en',
  messages: {
    zh,
    'zh-TW': zhTW,
    en,
    ja,
    ko,
    fr,
    de,
    es,
    ru,
    pt,
    vi,
    id,
  },
})

export default i18n
