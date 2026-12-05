<template>
  <MasterDataTable title="客户" :api="customerApi" :columns="columns" :fields="fields" />
</template>

<script setup>
import { customerApi } from '../../api'
import MasterDataTable from '../../components/MasterDataTable.vue'

const columns = [
  { prop: 'code', label: '客户编码', width: 130 },
  { prop: 'name', label: '客户名称', minWidth: 200 },
  { prop: 'contact', label: '联系人', width: 110 },
  { prop: 'phone', label: '电话', width: 140 },
  { prop: 'creditLimit', label: '信用额度', width: 130, align: 'right' },
  { prop: 'address', label: '地址', minWidth: 200 },
  {
    prop: 'status',
    label: '状态',
    width: 90,
    formatter: (row) => (row.status === 1 ? '启用' : '停用')
  }
]

const fields = [
  { prop: 'code', label: '客户编码', required: true },
  { prop: 'name', label: '客户名称', required: true },
  { prop: 'contact', label: '联系人' },
  { prop: 'phone', label: '电话' },
  { prop: 'address', label: '地址' },
  { prop: 'creditLimit', label: '信用额度', type: 'number' },
  { prop: 'status', label: '启用', type: 'switch', default: 1 },
  { prop: 'remark', label: '备注', type: 'textarea' }
]
</script>