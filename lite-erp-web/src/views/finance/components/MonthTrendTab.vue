<template>
  <div>
    <div class="chart-head">
      <span class="legend"><i class="dot sales"></i>销售额</span>
      <span class="legend"><i class="dot gross"></i>毛利</span>
      <span class="muted">近 6 个月，退货按退货日期扣回当月</span>
    </div>
    <svg class="trend-chart" :viewBox="`0 0 ${CHART_W} ${CHART_H}`" role="img" aria-label="近 6 个月销售额与毛利柱状图">
      <line :x1="PAD_L" :y1="CHART_H - PAD_B" :x2="CHART_W - PAD_L" :y2="CHART_H - PAD_B" class="axis" />
      <g v-for="bar in bars" :key="bar.month">
        <rect :x="bar.x - bar.barW - 2" :y="bar.y1" :width="bar.barW" :height="bar.h1" class="bar-sales" rx="2">
          <title>{{ bar.month }} 销售额 {{ money(bar.salesAmount) }}</title>
        </rect>
        <rect :x="bar.x + 2" :y="bar.y2" :width="bar.barW" :height="bar.h2" class="bar-gross" rx="2">
          <title>{{ bar.month }} 毛利 {{ money(bar.grossProfit) }}（{{ bar.grossRate }}%）</title>
        </rect>
        <text :x="bar.x" :y="CHART_H - 8" class="axis-label" text-anchor="middle">{{ bar.label }}</text>
      </g>
    </svg>
    <el-table :data="rows" border size="small" style="margin-top: 12px">
      <el-table-column prop="month" label="月份" width="120" />
      <el-table-column label="销售额" width="150" align="right">
        <template #default="{ row }">{{ money(row.salesAmount) }}</template>
      </el-table-column>
      <el-table-column label="成本" width="150" align="right">
        <template #default="{ row }">{{ money(row.salesCost) }}</template>
      </el-table-column>
      <el-table-column label="毛利" width="150" align="right">
        <template #default="{ row }">{{ money(row.grossProfit) }}</template>
      </el-table-column>
      <el-table-column label="毛利率" width="110" align="right">
        <template #default="{ row }">
          <span :class="Number(row.grossRate) < 10 ? 'warn-text' : ''">{{ row.grossRate }}%</span>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  rows: { type: Array, default: () => [] }
})

const CHART_W = 720
const CHART_H = 200
const PAD_L = 12
const PAD_B = 28

/** 柱状图不引图表库：两个系列、六个月，SVG 手画比多 80KB 依赖划算 */
const bars = computed(() => {
  const rows = props.rows || []
  if (!rows.length) return []
  const max = Math.max(1, ...rows.map((r) => Math.max(0, Number(r.salesAmount) || 0)))
  const innerW = CHART_W - PAD_L * 2
  const slot = innerW / rows.length
  const barW = Math.min(24, slot / 3)
  const usableH = CHART_H - PAD_B - 10
  return rows.map((r, i) => {
    const x = PAD_L + slot * i + slot / 2
    const h1 = Math.max(0, (Number(r.salesAmount) || 0) / max) * usableH
    const h2 = Math.max(0, (Number(r.grossProfit) || 0) / max) * usableH
    return {
      ...r,
      x,
      barW,
      h1,
      h2,
      y1: CHART_H - PAD_B - h1,
      y2: CHART_H - PAD_B - h2,
      label: String(r.month || '').slice(5)
    }
  })
})

function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
</script>

<style scoped>
.warn-text {
  color: #e6a23c;
  font-weight: 600;
}
.chart-head {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 6px;
  font-size: 13px;
}
.legend {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #4b5563;
}
.legend .dot {
  width: 10px;
  height: 10px;
  border-radius: 2px;
  display: inline-block;
}
.dot.sales {
  background: #409eff;
}
.dot.gross {
  background: #67c23a;
}
.trend-chart {
  width: 100%;
  height: 210px;
}
.trend-chart .axis {
  stroke: #e5e7eb;
  stroke-width: 1;
}
.trend-chart .bar-sales {
  fill: #409eff;
}
.trend-chart .bar-gross {
  fill: #67c23a;
}
.trend-chart .axis-label {
  font-size: 11px;
  fill: #9ca3af;
}
</style>