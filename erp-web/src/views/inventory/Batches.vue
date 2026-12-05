<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="批次号 / 物料编码 / 名称" clearable style="width: 240px"
        @keyup.enter="load" @clear="load" />
      <el-select v-model="query.warehouseId" placeholder="全部仓库" clearable style="width: 160px" @change="load">
        <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
      </el-select>
      <el-button @click="load">查询</el-button>
      <div class="spacer"></div>
      <el-tag v-if="expiring.length" type="danger" effect="plain" style="margin-right: 8px">
        临期/过期 {{ expiring.length }} 个批次
      </el-tag>
      <el-button @click="exportExcel">导出 Excel</el-button>
    </div>

    <el-alert v-if="expiring.length" type="warning" :closable="false" style="margin-bottom: 12px">
      <template #title>
        <span v-for="(b, i) in expiring.slice(0, 4)" :key="b.batchNo + b.warehouseId" style="margin-right: 16px">
          {{ b.materialName }} / {{ b.batchNo }}：{{ b.shelfDays < 0 ? '已过期' : `剩余 ${b.shelfDays} 天` }}
          <span v-if="i === Math.min(expiring.length, 4) - 1"></span>
        </span>
        <span v-if="expiring.length > 4" class="muted">等 {{ expiring.length }} 个</span>
      </template>
    </el-alert>

    <el-alert type="info" :closable="false" style="margin-bottom: 12px">
      <template #title>
        批次余量由出入库流水实时汇总，没有单独的批次余额表 —— 所以批次账和库存账不存在对不上的可能。
        效期由物料档案的「保质期天数」在入库时自动推算，也可在入库时直接指定生产日期。
      </template>
    </el-alert>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="batchNo" label="批次号" width="180">
          <template #default="{ row }">
            <span class="batch-no">{{ row.batchNo }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="warehouseName" label="仓库" width="110" />
        <el-table-column prop="materialCode" label="物料编码" width="120" />
        <el-table-column prop="materialName" label="物料名称" min-width="160" />
        <el-table-column prop="unitName" label="单位" width="70" />
        <el-table-column prop="qty" label="批次余量" width="110" align="right">
          <template #default="{ row }">
            <b>{{ num(row.qty) }}</b>
          </template>
        </el-table-column>
        <el-table-column prop="productionDate" label="生产日期" width="120" />
        <el-table-column prop="expiryDate" label="到期日" width="120" />
        <el-table-column label="剩余天数" width="120" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.shelfDays === null || row.shelfDays === undefined" size="small" type="info">未设效期</el-tag>
            <el-tag v-else-if="row.shelfDays < 0" size="small" type="danger">已过期 {{ -row.shelfDays }} 天</el-tag>
            <el-tag v-else-if="row.shelfDays <= 30" size="small" type="warning">{{ row.shelfDays }} 天</el-tag>
            <span v-else>{{ row.shelfDays }} 天</span>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="还没有任何批次余量。物料档案里开启「批次管理」后，入库时填批次号即可。" />
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { inventoryApi, warehouseApi, exportApi, batchApi } from '../../api'

const rows = ref([])
const expiring = ref([])
const loading = ref(false)
const warehouses = ref([])
const query = reactive({ keyword: '', warehouseId: null })

function num(v) {
  return Number(v || 0).toLocaleString('zh-CN', { maximumFractionDigits: 4 })
}

async function load() {
  loading.value = true
  try {
    rows.value = await inventoryApi.batches({
      keyword: query.keyword || undefined,
      warehouseId: query.warehouseId || undefined
    })
    expiring.value = (await batchApi.expiring(30)) || []
  } finally {
    loading.value = false
  }
}

async function exportExcel() {
  await exportApi.batches({
    keyword: query.keyword || undefined,
    warehouseId: query.warehouseId || undefined
  })
  ElMessage.success('已开始下载')
}

onMounted(async () => {
  warehouses.value = await warehouseApi.list()
  load()
})
</script>

<style scoped>
.batch-no {
  font-family: Consolas, Monaco, monospace;
}
</style>