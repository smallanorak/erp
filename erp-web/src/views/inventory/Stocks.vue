<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="物料编码 / 名称" clearable style="width: 220px"
        @keyup.enter="reload" @clear="reload" />
      <el-select v-model="query.warehouseId" placeholder="全部仓库" clearable style="width: 160px" @change="reload">
        <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
      </el-select>
      <el-checkbox v-model="query.onlyPositive" @change="reload">只看有库存</el-checkbox>
      <el-button @click="reload">查询</el-button>
      <div class="spacer"></div>
      <el-tag type="danger" effect="plain">低库存预警 {{ warnings.length }} 项</el-tag>
    </div>

    <el-alert v-if="warnings.length" type="warning" :closable="false" style="margin-bottom: 12px">
      <template #title>
        <span v-for="(w, i) in warnings.slice(0, 5)" :key="w.materialId" style="margin-right: 14px">
          {{ w.materialName }}（{{ w.warehouseName }}）现存 {{ w.qty }} / 安全 {{ w.safetyStock }}
          <span v-if="i === Math.min(warnings.length, 5) - 1"></span>
        </span>
        <span v-if="warnings.length > 5" class="muted">等 {{ warnings.length }} 项</span>
      </template>
    </el-alert>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="warehouseName" label="仓库" width="110" />
        <el-table-column prop="materialCode" label="物料编码" width="120" />
        <el-table-column prop="materialName" label="物料名称" min-width="170" />
        <el-table-column prop="unitName" label="单位" width="70" />
        <el-table-column prop="qty" label="现存量" width="110" align="right">
          <template #default="{ row }">
            <span :style="{ color: row.warning ? '#e6533c' : 'inherit', fontWeight: row.warning ? 600 : 400 }">
              {{ num(row.qty) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="safetyStock" label="安全库存" width="110" align="right">
          <template #default="{ row }">{{ num(row.safetyStock) }}</template>
        </el-table-column>
        <el-table-column prop="avgCost" label="平均成本" width="110" align="right">
          <template #default="{ row }">{{ money(row.avgCost) }}</template>
        </el-table-column>
        <el-table-column prop="amount" label="库存金额" width="130" align="right">
          <template #default="{ row }">{{ money(row.amount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.warning ? 'danger' : 'success'" size="small">
              {{ row.warning ? '低于安全库存' : '正常' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="lastTxnAt" label="最近变动" width="160" />
      </el-table>

      <el-pagination class="pager" layout="total, prev, pager, next" :total="total"
        :current-page="query.page" :page-size="query.size"
        @current-change="(p) => { query.page = p; load() }" />
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { inventoryApi, warehouseApi } from '../../api'

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const warnings = ref([])
const warehouses = ref([])
const query = reactive({ page: 1, size: 20, keyword: '', warehouseId: null, onlyPositive: true })

function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
function num(v) {
  return Number(v || 0).toLocaleString('zh-CN', { maximumFractionDigits: 4 })
}

async function load() {
  loading.value = true
  try {
    const data = await inventoryApi.stocks({ ...query })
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

onMounted(async () => {
  warehouses.value = await warehouseApi.list()
  warnings.value = await inventoryApi.warning()
  load()
})
</script>

<style scoped>
.pager {
  margin-top: 14px;
  justify-content: flex-end;
  display: flex;
}
</style>