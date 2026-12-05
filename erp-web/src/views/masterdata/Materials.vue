<template>
  <MasterDataTable title="物料" :api="materialApi" :columns="columns" :fields="fields" />
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { materialApi, unitApi } from '../../api'
import MasterDataTable from '../../components/MasterDataTable.vue'

const units = ref([])

onMounted(async () => {
  units.value = await unitApi.list()
})

const columns = [
  { prop: 'code', label: '物料编码', width: 130 },
  { prop: 'name', label: '物料名称', minWidth: 160 },
  { prop: 'spec', label: '规格型号', minWidth: 150 },
  { prop: 'category', label: '分类', width: 100 },
  { prop: 'unitName', label: '单位', width: 70 },
  { prop: 'purchasePrice', label: '参考进价', width: 110, align: 'right' },
  { prop: 'salePrice', label: '参考售价', width: 110, align: 'right' },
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
  { prop: 'barcode', label: '条码' },
  { prop: 'purchasePrice', label: '参考进价', type: 'number' },
  { prop: 'salePrice', label: '参考售价', type: 'number' },
  { prop: 'safetyStock', label: '安全库存', type: 'number', precision: 4 },
  { prop: 'batchManaged', label: '批次管理', type: 'switch', default: 0 },
  { prop: 'status', label: '启用', type: 'switch', default: 1 },
  { prop: 'remark', label: '备注', type: 'textarea' }
])
</script>