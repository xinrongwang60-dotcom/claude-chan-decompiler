<script setup lang="ts">
/** OfficeChartView.vue —— 把 OOXML 图表数据还原成可读表格 + 简易条形图（v3.10.1） */
import { computed } from 'vue'
import type { OfficeChart } from '@/stores/app'

const props = defineProps<{ chart: OfficeChart | null }>()

const series = computed(() => props.chart?.series || [])
const maxValue = computed(() => {
  let m = 0
  for (const s of series.value) {
    for (const v of s.values) {
      const n = Number(String(v).replace(/,/g, ''))
      if (Number.isFinite(n)) m = Math.max(m, Math.abs(n))
    }
  }
  return m || 1
})
const categories = computed(() => {
  const set: string[] = []
  for (const s of series.value) for (const c of s.categories || []) if (!set.includes(c)) set.push(c)
  return set
})
function pct(v: string): number {
  const n = Number(String(v).replace(/,/g, ''))
  return Number.isFinite(n) ? Math.min(100, Math.round((Math.abs(n) / maxValue.value) * 100)) : 0
}
</script>

<template>
  <div v-if="chart" class="cc-chart">
    <div class="cc-chart-title">{{ chart.title || '内嵌图表' }}</div>
    <div v-if="categories.length" class="cc-chart-cats">{{ categories.join(' · ') }}</div>
    <div v-for="(s, i) in series" :key="i" class="cc-chart-series">
      <div class="cc-chart-series-name">{{ s.name || '系列 ' + (i + 1) }}</div>
      <div v-for="(v, vi) in s.values" :key="vi" class="cc-chart-row">
        <span class="cc-chart-cat">{{ s.categories?.[vi] || vi + 1 }}</span>
        <span class="cc-chart-track"><span class="cc-chart-bar" :style="{ width: pct(v) + '%' }" /></span>
        <span class="cc-chart-val">{{ v }}</span>
      </div>
      <div v-if="!s.values.length" class="cc-chart-empty">该系列没有缓存数值</div>
    </div>
    <table v-if="series.length" class="cc-chart-table">
      <thead>
        <tr>
          <th>系列</th>
          <th v-for="(c, i) in categories" :key="i">{{ c }}</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="(s, i) in series" :key="i">
          <td>{{ s.name || '系列 ' + (i + 1) }}</td>
          <td v-for="(c, ci) in categories" :key="ci">{{ s.values[ci] ?? '' }}</td>
        </tr>
      </tbody>
    </table>
    <div v-if="!series.length" class="cc-chart-empty">没有可还原的图表缓存数据</div>
  </div>
</template>

<style scoped>
.cc-chart {
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
}
.cc-chart-title {
  margin-bottom: 4px;
  font-size: 13px;
  font-weight: 600;
}
.cc-chart-cats {
  margin-bottom: 8px;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
.cc-chart-series {
  margin: 8px 0;
}
.cc-chart-series-name {
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--el-color-primary);
}
.cc-chart-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 3px;
  font-size: 11px;
}
.cc-chart-cat {
  min-width: 72px;
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-regular);
}
.cc-chart-track {
  flex: 1;
  height: 8px;
  border-radius: 4px;
  background: var(--el-fill-color);
  overflow: hidden;
}
.cc-chart-bar {
  display: block;
  height: 100%;
  background: var(--el-color-primary);
}
.cc-chart-val {
  min-width: 56px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
.cc-chart-table {
  width: 100%;
  margin-top: 10px;
  border-collapse: collapse;
  font-size: 11px;
}
.cc-chart-table th,
.cc-chart-table td {
  padding: 4px 7px;
  border: 1px solid var(--el-border-color-lighter);
  text-align: left;
}
.cc-chart-table th {
  background: var(--el-fill-color);
}
.cc-chart-empty {
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
</style>
