<template>
  <div>
    <el-radio-group
      :model-value="groupBy"
      size="small"
      style="margin-bottom: 10px"
      @update:model-value="onChange"
    >
      <el-radio-button label="customer">按客户</el-radio-button>
      <el-radio-button label="material">按物料</el-radio-button>
    </el-radio-group>
    <el-table :data="rows" border size="small" max-height="380">
      <el-table-column v-if="groupBy === 'material'" prop="code" label="编码" width="120" />
      <el-table-column prop="name" label="对象" min-width="180" show-overflow-tooltip />
      <el-table-column v-if="groupBy === 'material'" prop="qty" label="数量" width="100" align="right" />
      <el-table-column prop="salesAmount" label="销售额" width="140" align="right">
        <template #default="{ row }">{{ money(row.salesAmount) }}</template>
      </el-table-column>
      <el-table-column prop="costAmount" label="成本" width="140" align="right">
        <template #default="{ row }">{{ money(row.costAmount) }}</template>
      </el-table-column>
      <el-table-column prop="grossProfit" label="毛利" width="140" align="right">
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
const props = defineProps({
  rows: { type: Array, default: () => [] },
  groupBy: { type: String, default: 'customer' }
})
const emit = defineEmits(['update:groupBy', 'change'])

function onChange(value) {
  emit('update:groupBy', value)
  emit('change', value)
}

function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
</script>

<style scoped>
.warn-text {
  color: #e6a23c;
  font-weight: 600;
}
</style>