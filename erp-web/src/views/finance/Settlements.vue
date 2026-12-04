<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="单号 / 往来单位" clearable style="width: 240px"
        @keyup.enter="reload" @clear="reload" />
      <el-button @click="reload">查询</el-button>
      <div class="spacer"></div>
      <span class="muted">收付款单在「应收应付」中核销生成</span>
    </div>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="docNo" label="单号" width="180" />
        <el-table-column label="类型" width="100">
          <template #default="{ row }">
            <el-tag :type="row.type === 'RECEIPT' ? 'success' : 'warning'" size="small">
              {{ row.type === 'RECEIPT' ? '收款' : '付款' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="partnerName" label="往来单位" min-width="180" show-overflow-tooltip />
        <el-table-column prop="amount" label="金额" width="140" align="right">
          <template #default="{ row }">{{ money(row.amount) }}</template>
        </el-table-column>
        <el-table-column label="结算方式" width="120">
          <template #default="{ row }">
            {{ { BANK: '银行转账', CASH: '现金', OTHER: '其他' }[row.method] || row.method }}
          </template>
        </el-table-column>
        <el-table-column prop="settleDate" label="结算日期" width="120" />
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="110" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="info" @click="openItems(row)">核销明细</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination class="pager" layout="total, prev, pager, next" :total="total"
        :current-page="query.page" :page-size="query.size"
        @current-change="(p) => { query.page = p; load() }" />
    </div>

    <el-dialog v-model="itemsVisible" title="核销明细" width="520px">
      <el-table :data="items" border size="small">
        <el-table-column prop="arApId" label="台账 ID" min-width="180" show-overflow-tooltip />
        <el-table-column prop="amount" label="核销金额" width="130" align="right">
          <template #default="{ row }">{{ money(row.amount) }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { financeApi } from '../../api'

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ page: 1, size: 20, keyword: '' })
const items = ref([])
const itemsVisible = ref(false)

function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

async function load() {
  loading.value = true
  try {
    const data = await financeApi.settlements({ ...query })
    rows.value = data.records
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function reload() {
  query.page = 1
  load()
}

async function openItems(row) {
  items.value = await financeApi.settlementItems(row.id)
  itemsVisible.value = true
}

onMounted(load)
</script>

<style scoped>
.pager {
  margin-top: 14px;
  justify-content: flex-end;
  display: flex;
}
</style>