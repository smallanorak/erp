<template>
  <MasterDataTable title="仓库" :api="warehouseApi" :columns="columns" :fields="fields" />
</template>

<script setup>
import { warehouseApi } from '../../api'
import MasterDataTable from '../../components/MasterDataTable.vue'

const columns = [
  { prop: 'code', label: '仓库编码', width: 130 },
  { prop: 'name', label: '仓库名称', minWidth: 160 },
  { prop: 'address', label: '地址', minWidth: 220 },
  { prop: 'manager', label: '负责人', width: 110 },
  { prop: 'phone', label: '电话', width: 140 },
  {
    prop: 'status',
    label: '状态',
    width: 90,
    formatter: (row) => (row.status === 1 ? '启用' : '停用')
  }
]

const fields = [
  { prop: 'code', label: '仓库编码', required: true },
  { prop: 'name', label: '仓库名称', required: true },
  { prop: 'address', label: '地址' },
  { prop: 'manager', label: '负责人' },
  { prop: 'phone', label: '电话' },
  { prop: 'status', label: '启用', type: 'switch', default: 1 },
  { prop: 'remark', label: '备注', type: 'textarea' }
]
</script>