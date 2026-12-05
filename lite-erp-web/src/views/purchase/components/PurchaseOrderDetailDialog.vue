<template>
  <el-dialog
    :model-value="modelValue"
    title="采购订单明细"
    width="720px"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <el-descriptions :column="2" border size="small" style="margin-bottom: 12px">
      <el-descriptions-item label="单号">{{ detail?.order?.docNo }}</el-descriptions-item>
      <el-descriptions-item label="状态">{{ statusText(detail?.order?.status) }}</el-descriptions-item>
      <el-descriptions-item label="供应商">{{ detail?.order?.supplierName }}</el-descriptions-item>
      <el-descriptions-item label="金额">{{ money(detail?.order?.totalAmount) }}</el-descriptions-item>
    </el-descriptions>
    <el-table :data="detail?.items || []" border size="small">
      <el-table-column prop="materialCode" label="编码" width="110" />
      <el-table-column prop="materialName" label="物料" min-width="160" />
      <el-table-column prop="qty" label="数量" width="100" align="right" />
      <el-table-column label="录入" width="120" align="right">
        <template #default="{ row }">
          {{ row.inputQty ? `${row.inputQty} ${row.inputUnit}` : '—' }}
        </template>
      </el-table-column>
      <el-table-column prop="unitName" label="主单位" width="80" />
      <el-table-column prop="receivedQty" label="已入库" width="100" align="right" />
      <el-table-column prop="price" label="单价" width="100" align="right" />
      <el-table-column prop="amount" label="金额" width="110" align="right" />
    </el-table>
  </el-dialog>
</template>

<script setup>
defineProps({
  modelValue: { type: Boolean, default: false },
  detail: { type: Object, default: null }
})
const emit = defineEmits(['update:modelValue'])

function money(value) {
  return Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function statusText(status) {
  return { DRAFT: '草稿', CONFIRMED: '已确认', CLOSED: '已完成', CANCELLED: '已作废' }[status] || status
}
</script>