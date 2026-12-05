<template>
  <div class="m-page">
    <header class="m-head">
      <div>
        <div class="m-title">LiteERP 移动查询</div>
        <div class="m-sub">扫码枪 / 手机键盘输入编码即可查库存</div>
      </div>
      <el-button size="small" @click="$router.push('/dashboard')">返回后台</el-button>
    </header>

    <div class="m-search">
      <el-input v-model="keyword" size="large" placeholder="物料编码 / 名称 / 条码" clearable
        @keyup.enter="search" />
      <el-button type="primary" size="large" :loading="loading" @click="search">查询</el-button>
    </div>

    <div v-if="rows.length" class="m-list">
      <div v-for="row in rows" :key="row.warehouseId + '-' + row.materialId" class="m-card">
        <div class="m-card-head">
          <span class="m-name">{{ row.materialName }}</span>
          <span class="m-qty">{{ num(row.qty) }} {{ row.unitName }}</span>
        </div>
        <div class="m-meta">
          <span>{{ row.materialCode }}</span>
          <span>{{ row.warehouseName }}</span>
        </div>
        <div class="m-meta">
          <span>均价 {{ money(row.avgCost) }}</span>
          <span>金额 {{ money(row.amount) }}</span>
        </div>
      </div>
    </div>
    <el-empty v-else-if="searched && !loading" description="没有查到库存" />

    <div class="m-section">
      <div class="m-section-title">
        临期预警
        <el-tag v-if="expiring.length" size="small" type="warning">{{ expiring.length }}</el-tag>
      </div>
      <div v-for="b in expiring.slice(0, 10)" :key="b.batchNo" class="m-card">
        <div class="m-card-head">
          <span class="m-name">{{ b.materialName }}</span>
          <span :class="b.shelfDays < 0 ? 'm-danger' : 'm-warn'">
            {{ b.shelfDays < 0 ? '已过期' : `剩 ${b.shelfDays} 天` }}
          </span>
        </div>
        <div class="m-meta">
          <span>批次 {{ b.batchNo }}</span>
          <span>{{ b.warehouseName }}</span>
        </div>
      </div>
      <el-empty v-if="!expiring.length" description="30 天内没有临期批次" :image-size="60" />
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { inventoryApi, batchApi } from '../../api'

const keyword = ref('')
const rows = ref([])
const expiring = ref([])
const loading = ref(false)
const searched = ref(false)

function num(v) {
  return Number(v || 0).toLocaleString('zh-CN', { maximumFractionDigits: 4 })
}
function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

async function search() {
  if (!keyword.value.trim()) return
  loading.value = true
  try {
    const data = await inventoryApi.stocks({ page: 1, size: 30, keyword: keyword.value.trim() })
    rows.value = data.records || []
    searched.value = true
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  expiring.value = (await batchApi.expiring(30)) || []
})
</script>

<style scoped>
.m-page {
  max-width: 560px;
  margin: 0 auto;
  padding: 16px 14px 40px;
  background: #f4f6fa;
  min-height: 100vh;
}
.m-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}
.m-title {
  font-size: 18px;
  font-weight: 600;
}
.m-sub {
  font-size: 12px;
  color: #8a94a6;
  margin-top: 2px;
}
.m-search {
  display: flex;
  gap: 8px;
}
.m-list,
.m-section {
  margin-top: 16px;
}
.m-section-title {
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 8px;
  display: flex;
  align-items: center;
  gap: 6px;
}
.m-card {
  background: #fff;
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 10px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}
.m-card-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}
.m-name {
  font-weight: 600;
}
.m-qty {
  font-size: 18px;
  font-weight: 700;
  color: #2f6df6;
}
.m-meta {
  display: flex;
  justify-content: space-between;
  color: #8a94a6;
  font-size: 12px;
  margin-top: 4px;
}
.m-warn {
  color: #e6a23c;
  font-weight: 600;
}
.m-danger {
  color: #f56c6c;
  font-weight: 600;
}
</style>