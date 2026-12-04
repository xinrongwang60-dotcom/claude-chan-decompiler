<script setup lang="ts">
/**
 * EnginePanel.vue —— Claude 大小姐反编译工坊 · 引擎参数面板
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0：对应 Swing 侧 EngineOptions（v3.5.0 引擎参数化）。
 * 预设：默认 / 快速 / 保真 / 混淆 / 自定义；可调线程数与懒加载预取。
 */
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api/client'

const emit = defineEmits<{ (e: 'close'): void }>()

const preset = ref('default')
const threads = ref(0)
const prefetch = ref(true)
const prefetchSize = ref(40)
const customArgs = ref('')
const presets = ref<{ id: string; hint: string }[]>([])
const saving = ref(false)

onMounted(async () => {
  try {
    const r = await api.engineOptions()
    preset.value = r.preset || 'default'
    threads.value = r.threads ?? 0
    prefetch.value = !!r.prefetch
    prefetchSize.value = r.prefetchSize ?? 40
    customArgs.value = r.customArgs || ''
    presets.value = r.presets || []
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  }
})

async function save() {
  saving.value = true
  try {
    await api.setEngineOptions({
      preset: preset.value,
      threads: threads.value,
      prefetch: prefetch.value,
      prefetchSize: prefetchSize.value,
      customArgs: customArgs.value,
    })
    ElMessage.success('引擎参数已保存（下次反编译生效）')
  } catch (e: any) {
    ElMessage.error(e?.message || String(e))
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="cc-engine">
    <header class="cc-panel-head">
      <span class="cc-panel-title">{{ $t('engine.title') }}</span>
      <el-button size="small" text @click="emit('close')">{{ $t('ai.collapse') }}</el-button>
    </header>

    <div class="cc-engine-body">
      <el-form label-width="80px" size="small">
        <el-form-item :label="$t('engine.preset')">
          <el-select v-model="preset" style="width: 100%">
            <el-option v-for="p in presets" :key="p.id" :label="p.hint || p.id" :value="p.id" />
          </el-select>
        </el-form-item>

        <el-form-item :label="$t('engine.threads')">
          <el-input-number v-model="threads" :min="0" :max="32" controls-position="right" style="width: 100%" />
          <div class="cc-hint">{{ $t('engine.threadsHint') }}</div>
        </el-form-item>

        <el-form-item :label="$t('engine.prefetch')">
          <el-switch v-model="prefetch" />
          <span class="cc-hint cc-hint-inline">{{ $t('engine.prefetchHint') }}</span>
        </el-form-item>

        <el-form-item v-if="prefetch" :label="$t('engine.prefetchSize')">
          <el-input-number v-model="prefetchSize" :min="0" :max="500" controls-position="right" style="width: 100%" />
        </el-form-item>

        <el-form-item :label="$t('engine.custom')">
          <el-input
            v-model="customArgs"
            type="textarea"
            :rows="3"
            placeholder="如：dgs=1 rbr=1 rsy=1 din=1 das=1 den=1 hdc=1 lit=1"
          />
          <div class="cc-hint">{{ $t('engine.customHint') }}</div>
        </el-form-item>

        <el-form-item>
          <el-button type="primary" size="small" :loading="saving" @click="save">{{ $t('engine.save') }}</el-button>
        </el-form-item>
      </el-form>
    </div>
  </div>
</template>

<style scoped>
.cc-engine {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.cc-panel-head {
  display: flex;
  align-items: center;
  padding: 6px 10px;
  border-bottom: 1px solid var(--el-border-color-light);
  flex: none;
}

.cc-panel-title {
  font-weight: 500;
  font-size: 13px;
}

.cc-panel-head .el-button {
  margin-left: auto;
}

.cc-engine-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 10px;
}

.cc-hint {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
  margin-top: 2px;
}

.cc-hint-inline {
  margin-left: 8px;
}
</style>
