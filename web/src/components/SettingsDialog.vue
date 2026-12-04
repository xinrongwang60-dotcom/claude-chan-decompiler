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
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api/client'
import { useAppStore } from '@/stores/app'
import { useI18n } from 'vue-i18n'
import { LANGS } from '@/locales'

const props = defineProps<{ modelValue: boolean }>()
const emit = defineEmits<{ (e: 'update:modelValue', v: boolean): void }>()

const store = useAppStore()
const { locale } = useI18n()
const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})

const tab = ref<'ui' | 'ai' | 'about'>('ui')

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
    theme.value = c.theme || 'dark'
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
    ElMessage.success('界面设置已保存')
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
      // 空串表示保持原 Key 不变
      apiKey: aiKey.value.trim() ? aiKey.value.trim() : undefined,
    })
    aiKeyMask.value = r.keyMask || ''
    aiKey.value = ''
    ElMessage.success('AI 设置已保存')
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
    ElMessage.success('API Key 已清除')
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
          <el-form-item>
            <el-button type="primary" @click="saveAi">保存 AI 设置</el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 关于 -->
      <el-tab-pane label="关于" name="about">
        <div class="cc-about">
          <div class="cc-about-mark">✦</div>
          <h3>Claude 大小姐反编译工坊</h3>
          <p class="cc-about-ver">v{{ store.version }}</p>
          <p class="cc-about-desc">
            拖入 class / jar / apk 即可反编译查看与编辑。<br />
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
</style>
