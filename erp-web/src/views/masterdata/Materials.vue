<template>
  <MasterDataTable title="物料" :api="materialApi" :columns="columns" :fields="fields" />
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { materialApi, unitApi } from '../../api'
import MasterDataTable from '../../components/MasterDataTable.vue'

const units = ref([])

// 有副单位时把换算关系直接显示在列表里，省得点开才知道 1 吨等于多少
function unitLabel(row) {
  if (!row.auxUnitName) return row.unitName || '—'
  return `${row.unitName} · 1${row.auxUnitName}=${row.auxRate}${row.unitName}`
}

onMounted(async () => {
  units.value = await unitApi.list()
})

const columns = [
  { prop: 'code', label: '物料编码', width: 130 },
  { prop: 'name', label: '物料名称', minWidth: 160 },
  { prop: 'spec', label: '规格型号', minWidth: 150 },
  { prop: 'category', label: '分类', width: 100 },
  { prop: 'unitName', label: '单位', width: 200, formatter: unitLabel },
  { prop: 'purchasePrice', label: '参考进价', width: 110, align: 'right' },
  { prop: 'salePrice', label: '参考售价', width: 110, align: 'right' },
  { prop: 'minPrice', label: '最低售价', width: 110, align: 'right' },
  { prop: 'safetyStock', label: '安全库存', width: 110, align: 'right' },
  {
    prop: 'batchManaged',
    label: '批次管理',
    width: 100,
    formatter: (row) => (row.batchManaged === 1 ? '启用' : '—')
  },
  {
    prop: 'status',
    label: '状态',
    width: 90,
    formatter: (row) => (row.status === 1 ? '启用' : '停用')
  }
]

const fields = computed(() => [
  { prop: 'code', label: '物料编码', required: true },
  { prop: 'name', label: '物料名称', required: true },
  { prop: 'spec', label: '规格型号' },
  { prop: 'category', label: '分类' },
  {
    prop: 'unitId',
    label: '计量单位',
    type: 'select',
    linkedProp: 'unitName',
    options: units.value.map((u) => ({ value: u.id, label: u.name }))
  },
  {
    prop: 'auxUnitId',
    label: '副单位',
    type: 'select',
    linkedProp: 'auxUnitName',
    options: units.value.map((u) => ({ value: u.id, label: u.name }))
  },
  {
    prop: 'auxRate',
    label: '换算率',
    type: 'number',
    precision: 6,
    default: 1,
    placeholder: '1 副单位 = ? 主单位'
  },
  { prop: 'barcode', label: '条码' },
  { prop: 'purchasePrice', label: '参考进价', type: 'number' },
  { prop: 'salePrice', label: '参考售价', type: 'number' },
  { prop: 'minPrice', label: '最低售价', type: 'number', placeholder: '低于此价下单需放行，0 为不限' },
  { prop: 'safetyStock', label: '安全库存', type: 'number', precision: 4 },
  { prop: 'batchManaged', label: '批次管理', type: 'switch', default: 0 },
  { prop: 'status', label: '启用', type: 'switch', default: 1 },
  { prop: 'remark', label: '备注', type: 'textarea' }
])
</script>