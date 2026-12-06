<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="单号 / 物料 / 批次号" clearable style="width: 220px"
        @keyup.enter="reload" @clear="reload" />
      <el-select v-model="query.bizType" placeholder="全部业务类型" clearable style="width: 170px" @change="reload">
        <el-option label="采购入库" value="PUR_RECEIPT" />
        <el-option label="销售出库" value="SAL_SHIPMENT" />
      </el-select>
      <el-button @click="reload">查询</el-button>
      <div class="spacer"></div>
      <span class="muted">流水只追加不修改，是库存账的原始凭证</span>
    </div>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="createdAt" label="时间" width="165">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="docNo" label="来源单号" width="180" />
        <el-table-column label="业务类型" width="110">
          <template #default="{ row }">
            <el-tag :type="row.direction === 1 ? 'success' : 'warning'" size="small">
              {{ bizText(row.bizType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="warehouseName" label="仓库" width="110" />
        <el-table-column prop="materialCode" label="物料编码" width="120" />
        <el-table-column prop="materialName" label="物料" min-width="150" />
        <el-table-column prop="batchNo" label="批次号" width="150">
          <template #default="{ row }">
            <span :class="{ muted: !row.batchNo }">{{ row.batchNo || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="变动数量" width="120" align="right">
          <template #default="{ row }">
            <span :style="{ color: row.direction === 1 ? '#2f9e63' : '#e69138' }">
              {{ row.direction === 1 ? '+' : '-' }}{{ num(row.qty) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="结存" width="120" align="right">
          <template #default="{ row }">{{ num(row.beforeQty) }} → {{ num(row.afterQty) }}</template>
        </el-table-column>
        <el-table-column prop="unitCost" label="单位成本" width="110" align="right">
          <template #default="{ row }">{{ money(row.unitCost) }}</template>
        </el-table-column>
        <el-table-column prop="amount" label="金额" width="120" align="right">
          <template #default="{ row }">{{ money(row.amount) }}</template>
        </el-table-column>
      </el-table>

      <el-pagination class="pager" layout="total, sizes, prev, pager, next" :total="total"
        :current-page="query.page" :page-size="query.size" :page-sizes="[20, 50, 100]"
        @size-change="(s) => { query.size = s; query.page = 1; load() }"
        @current-change="(p) => { query.page = p; load() }" />
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { inventoryApi } from '../../api'
import { formatTime } from '../../utils/format'

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ page: 1, size: 20, keyword: '', bizType: '' })

function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
function num(v) {
  return Number(v || 0).toLocaleString('zh-CN', { maximumFractionDigits: 4 })
}
function bizText(type) {
  return {
    PUR_RECEIPT: '采购入库',
    PUR_RECEIPT_REVERSE: '采购入库红冲',
    SAL_SHIPMENT: '销售出库',
    SAL_SHIPMENT_REVERSE: '销售出库红冲',
    STOCK_TRANSFER_IN: '调拨入库',
    STOCK_TRANSFER_OUT: '调拨出库',
    STOCK_ADJUST_IN: '盘盈入库',
    STOCK_ADJUST_IN_REVERSE: '盘盈红冲',
    STOCK_ADJUST_OUT: '盘亏出库',
    STOCK_ADJUST_OUT_REVERSE: '盘亏红冲',
    STOCK_INIT: '期初建账'
  }[type] || type
}

async function load() {
  loading.value = true
  try {
    const data = await inventoryApi.txns({ ...query })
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

onMounted(load)
</script>

<style scoped>
.pager {
  margin-top: 14px;
  justify-content: flex-end;
  display: flex;
}
</style>