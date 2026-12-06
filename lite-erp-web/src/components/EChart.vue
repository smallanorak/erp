<template>
  <div ref="host" class="echart" :style="{ height: height + 'px' }"></div>
</template>

<script setup>
import { onMounted, onBeforeUnmount, onActivated, watch, ref } from 'vue'
import * as echarts from 'echarts/core'
import { LineChart, BarChart } from 'echarts/charts'
import {
  GridComponent, TooltipComponent, LegendComponent, DataZoomComponent, MarkLineComponent
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

// 按需注册：只引折线、柱状与坐标轴/提示/图例，打包比全量 echarts 少一半以上
echarts.use([
  LineChart, BarChart,
  GridComponent, TooltipComponent, LegendComponent, DataZoomComponent, MarkLineComponent,
  CanvasRenderer
])

const props = defineProps({
  option: { type: Object, required: true },
  height: { type: Number, default: 280 }
})

const host = ref(null)
let chart = null

function render() {
  if (chart && props.option) chart.setOption(props.option, true)
}

function resize() {
  if (chart) chart.resize()
}

onMounted(() => {
  chart = echarts.init(host.value)
  render()
  window.addEventListener('resize', resize)
})

// 报表页在 keep-alive 里，切走再回来容器尺寸才确定，需要补一次 resize
onActivated(resize)

onBeforeUnmount(() => {
  window.removeEventListener('resize', resize)
  if (chart) chart.dispose()
  chart = null
})

watch(() => props.option, render, { deep: true })
</script>

<style scoped>
.echart {
  width: 100%;
}
</style>