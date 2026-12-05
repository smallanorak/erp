<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="单号 / 客户" clearable style="width: 220px" @keyup.enter="reload" @clear="reload" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="reload">
        <el-option label="草稿" value="DRAFT" />
        <el-option label="已确认" value="CONFIRMED" />
        <el-option label="已完成" value="CLOSED" />
        <el-option label="已作废" value="CANCELLED" />
      </el-select>
      <el-button @click="reload">查询</el-button>
      <div class="spacer"></div>
      <el-button v-if="can('sal:order')" type="primary" @click="openCreate"><el-icon><Plus /></el-icon>新建销售订单</el-button>
    </div>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="docNo" label="单号" width="180" />
        <el-table-column prop="customerName" label="客户" min-width="180" show-overflow-tooltip />
        <el-table-column prop="orderDate" label="下单日期" width="120" />
        <el-table-column prop="warehouseName" label="发货仓库" width="120" />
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
            <el-button v-if="row.status === 'DRAFT' && can('sal:order')" link type="primary" @click="submitOrder(row)">确认</el-button>
            <el-button v-if="row.status === 'DRAFT' && can('sal:order')" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="row.status === 'CONFIRMED' && can('sal:shipment')" link type="success" @click="openShip(row)">出库</el-button>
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

    <el-dialog v-model="editVisible" :title="form.id ? '编辑销售订单' : '新建销售订单'" width="880px" top="6vh">
      <el-form :model="form" label-width="90px">
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="客户" required>
              <el-select v-model="form.customerId" filterable style="width: 100%" @change="loadCredit">
                <el-option v-for="c in customers" :key="c.id" :label="c.name" :value="c.id" />
              </el-select>
              <div v-if="credit && Number(credit.creditLimit) > 0" class="credit-line" :class="{ over: creditOver }">
                授信 {{ money(credit.creditLimit) }} · 已占用 {{ money(credit.outstanding) }} · 本单
                {{ money(formTotal) }}
                <template v-if="creditOver">→ 超出 {{ money(creditExcess) }}，确认时需审批放行</template>
                <template v-else>→ 确认后剩余 {{ money(creditRemain) }}</template>
              </div>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="发货仓库">
              <el-select v-model="form.warehouseId" style="width: 100%">
                <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="下单日期">
              <el-date-picker v-model="form.orderDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="备注">
          <el-input v-model="form.remark" />
        </el-form-item>

        <el-table :data="form.items" border size="small">
          <el-table-column label="物料" min-width="220">
            <template #default="{ row }">
              <el-select v-model="row.materialId" filterable style="width: 100%" @change="(v) => onMaterialChange(row, v)">
                <el-option v-for="m in materials" :key="m.id" :label="`${m.code} ${m.name}`" :value="m.id" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="单位" width="110">
            <template #default="{ row }">
              <el-select v-model="row.unit" size="small" style="width: 100%" @change="(v) => onUnitChange(row, v)">
                <el-option v-for="u in unitOptions(row)" :key="u" :label="u" :value="u" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="数量" width="130">
            <template #default="{ row }">
              <el-input-number v-model="row.qty" :min="0.0001" :precision="4" :controls="false" style="width: 100%" />
            </template>
          </el-table-column>
          <el-table-column label="单价" width="160">
            <template #default="{ row }">
              <el-input-number v-model="row.price" :min="0" :precision="4" :controls="false" style="width: 100%" />
              <div v-if="lastDealText(row)" class="last-deal">
                上次 {{ lastDealText(row) }}
                <el-button link type="primary" size="small" @click="applyLastDeal(row)">套用</el-button>
              </div>
              <div v-if="floorPrice(row)" class="muted floor-hint">
                限价 {{ floorInInputUnit(row) }}
              </div>
              <div v-if="belowFloor(row)" class="floor-warn">
                低于最低价 {{ floorInInputUnit(row) }}
              </div>
            </template>
          </el-table-column>
          <el-table-column label="折合" width="130" align="right">
            <template #default="{ row }">
              <span class="muted">{{ mainQtyText(row) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="金额" width="120" align="right">
            <template #default="{ row }">{{ money((row.qty || 0) * (row.price || 0)) }}</template>
          </el-table-column>
          <el-table-column width="60" align="center">
            <template #default="{ $index }">
              <el-button link type="danger" @click="form.items.splice($index, 1)">删</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-button class="add-row" @click="form.items.push({ materialId: null, qty: 1, price: 0, unit: '', _rate: 1 })">+ 添加明细行</el-button>
        <div class="total-line">合计：<strong>{{ money(formTotal) }}</strong></div>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存草稿</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="shipVisible" title="销售出库" width="760px">
      <div class="muted" style="margin-bottom: 10px">
        订单 {{ shipping?.order?.docNo }} · 客户 {{ shipping?.order?.customerName }}
      </div>
      <el-form label-width="90px">
        <el-form-item label="出库仓库">
          <el-select v-model="shipForm.warehouseId" style="width: 260px">
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <el-table :data="shipForm.items" border size="small">
        <el-table-column prop="materialName" label="物料" min-width="180" />
        <el-table-column prop="unitName" label="单位" width="70" />
        <el-table-column label="订购数量" width="110" align="right">
          <template #default="{ row }">{{ row.orderQty }}</template>
        </el-table-column>
        <el-table-column label="已出库" width="100" align="right">
          <template #default="{ row }">{{ row.shippedQty }}</template>
        </el-table-column>
        <el-table-column label="本次出库" width="140">
          <template #default="{ row }">
            <el-input-number v-model="row.qty" :min="0" :precision="4" :controls="false" style="width: 100%" />
          </template>
        </el-table-column>
        <el-table-column label="批次号" width="170">
          <template #default="{ row }">
            <el-input
              v-model="row.batchNo"
              size="small"
              :placeholder="row.batchManaged ? '该物料必填' : '可选'"
            />
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="shipVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitShip">确认出库</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="销售订单明细" width="720px">
      <el-descriptions :column="2" border size="small" style="margin-bottom: 12px">
        <el-descriptions-item label="单号">{{ detail?.order?.docNo }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ statusText(detail?.order?.status) }}</el-descriptions-item>
        <el-descriptions-item label="客户">{{ detail?.order?.customerName }}</el-descriptions-item>
        <el-descriptions-item label="金额">{{ money(detail?.order?.totalAmount) }}</el-descriptions-item>
      </el-descriptions>
      <el-table :data="detail?.items || []" border size="small">
        <el-table-column prop="materialCode" label="编码" width="110" />
        <el-table-column prop="materialName" label="物料" min-width="160" />
        <el-table-column prop="qty" label="数量" width="100" align="right" />
        <el-table-column label="录入" width="120" align="right">
          <template #default="{ row }">
            {{ row.inputQty ? `${row.inputQty} ${row.inputUnit}` : '—' }}
          </template>
        </el-table-column>
        <el-table-column prop="unitName" label="主单位" width="80" />
        <el-table-column prop="shippedQty" label="已出库" width="100" align="right" />
        <el-table-column prop="price" label="单价" width="100" align="right" />
        <el-table-column prop="amount" label="金额" width="110" align="right" />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { salesApi, customerApi, warehouseApi, materialApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const query = reactive({ page: 1, size: 20, keyword: '', status: '' })

const customers = ref([])
const warehouses = ref([])
const materials = ref([])

const editVisible = ref(false)
const form = reactive({ id: null, customerId: null, warehouseId: null, orderDate: '', remark: '', items: [] })
const formTotal = computed(() =>
  form.items.reduce((sum, item) => sum + Number(item.qty || 0) * Number(item.price || 0), 0)
)

// ---------- 信用额度与最低售价（v1.7）----------
const credit = ref(null)
const creditUsed = computed(() => Number(credit.value?.outstanding || 0) + Number(formTotal.value || 0))
const creditLimit = computed(() => Number(credit.value?.creditLimit || 0))
const creditOver = computed(() => creditLimit.value > 0 && creditUsed.value > creditLimit.value + 0.004)
const creditExcess = computed(() => Math.max(0, creditUsed.value - creditLimit.value))
const creditRemain = computed(() => Math.max(0, creditLimit.value - creditUsed.value))

async function loadCredit() {
  credit.value = null
  if (!form.customerId) return
  try {
    credit.value = await salesApi.customerCredit(form.customerId)
  } catch {
    credit.value = null
  }
  // 换客户等于换了报价基准，明细行上的"上次成交"要跟着刷新
  form.items?.forEach((row) => loadLastDeal(row))
}

/**
 * 最近成交价：优先取这个客户的，没有历史才退回全局最近一次（接口已做兜底，
 * 返回里带客户名，所以界面不会把别家的价误当成这个客户的历史价）。
 */
async function loadLastDeal(row) {
  row._lastDeal = null
  if (!row.materialId) return
  try {
    row._lastDeal = await salesApi.lastDeal(row.materialId, form.customerId || undefined)
  } catch {
    row._lastDeal = null
  }
}

function lastDealText(row) {
  const deal = row._lastDeal
  if (!deal || deal.price == null) return ''
  const rate = Number(row._rate || 1)
  const price = (Number(deal.price) * rate).toFixed(2)
  const unit = deal.unitName ? `/${deal.unitName}` : ''
  return `${price} 元${unit} · ${deal.customerName || '-'} · ${deal.dealDate || ''}`
}

function applyLastDeal(row) {
  const deal = row._lastDeal
  if (!deal || deal.price == null) return
  row.price = Number((Number(deal.price) * Number(row._rate || 1)).toFixed(4))
}

function floorPrice(row) {
  const m = materialOf(row)
  return m && Number(m.minPrice) > 0 ? Number(m.minPrice) : 0
}

function belowFloor(row) {
  const floor = floorPrice(row)
  if (!floor) return false
  const mainPrice = Number(row.price || 0) / Number(row._rate || 1)
  return mainPrice < floor - 1e-9
}

/** 最低价是主单位口径，按副单位录入时要换算回来给人看 */
function floorInInputUnit(row) {
  const floor = floorPrice(row)
  const rate = Number(row._rate || 1)
  const m = materialOf(row)
  return `${(floor * rate).toFixed(4)} / ${m?.unitName || ''}`.trim()
}

const shipVisible = ref(false)
const shipping = ref(null)
const shipForm = reactive({ warehouseId: null, items: [] })

const detailVisible = ref(false)
const detail = ref(null)

function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
function statusText(s) {
  return { DRAFT: '草稿', CONFIRMED: '已确认', CLOSED: '已完成', CANCELLED: '已作废' }[s] || s
}
function statusType(s) {
  return { DRAFT: 'info', CONFIRMED: 'primary', CLOSED: 'success', CANCELLED: 'danger' }[s] || ''
}

async function load() {
  loading.value = true
  try {
    const data = await salesApi.orders({ ...query })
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

// ---------- 多单位 ----------

function materialOf(row) {
  return materials.value.find((m) => m.id === row.materialId)
}

function unitOptions(row) {
  const m = materialOf(row)
  if (!m) return []
  return m.auxUnitName ? [m.unitName, m.auxUnitName] : [m.unitName]
}

function onUnitChange(row, unit) {
  const oldRate = Number(row._rate || 1)
  const m = materialOf(row)
  const newRate = unit && m?.auxUnitName === unit ? Number(m.auxRate || 1) : 1
  if (oldRate > 0 && newRate > 0 && oldRate !== newRate) {
    row.price = Number(((Number(row.price || 0) * newRate) / oldRate).toFixed(4))
  }
  row._rate = newRate
}

function mainQtyText(row) {
  const m = materialOf(row)
  if (!m || !m.auxUnitName || row.unit !== m.auxUnitName) return ''
  return `= ${(Number(row.qty || 0) * Number(m.auxRate || 1)).toFixed(4)} ${m.unitName}`
}

function onMaterialChange(row, materialId) {
  const material = materials.value.find((m) => m.id === materialId)
  if (!material) return
  row.unit = material.unitName
  row._rate = 1
  if (!row.price) {
    row.price = Number(material.salePrice || 0)
  }
  loadLastDeal(row)
}

function openCreate() {
  Object.assign(form, {
    id: null,
    customerId: customers.value[0]?.id || null,
    warehouseId: warehouses.value[0]?.id || null,
    orderDate: new Date().toISOString().slice(0, 10),
    remark: '',
    items: [{ materialId: null, qty: 1, price: 0 }]
  })
  editVisible.value = true
  loadCredit()
}

async function openEdit(row) {
  const data = await salesApi.orderDetail(row.id)
  Object.assign(form, {
    id: data.order.id,
    customerId: data.order.customerId,
    warehouseId: data.order.warehouseId,
    orderDate: data.order.orderDate,
    remark: data.order.remark,
    items: data.items.map((i) => ({
      materialId: i.materialId,
      qty: Number(i.inputQty ?? i.qty),
      unit: i.inputUnit || i.unitName,
      price: Number((Number(i.price) * Number(i.inputRate ?? 1)).toFixed(4)),
      _rate: Number(i.inputRate ?? 1)
    }))
  })
  editVisible.value = true
  loadCredit()
}

async function save() {
  if (!form.customerId) return ElMessage.warning('请选择客户')
  if (!form.items.length || form.items.some((i) => !i.materialId)) {
    return ElMessage.warning('请补全明细行')
  }
  saving.value = true
  try {
    await salesApi.saveOrder({
      ...form,
      items: form.items.map(({ _rate, ...item }) => item)
    })
    ElMessage.success('已保存草稿')
    editVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function submitOrder(row) {
  await salesApi.confirmOrder(row.id)
  ElMessage.success('订单已确认')
  load()
}

async function remove(row) {
  await salesApi.deleteOrder(row.id)
  ElMessage.success('已删除')
  load()
}

async function openDetail(row) {
  detail.value = await salesApi.orderDetail(row.id)
  detailVisible.value = true
}

async function openShip(row) {
  const data = await salesApi.orderDetail(row.id)
  shipping.value = data
  shipForm.warehouseId = data.order.warehouseId || warehouses.value[0]?.id
  shipForm.items = data.items.map((i) => {
    const remain = Number(i.qty) - Number(i.shippedQty || 0)
    return {
      orderItemId: i.id,
      materialId: i.materialId,
      materialName: i.materialName,
      unitName: i.unitName,
      orderQty: Number(i.qty),
      shippedQty: Number(i.shippedQty || 0),
      qty: remain > 0 ? remain : 0,
      price: Number(i.price),
      batchNo: '',
      // 出库比入库更容易漏批次：总库存够、这一批不够的情况后端会拦
      batchManaged: materials.value.find((m) => m.id === i.materialId)?.batchManaged === 1
    }
  })
  shipVisible.value = true
}

async function submitShip() {
  const items = shipForm.items.filter((i) => i.qty > 0)
  if (!items.length) return ElMessage.warning('请填写出库数量')
  const missingBatch = items.find((i) => i.batchManaged && !String(i.batchNo || '').trim())
  if (missingBatch) return ElMessage.warning(`${missingBatch.materialName} 启用了批次管理，请填写批次号`)
  saving.value = true
  try {
    const shipmentId = await salesApi.saveShipment({
      orderId: shipping.value.order.id,
      warehouseId: shipForm.warehouseId,
      items: items.map((i) => ({
        orderItemId: i.orderItemId,
        materialId: i.materialId,
        qty: i.qty,
        price: i.price,
        batchNo: String(i.batchNo || '').trim() || null
      }))
    })
    await salesApi.confirmShipment(shipmentId)
    ElMessage.success('出库成功，库存扣减与应收已同步')
    shipVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  load()
  customers.value = await customerApi.list()
  warehouses.value = await warehouseApi.list()
  materials.value = await materialApi.list()
})
</script>

<style scoped>
.pager {
  margin-top: 14px;
  justify-content: flex-end;
  display: flex;
}
.add-row {
  margin-top: 10px;
  width: 100%;
  border-style: dashed;
}
.total-line {
  margin-top: 12px;
  text-align: right;
}
.credit-line {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: #8a919f;
}
.credit-line.over {
  color: #f56c6c;
}
.floor-warn {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.3;
  color: #f56c6c;
}
.last-deal {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.4;
  color: #9ca3af;
}
.floor-hint {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.3;
}
</style>