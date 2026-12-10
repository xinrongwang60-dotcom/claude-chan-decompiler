<script setup lang="ts">
/**
 * SettingsDialog.vue —— Claude 大小姐反编译工坊 · 设置中心
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：替代 Swing 侧 SettingsDialog.java。
 * 分组：界面 / AI 助手 / 关于。
 * 界面项（字号、缩放、主题、语言）落到后端 Config，AI 项落到 /api/ai/config。
 */
import { nextTick, onMounted, ref, useTemplateRef, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { toast } from '@/composables/toast'
import { api } from '@/api/client'
import { useAppStore } from '@/stores/app'
import { useI18n } from 'vue-i18n'
import { LANGS } from '@/locales'
import donateImg from '@/assets/donate.png'

const props = defineProps<{ initialTab?: string }>()
/** v-model:visible —— Vue 3.4+ 的 defineModel */
const visible = defineModel<boolean>({ required: true })

const store = useAppStore()
const { locale } = useI18n()

const TABS = ['ui', 'ai', 'support', 'help', 'about'] as const
const tab = ref<(typeof TABS)[number]>('ui')
const helpRef = useTemplateRef<HTMLElement>('helpRef')

/** 外部（帮助菜单/齿轮）打开时定位到指定页签。 */
watch(visible, (v) => {
  if (!v) return
  const t = props.initialTab || 'ui'
  tab.value = (TABS as readonly string[]).includes(t) ? (t as (typeof TABS)[number]) : 'ui'
  // 操作说明页每次从顶部开始，避免沿用上次滚动位置
  if (tab.value === 'help') {
    nextTick(() => helpRef.value?.scrollTo({ top: 0 }))
  }
})

/** 界面设置 */
const fontSize = ref(13)
const scale = ref(100)
const editorFontSize = ref(15)
const theme = ref('dark')
const lang = ref('zh')

/** AI 设置 */
const aiBaseUrl = ref('https://api.deepseek.com/v1')
const aiKey = ref('')
const aiKeyMask = ref('')
const aiModel = ref('deepseek-chat')
const aiProto = ref('openai')
const aiScope = ref('tool')
const aiCtxLimit = ref(350000)
/** wxr 2026-12-06：常用模型一键填充（地址/协议/模型名一起带出）。 */
const MODEL_PRESETS = [
  {
    label: 'Claude Fable 5.2（Anthropic）',
    model: 'claude-fable-5-2',
    baseUrl: 'https://api.anthropic.com',
    proto: 'anthropic',
  },
  {
    label: 'Claude Opus 5.5（Anthropic）',
    model: 'claude-opus-5-5',
    baseUrl: 'https://api.anthropic.com',
    proto: 'anthropic',
  },
  {
    label: 'Claude Sonnet 5.5（推荐）',
    model: 'claude-sonnet-5-5',
    baseUrl: 'https://api.anthropic.com',
    proto: 'anthropic',
  },
  {
    label: 'Claude Haiku 5.5（轻量）',
    model: 'claude-haiku-5-5',
    baseUrl: 'https://api.anthropic.com',
    proto: 'anthropic',
  },
  {
    label: 'DeepSeek Chat（OpenAI 兼容）',
    model: 'deepseek-chat',
    baseUrl: 'https://api.deepseek.com/v1',
    proto: 'openai',
  },
]
const presetKey = ref('')

function applyPreset(k: string) {
  const p = MODEL_PRESETS.find((x) => x.model === k)
  if (!p) return
  aiModel.value = p.model
  aiBaseUrl.value = p.baseUrl
  aiProto.value = p.proto
}

const LANGS2 = LANGS

const THEMES = [
  { v: 'dark', n: '深色' },
  { v: 'light', n: '浅色' },
  { v: 'aurora', n: '极光' },
]

onMounted(async () => {
  // v3.8.0 wxr：等 store.ready（令牌已拿到）再拉配置，否则会 403
  if (!store.ready) {
    await new Promise<void>((resolve) => {
      const t = setInterval(() => {
        if (store.ready) {
          clearInterval(t)
          resolve()
        }
      }, 120)
      setTimeout(() => {
        clearInterval(t)
        resolve()
      }, 8000)
    })
  }
  try {
    const c = await api.config()
    fontSize.value = c.fontSize || 13
    scale.value = c.scale || 100
    theme.value = c.theme || 'light'
    lang.value = c.lang || 'zh'
  } catch {
    /* 忽略：设置页允许在未连上后端时打开 */
  }
  try {
    const a = await api.aiConfig()
    aiBaseUrl.value = a.baseUrl || ''
    aiModel.value = a.model || ''
    aiProto.value = a.proto || 'openai'
    aiScope.value = a.scope || 'tool'
    aiCtxLimit.value = a.ctxLimit || 350000
    aiKeyMask.value = a.keyMask || ''
  } catch {
    /* 忽略 */
  }
})

/** 保存界面设置。 */
async function saveUi() {
  try {
    const r = await api.setConfig({
      fontSize: fontSize.value,
      scale: scale.value,
      editorFontSize: editorFontSize.value,
      theme: theme.value,
      lang: lang.value,
    })
    store.fontSize = r.fontSize ?? store.fontSize
    store.scale = r.scale ?? store.scale
    store.theme = r.theme ?? store.theme
    store.lang = r.lang ?? store.lang
    toast.success('界面设置已保存')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 保存 AI 设置。 */
async function saveAi() {
  try {
    const r = await api.setAiConfig({
      baseUrl: aiBaseUrl.value,
      model: aiModel.value,
      proto: aiProto.value,
      scope: aiScope.value,
      ctxLimit: aiCtxLimit.value,
      // 空串表示保持原 Key 不变
      apiKey: aiKey.value.trim() ? aiKey.value.trim() : undefined,
    })
    aiKeyMask.value = r.keyMask || ''
    aiKey.value = ''
    toast.success('AI 设置已保存')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/** 清除 API Key。 */
async function clearKey() {
  try {
    const r = await api.setAiConfig({ apiKey: '***clear***' })
    aiKeyMask.value = r.keyMask || ''
    aiKey.value = ''
    toast.success('API Key 已清除')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
}

/**
 * v3.8.0 wxr：语言切换立即生效（同时写入后端配置，跨端一致）。
 */
async function onLangChange(code: string) {
  locale.value = code
  store.lang = code
  try {
    await api.setConfig({ lang: code })
  } catch {
    // 后端写失败不影响前端切换
  }
}
</script>

<template>
  <el-dialog v-model="visible" title="设置" width="640px" top="8vh" class="cc-settings">
    <el-tabs v-model="tab">
      <!-- 界面 -->
      <el-tab-pane label="界面" name="ui">
        <el-form label-width="110px" class="cc-form">
          <el-form-item label="界面字号">
            <el-slider v-model="fontSize" :min="10" :max="22" :step="1" show-input style="width: 320px" />
          </el-form-item>
          <el-form-item label="整体缩放">
            <el-slider v-model="scale" :min="80" :max="150" :step="5" show-input style="width: 320px" />
          </el-form-item>
          <el-form-item label="编辑器字号">
            <el-slider v-model="editorFontSize" :min="11" :max="30" :step="1" show-input style="width: 320px" />
          </el-form-item>
          <el-form-item label="主题">
            <el-radio-group v-model="theme">
              <el-radio-button v-for="t in THEMES" :key="t.v" :value="t.v">{{ t.n }}</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="语言">
            <el-select v-model="lang" style="width: 200px" @change="onLangChange">
              <el-option v-for="l in LANGS2" :key="l.code" :label="l.name" :value="l.code" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="saveUi">保存界面设置</el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- AI 助手 -->
      <el-tab-pane label="AI 助手" name="ai">
        <el-form label-width="110px" class="cc-form">
          <el-form-item label="常用模型">
            <el-select
              v-model="presetKey"
              placeholder="选择后自动填充地址/协议/模型"
              style="width: 320px"
              @change="applyPreset"
            >
              <el-option v-for="p in MODEL_PRESETS" :key="p.model" :label="p.label" :value="p.model" />
            </el-select>
          </el-form-item>
          <el-form-item label="API 地址">
            <el-input v-model="aiBaseUrl" placeholder="https://api.deepseek.com/v1" />
          </el-form-item>
          <el-form-item label="协议">
            <el-radio-group v-model="aiProto">
              <el-radio-button value="openai">OpenAI 兼容</el-radio-button>
              <el-radio-button value="anthropic">Anthropic 官方</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="API Key">
            <el-input
              v-model="aiKey"
              type="password"
              show-password
              :placeholder="aiKeyMask ? `已配置（${aiKeyMask}），留空则不修改` : '尚未配置'"
            />
          </el-form-item>
          <el-form-item v-if="aiKeyMask" label=" ">
            <el-button size="small" type="danger" plain @click="clearKey">清除 API Key</el-button>
          </el-form-item>
          <el-form-item label="模型">
            <el-input v-model="aiModel" placeholder="deepseek-chat" />
          </el-form-item>
          <el-form-item label="默认权限">
            <el-radio-group v-model="aiScope">
              <el-radio-button value="tool">仅本工具</el-radio-button>
              <el-radio-button value="full">完全访问</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="上下文上限">
            <el-input-number v-model="aiCtxLimit" :min="20000" :max="2000000" :step="50000" controls-position="right" />
            <span class="cc-ai-hint">字符数；超出后自动丢弃较早消息，防止长聊拖慢响应</span>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="saveAi">保存 AI 设置</el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 支持开发者（wxr 2026-12-06：恢复收款码入口，图片随前端打包） -->
      <el-tab-pane label="支持开发者" name="support">
        <div class="cc-donate">
          <p class="cc-donate-tip">如果这个工具帮到了你，欢迎请我喝杯咖啡 ☕</p>
          <img class="cc-donate-img" :src="donateImg" alt="微信收款码" />
          <p class="cc-donate-sub">微信扫码 · 金额随意 · 感谢支持</p>
        </div>
      </el-tab-pane>

      <!-- 操作说明（wxr 2026-12-06：帮助菜单/设置里的一页功能说明） -->
      <el-tab-pane label="操作说明" name="help">
        <div ref="helpRef" class="cc-help">
          <section>
            <h4>1. 打开与反编译</h4>
            <ul>
              <li>文件菜单「打开文件 / 打开文件夹」，或把文件、文件夹直接拖进窗口。</li>
              <li>支持 class、jar、war、ear、zip、apk、dex、目录，以及任意普通文件。</li>
              <li>class 自动反编译；jar / apk 打开后左侧文件树浏览，apk 资源也可查看。</li>
              <li>工具 → 引擎参数：切换 Fernflower / CFR / jadx 预设、线程数、懒加载。</li>
            </ul>
          </section>
          <section>
            <h4>2. 浏览与编辑</h4>
            <ul>
              <li>单击文件树节点或搜索结果打开文件，多文件以标签页并存。</li>
              <li>标签右键：关闭其他、关闭左侧、关闭右侧、全部关闭；有未保存修改会先确认。</li>
              <li>
                左侧文件树右键：复制完整路径、打开文件所在位置、关闭 / 关闭其他 / 关闭左侧 / 关闭右侧 /
                全部关闭——不管点的是工程文件、压缩包内条目还是工作区根，都是同一套。
              </li>
              <li>文本类文件都能修改：java、xml、json、yml、sql、js、css、md 等；二进制给十六进制预览。</li>
            </ul>
          </section>
          <section>
            <h4>3. 保存与编码</h4>
            <ul>
              <li>保存 Ctrl+S，保存全部 Ctrl+Alt+S，另存为 Ctrl+Shift+S（文件菜单同款）。</li>
              <li>普通文件保存直接写回原文件；反编译 class 的修改保存在工程缓存里。</li>
              <li>中文乱码时用状态栏右侧「编码」切到 GBK / GB18030，会按新编码重新读取（未保存修改会提示）。</li>
            </ul>
          </section>
          <section>
            <h4>4. 搜索与导航</h4>
            <ul>
              <li>Ctrl+F 查找、Ctrl+H 替换；工具菜单里也有入口。</li>
              <li>视图 → 搜索面板：跨工程全文搜索，点击结果跳到对应行。</li>
              <li>视图 → 代码导航或 F12：搜索方法、类、调用者、继承；结果行内可查「引用」。</li>
              <li>Ctrl+G 输入行号跳转。</li>
            </ul>
          </section>
          <section>
            <h4>5. 视图、主题与设置</h4>
            <ul>
              <li>视图菜单：搜索 / 代码导航 / 历史面板开关，放大 / 缩小 / 重置界面字号。</li>
              <li>视图 → 浅色 / 深色 / 极光 切换主题，立即生效并记住。</li>
              <li>右上角齿轮（或文件 → 设置）打开设置：界面字号、整体缩放、编辑器字号、语言。</li>
            </ul>
          </section>
          <section>
            <h4>6. 历史与 AI 助手</h4>
            <ul>
              <li>视图 → 历史面板：列出编辑过的文件，点击可重新打开。</li>
              <li>右侧「AI 助手」：在设置 → AI 助手里填 API 地址、Key、模型后即可对话。</li>
              <li>权限「仅本工具 / 完全访问」控制 AI 能调用的操作范围；Ctrl+Enter 发送。</li>
              <li>
                MCP 接入：tools/mcp/claude_chan_mcp.py（25 个工具，协议 2025-06-18），配置见 tools/mcp/README.md。
              </li>
            </ul>
          </section>
          <section>
            <h4>7. 顶栏快捷操作 / 导出与退出</h4>
            <ul>
              <li>
                顶栏那排彩色按钮是常用操作的快捷入口：打开、保存、查找、反编译、打补丁；
                复制路径、打开位置、导出工程、打印预览（Ctrl+P）。都是彩色文字按钮，
                悬浮有高光、点击有涟漪，不用再进菜单一层层找。
              </li>
              <li>导出 Gradle 工程：按包目录导出当前工程，Android 工程自动补 Gradle 结构。</li>
              <li>文件 → 最近打开：查看历史打开记录，可一键清空。</li>
              <li>关闭文件或退出前，有未保存修改都会弹确认。</li>
            </ul>
          </section>
          <section>
            <h4>8. 快捷键</h4>
            <div class="cc-keys">
              <span>
                <b>Ctrl+F</b>
                查找
              </span>
              <span>
                <b>Ctrl+H</b>
                替换
              </span>
              <span>
                <b>Ctrl+G</b>
                跳行
              </span>
              <span>
                <b>F12</b>
                代码导航
              </span>
              <span>
                <b>Ctrl+S</b>
                保存
              </span>
              <span>
                <b>Ctrl+Alt+S</b>
                保存全部
              </span>
              <span>
                <b>Ctrl+Shift+S</b>
                另存为
              </span>
              <span>
                <b>Ctrl+W</b>
                关闭当前
              </span>
              <span>
                <b>Ctrl+Enter</b>
                发送 AI 消息
              </span>
            </div>
          </section>
        </div>
      </el-tab-pane>

      <!-- 关于 -->
      <el-tab-pane label="关于" name="about">
        <div class="cc-about">
          <div class="cc-about-mark">✦</div>
          <h3>Claude 大小姐反编译工坊</h3>
          <p class="cc-about-ver">v{{ store.version }}</p>
          <p class="cc-about-desc">
            拖入 class / jar / apk 即可反编译查看与编辑。
            <br />
            支持 Fernflower / CFR / jadx 三引擎、AI 助手、代码导航、文件历史备份。
          </p>
          <div class="cc-about-links">
            <span>开发者：wxr</span>
            <span>联系邮箱：2807660832@qq.com</span>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>
  </el-dialog>
</template>

<style scoped>
.cc-form :deep(.el-form-item) {
  margin-bottom: 18px;
}

.cc-ai-hint {
  margin-left: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.cc-about {
  text-align: center;
  padding: 12px 0 20px;
}

.cc-about-mark {
  font-size: 30px;
  color: var(--el-color-primary);
  margin-bottom: 6px;
}

.cc-about h3 {
  margin: 0 0 4px;
  font-size: 16px;
  font-weight: 500;
}

.cc-about-ver {
  margin: 0 0 12px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.cc-about-desc {
  margin: 0 0 16px;
  color: var(--el-text-color-regular);
  line-height: 1.8;
}

.cc-about-links {
  display: flex;
  justify-content: center;
  gap: 16px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/* wxr 2026-12-06：支持开发者收款码 */
.cc-donate {
  text-align: center;
  padding: 8px 0 20px;
}

.cc-donate-tip {
  margin: 0 0 14px;
  color: var(--el-text-color-regular);
}

.cc-donate-img {
  width: 220px;
  max-width: 60%;
  border-radius: 10px;
  border: 1px solid var(--el-border-color-light);
  background: #fff;
  padding: 6px;
}

.cc-donate-sub {
  margin: 12px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/* wxr 2026-12-06：操作说明页 */
.cc-help {
  max-height: 58vh;
  overflow-y: auto;
  padding-right: 10px;
  line-height: 1.75;
  color: var(--el-text-color-regular);
  font-size: 13px;
}

.cc-help section {
  margin-bottom: 14px;
}

.cc-help h4 {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.cc-help ul {
  margin: 0;
  padding-left: 18px;
}

.cc-help li {
  margin: 3px 0;
}

.cc-keys {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px 18px;
}

.cc-keys b {
  display: inline-block;
  min-width: 86px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  font-family: Consolas, monospace;
  font-size: 12px;
}
</style>
