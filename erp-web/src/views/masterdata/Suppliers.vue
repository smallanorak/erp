<template>
  <MasterDataTable title="供应商" :api="supplierApi" :columns="columns" :fields="fields" />
</template>

<script setup>
import { supplierApi } from '../../api'
import MasterDataTable from '../../components/MasterDataTable.vue'

const columns = [
  { prop: 'code', label: '供应商编码', width: 130 },
  { prop: 'name', label: '供应商名称', minWidth: 200 },
  { prop: 'contact', label: '联系人', width: 110 },
  { prop: 'phone', label: '电话', width: 140 },
  { prop: 'bankName', label: '开户行', minWidth: 160 },
  { prop: 'bankAccount', label: '银行账号', minWidth: 170 },
  {
    prop: 'status',
    label: '状态',
    width: 90,
    formatter: (row) => (row.status === 1 ? '启用' : '停用')
  }
]

const fields = [
  { prop: 'code', label: '供应商编码', required: true },
  { prop: 'name', label: '供应商名称', required: true },
  { prop: 'contact', label: '联系人' },
  { prop: 'phone', label: '电话' },
  { prop: 'address', label: '地址' },
  { prop: 'bankName', label: '开户行' },
  { prop: 'bankAccount', label: '银行账号' },
  { prop: 'status', label: '启用', type: 'switch', default: 1 },
  { prop: 'remark', label: '备注', type: 'textarea' }
]
</script>