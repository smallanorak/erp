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
      <el-tag type="info" effect="plain">共 {{ rows.length }} 个批次有余量</el-tag>
    </div>

    <el-alert type="info" :closable="false" style="margin-bottom: 12px">
      <template #title>
        批次余量由出入库流水实时汇总，没有单独的批次余额表 —— 所以批次账和库存账不存在对不上的可能。
        已清零的批次不在这里显示，要查某个批次去了哪几张单，去「出入库流水」按批次号筛。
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
        <el-table-column prop="materialName" label="物料名称" min-width="170" />
        <el-table-column prop="unitName" label="单位" width="70" />
        <el-table-column prop="qty" label="批次余量" width="120" align="right">
          <template #default="{ row }">
            <b>{{ num(row.qty) }}</b>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && !rows.length" description="还没有任何批次余量。物料档案里开启「批次管理」后，入库时填批次号即可。" />
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { inventoryApi, warehouseApi } from '../../api'

const rows = ref([])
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
  } finally {
    loading.value = false
  }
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