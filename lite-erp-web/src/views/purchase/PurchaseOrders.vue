<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="单号 / 供应商" clearable style="width: 220px" @keyup.enter="reload" @clear="reload" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="reload">
        <el-option label="草稿" value="DRAFT" />
        <el-option label="审批中" value="PENDING" />
        <el-option label="已确认" value="CONFIRMED" />
        <el-option label="已完成" value="CLOSED" />
        <el-option label="已作废" value="CANCELLED" />
      </el-select>
      <el-button @click="reload">查询</el-button>
      <div class="spacer"></div>
      <el-button v-if="can('pur:order')" type="primary" @click="openCreate"><el-icon><Plus /></el-icon>新建采购订单</el-button>
    </div>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="docNo" label="单号" width="180" />
        <el-table-column prop="supplierName" label="供应商" min-width="180" show-overflow-tooltip />
        <el-table-column prop="orderDate" label="下单日期" width="120" />
        <el-table-column prop="warehouseName" label="收货仓库" width="120" />
        <el-table-column prop="totalAmount" label="订单金额" width="130" align="right">
          <template #default="{ row }">{{ money(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'DRAFT' && can('pur:order')" link type="primary" @click="submitOrder(row)">提交审批</el-button>
            <el-button v-if="row.status === 'DRAFT' && can('pur:order')" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="row.status === 'CONFIRMED' && can('pur:receipt')" link type="success" @click="openReceive(row)">入库</el-button>
            <el-button link type="info" @click="openDetail(row)">明细</el-button>
            <el-popconfirm v-if="row.status === 'DRAFT'" title="确认删除草稿订单？" @confirm="remove(row)">
              <template #reference><el-button link type="danger">删除</el-button></template>
            </el-popconfirm>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination class="pager" layout="total, prev, pager, next" :total="total"
        :current-page="query.page" :page-size="query.size"
        @current-change="(p) => { query.page = p; load() }" />
    </div>

    <PurchaseOrderDialog
      v-model="editVisible"
      :order-id="editingId"
      :suppliers="suppliers"
      :warehouses="warehouses"
      :materials="materials"
      @saved="load"
    />
    <ReceiptDialog
      v-model="receiveVisible"
      :order="receiving"
      :warehouses="warehouses"
      :materials="materials"
      @received="load"
    />
    <PurchaseOrderDetailDialog v-model="detailVisible" :detail="detail" />
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { useRoute } from 'vue-router'
import { purchaseApi, supplierApi, warehouseApi, materialApi } from '../../api'
import { useUserStore } from '../../stores/user'
import PurchaseOrderDialog from './components/PurchaseOrderDialog.vue'
import ReceiptDialog from './components/ReceiptDialog.vue'
import PurchaseOrderDetailDialog from './components/PurchaseOrderDetailDialog.vue'

const route = useRoute()
const userStore = useUserStore()
const can = (code) => userStore.can(code)

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ page: 1, size: 20, keyword: '', status: '' })

const suppliers = ref([])
const warehouses = ref([])
const materials = ref([])

const editVisible = ref(false)
const editingId = ref(null)

const receiveVisible = ref(false)
const receiving = ref(null)

const detailVisible = ref(false)
const detail = ref(null)

function money(value) {
  return Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function statusText(status) {
  return { DRAFT: '草稿', PENDING: '审批中', CONFIRMED: '已确认', CLOSED: '已完成', CANCELLED: '已作废' }[status] || status
}

function statusType(status) {
  return { DRAFT: 'info', PENDING: 'warning', CONFIRMED: 'primary', CLOSED: 'success', CANCELLED: 'danger' }[status] || ''
}

async function load() {
  loading.value = true
  try {
    const data = await purchaseApi.orders({ ...query })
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

function openCreate() {
  editingId.value = null
  editVisible.value = true
}

function openEdit(row) {
  editingId.value = row.id
  editVisible.value = true
}

async function submitOrder(row) {
  // 流程启用且金额达标时返回 { instant:false, instanceId }，否则直接确认
  const res = await purchaseApi.confirmOrder(row.id)
  ElMessage.success(res?.message || (res?.instanceId ? '已提交审批' : '订单已确认'))
  load()
}

async function remove(row) {
  await purchaseApi.deleteOrder(row.id)
  ElMessage.success('已删除')
  load()
}

async function openDetail(row) {
  detail.value = await purchaseApi.orderDetail(row.id)
  detailVisible.value = true
}

async function openReceive(row) {
  receiving.value = await purchaseApi.orderDetail(row.id)
  receiveVisible.value = true
}

onMounted(async () => {
  load()
  suppliers.value = await supplierApi.list()
  warehouses.value = await warehouseApi.list()
  materials.value = await materialApi.list()
  await openFromQuery()
})

/** 从审批中心带 ?id= 跳过来时，直接开明细，省掉再按单号搜一遍 */
async function openFromQuery() {
  const id = Number(route.query.id)
  if (!id) return
  try {
    await openDetail({ id })
  } catch (e) {
    ElMessage.warning('未找到该单据，可能已删除或没有查看权限')
  }
}
</script>

<style scoped>
.pager {
  margin-top: 14px;
  justify-content: flex-end;
  display: flex;
}
</style>