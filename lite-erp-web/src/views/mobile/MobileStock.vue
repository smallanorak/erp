<template>
  <div class="m-page">
    <header class="m-head">
      <div>
        <div class="m-title">LiteERP 移动作业</div>
        <div class="m-sub">现场查库存、确认收货与发货</div>
      </div>
      <el-button size="small" @click="$router.push('/dashboard')">返回后台</el-button>
    </header>

    <div class="m-tabs">
      <button
        v-for="t in tabs"
        :key="t.key"
        class="m-tab"
        :class="{ active: tab === t.key }"
        type="button"
        @click="switchTab(t.key)"
      >
        {{ t.label }}
      </button>
    </div>

    <template v-if="tab === 'stock'">
      <div class="m-search">
        <el-input
          v-model="keyword"
          size="large"
          placeholder="物料编码 / 名称 / 条码"
          clearable
          @keyup.enter="search"
        />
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
    </template>

    <template v-else>
      <div class="m-search">
        <el-input
          v-model="docKeyword"
          size="large"
          :placeholder="tab === 'receive' ? '扫入库单号，或输入供应商' : '扫出库单号，或输入客户'"
          clearable
          @keyup.enter="loadDocs"
        />
        <el-button type="primary" size="large" :loading="docLoading" @click="loadDocs">查询</el-button>
      </div>

      <p class="m-hint">
        只列草稿单。确认后库存与往来账同时过账，确认前请核对实物。
      </p>

      <div v-for="doc in docs" :key="doc.id" class="m-card">
        <div class="m-card-head">
          <span class="m-name">{{ doc.docNo }}</span>
          <span class="m-amount">{{ money(doc.totalAmount) }} 元</span>
        </div>
        <div class="m-meta">
          <span>{{ tab === 'receive' ? doc.supplierName : doc.customerName }}</span>
          <span>{{ tab === 'receive' ? doc.receiptDate : doc.shipmentDate }}</span>
        </div>

        <div class="m-actions">
          <el-button size="small" text type="primary" @click="toggleDetail(doc)">
            {{ expandedId === doc.id ? '收起明细' : '查看明细' }}
          </el-button>
          <el-button
            size="small"
            type="primary"
            :disabled="!canConfirm"
            :loading="confirmingId === doc.id"
            @click="confirmDoc(doc)"
          >
            {{ tab === 'receive' ? '确认收货' : '确认发货' }}
          </el-button>
        </div>

        <div v-if="expandedId === doc.id" class="m-items">
          <div v-for="(item, idx) in items" :key="idx" class="m-item">
            <span class="m-item-name">{{ item.materialName }}</span>
            <span class="m-item-qty">{{ num(item.qty) }} {{ item.unitName }}</span>
          </div>
          <div v-if="!items.length" class="m-meta">没有明细行</div>
        </div>
      </div>

      <el-empty
        v-if="docSearched && !docLoading && !docs.length"
        :description="tab === 'receive' ? '没有待收货的草稿单' : '没有待发货的草稿单'"
      />
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { inventoryApi, batchApi, purchaseApi, salesApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)

const tabs = [
  { key: 'stock', label: '库存' },
  { key: 'receive', label: '收货' },
  { key: 'ship', label: '发货' }
]
const tab = ref('stock')

const keyword = ref('')
const rows = ref([])
const expiring = ref([])
const loading = ref(false)
const searched = ref(false)

const docKeyword = ref('')
const docs = ref([])
const docLoading = ref(false)
const docSearched = ref(false)
const expandedId = ref(null)
const items = ref([])
const confirmingId = ref(null)

const canConfirm = computed(() =>
  tab.value === 'receive' ? can('pur:receipt') : can('sal:shipment')
)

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

function switchTab(key) {
  tab.value = key
  expandedId.value = null
  items.value = []
  docs.value = []
  docSearched.value = false
  if (key !== 'stock' && !docKeyword.value) {
    loadDocs()
  }
}

async function loadDocs() {
  if (tab.value === 'stock') return
  docLoading.value = true
  try {
    const params = { page: 1, size: 10, status: 'DRAFT' }
    if (docKeyword.value.trim()) {
      params.keyword = docKeyword.value.trim()
    }
    const data = tab.value === 'receive'
      ? await purchaseApi.receipts(params)
      : await salesApi.shipments(params)
    docs.value = data.records || []
    docSearched.value = true
  } finally {
    docLoading.value = false
  }
}

async function toggleDetail(doc) {
  if (expandedId.value === doc.id) {
    expandedId.value = null
    items.value = []
    return
  }
  expandedId.value = doc.id
  items.value = []
  const detail = tab.value === 'receive'
    ? await purchaseApi.receiptDetail(doc.id)
    : await salesApi.shipmentDetail(doc.id)
  items.value = (detail.items || []).filter((it) => it.materialName)
}

async function confirmDoc(doc) {
  const label = tab.value === 'receive' ? '确认收货' : '确认发货'
  try {
    await ElMessageBox.confirm(
      `${label} ${doc.docNo}？确认后库存与往来账会一起过账，不能直接改回。`,
      label,
      { confirmButtonText: label, cancelButtonText: '取消', type: 'warning' }
    )
  } catch (e) {
    return
  }
  confirmingId.value = doc.id
  try {
    if (tab.value === 'receive') {
      await purchaseApi.confirmReceipt(doc.id)
    } else {
      await salesApi.confirmShipment(doc.id)
    }
    ElMessage.success(`${label}成功`)
    expandedId.value = null
    items.value = []
    await loadDocs()
  } finally {
    confirmingId.value = null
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
.m-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}
.m-tab {
  flex: 1;
  padding: 9px 0;
  border: 0;
  border-radius: 8px;
  background: #fff;
  color: #4b5563;
  font-size: 14px;
  cursor: pointer;
}
.m-tab.active {
  background: #2f6df6;
  color: #fff;
  font-weight: 600;
}
.m-search {
  display: flex;
  gap: 8px;
}
.m-hint {
  margin: 10px 2px 12px;
  font-size: 12px;
  color: #8a94a6;
  line-height: 1.6;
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
.m-amount {
  font-weight: 700;
  color: #111827;
}
.m-meta {
  display: flex;
  justify-content: space-between;
  color: #8a94a6;
  font-size: 12px;
  margin-top: 4px;
}
.m-actions {
  display: flex;
  justify-content: flex-end;
  gap: 4px;
  margin-top: 8px;
  border-top: 1px dashed #eef1f6;
  padding-top: 6px;
}
.m-items {
  margin-top: 6px;
}
.m-item {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  padding: 4px 0;
  border-bottom: 1px dashed #f1f3f7;
}
.m-item-qty {
  color: #2f6df6;
  font-weight: 600;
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