<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="单号 / 供应商" clearable style="width: 220px" @keyup.enter="reload" @clear="reload" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="reload">
        <el-option label="草稿" value="DRAFT" />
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
            <el-button v-if="row.status === 'DRAFT' && can('pur:order')" link type="primary" @click="submitOrder(row)">确认</el-button>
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

    <!-- 订单编辑 -->
    <el-dialog v-model="editVisible" :title="form.id ? '编辑采购订单' : '新建采购订单'" width="880px" top="6vh">
      <el-form :model="form" label-width="90px">
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="供应商" required>
              <el-select v-model="form.supplierId" filterable style="width: 100%">
                <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="收货仓库">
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
          <el-table-column label="单价" width="130">
            <template #default="{ row }">
              <el-input-number v-model="row.price" :min="0" :precision="4" :controls="false" style="width: 100%" />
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
        <el-button class="add-row" @click="addItem">+ 添加明细行</el-button>

        <div class="total-line">
          合计：<strong>{{ money(formTotal) }}</strong>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存草稿</el-button>
      </template>
    </el-dialog>

    <!-- 入库 -->
    <el-dialog v-model="receiveVisible" title="采购入库" width="760px">
      <div class="muted" style="margin-bottom: 10px">
        订单 {{ receiving?.order?.docNo }} · 供应商 {{ receiving?.order?.supplierName }}
      </div>
      <el-form label-width="90px">
        <el-form-item label="入库仓库">
          <el-select v-model="receiveForm.warehouseId" style="width: 260px">
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <el-table :data="receiveForm.items" border size="small">
        <el-table-column prop="materialName" label="物料" min-width="180" />
        <el-table-column prop="unitName" label="单位" width="70" />
        <el-table-column label="订购数量" width="110" align="right">
          <template #default="{ row }">{{ row.orderQty }}</template>
        </el-table-column>
        <el-table-column label="已入库" width="100" align="right">
          <template #default="{ row }">{{ row.receivedQty }}</template>
        </el-table-column>
        <el-table-column label="本次入库" width="140">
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
        <el-button @click="receiveVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitReceive">确认入库</el-button>
      </template>
    </el-dialog>

    <!-- 明细 -->
    <el-dialog v-model="detailVisible" title="采购订单明细" width="720px">
      <el-descriptions :column="2" border size="small" style="margin-bottom: 12px">
        <el-descriptions-item label="单号">{{ detail?.order?.docNo }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ statusText(detail?.order?.status) }}</el-descriptions-item>
        <el-descriptions-item label="供应商">{{ detail?.order?.supplierName }}</el-descriptions-item>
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
        <el-table-column prop="receivedQty" label="已入库" width="100" align="right" />
        <el-table-column prop="price" label="单价" width="100" align="right" />
        <el-table-column prop="amount" label="金额" width="110" align="right" />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { purchaseApi, supplierApi, warehouseApi, materialApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const query = reactive({ page: 1, size: 20, keyword: '', status: '' })

const suppliers = ref([])
const warehouses = ref([])
const materials = ref([])

const editVisible = ref(false)
const form = reactive({ id: null, supplierId: null, warehouseId: null, orderDate: '', remark: '', items: [] })
const formTotal = computed(() =>
  form.items.reduce((sum, item) => sum + Number(item.qty || 0) * Number(item.price || 0), 0)
)

const receiveVisible = ref(false)
const receiving = ref(null)
const receiveForm = reactive({ warehouseId: null, items: [] })

const detailVisible = ref(false)
const detail = ref(null)

function money(value) {
  return Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function statusText(status) {
  return { DRAFT: '草稿', CONFIRMED: '已确认', CLOSED: '已完成', CANCELLED: '已作废' }[status] || status
}

function statusType(status) {
  return { DRAFT: 'info', CONFIRMED: 'primary', CLOSED: 'success', CANCELLED: 'danger' }[status] || ''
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

// ---------- 多单位 ----------

function materialOf(row) {
  return materials.value.find((m) => m.id === row.materialId)
}

/** 该行可选的录入单位：物料配了副单位才出现第二项 */
function unitOptions(row) {
  const m = materialOf(row)
  if (!m) return []
  return m.auxUnitName ? [m.unitName, m.auxUnitName] : [m.unitName]
}

/** 当前录入单位换算成主单位的倍数 */
function rateOf(row) {
  const m = materialOf(row)
  if (!m || !m.auxUnitName || row.unit !== m.auxUnitName) return 1
  return Number(m.auxRate || 1)
}

/** 切单位时把单价按比例换过去，避免"2 吨 × 3000 元/公斤"这种手滑 */
function onUnitChange(row, unit) {
  const oldRate = Number(row._rate || 1)
  const newRate = unit && materialOf(row)?.auxUnitName === unit
    ? Number(materialOf(row).auxRate || 1)
    : 1
  if (oldRate > 0 && newRate > 0 && oldRate !== newRate) {
    row.price = Number(((Number(row.price || 0) * newRate) / oldRate).toFixed(4))
  }
  row._rate = newRate
}

/** 副单位录入时提示折合主单位数量，落库口径是主单位 */
function mainQtyText(row) {
  const m = materialOf(row)
  if (!m || !m.auxUnitName || row.unit !== m.auxUnitName) return ''
  return `= ${(Number(row.qty || 0) * Number(m.auxRate || 1)).toFixed(4)} ${m.unitName}`
}

function addItem() {
  form.items.push({ materialId: null, qty: 1, price: 0, unit: '', _rate: 1 })
}

function onMaterialChange(row, materialId) {
  const material = materials.value.find((m) => m.id === materialId)
  if (!material) return
  row.unit = material.unitName
  row._rate = 1
  if (!row.price) {
    row.price = Number(material.purchasePrice || 0)
  }
}

function openCreate() {
  Object.assign(form, {
    id: null,
    supplierId: suppliers.value[0]?.id || null,
    warehouseId: warehouses.value[0]?.id || null,
    orderDate: new Date().toISOString().slice(0, 10),
    remark: '',
    items: [{ materialId: null, qty: 1, price: 0 }]
  })
  editVisible.value = true
}

async function openEdit(row) {
  const data = await purchaseApi.orderDetail(row.id)
  Object.assign(form, {
    id: data.order.id,
    supplierId: data.order.supplierId,
    warehouseId: data.order.warehouseId,
    orderDate: data.order.orderDate,
    remark: data.order.remark,
    items: data.items.map((i) => ({
      materialId: i.materialId,
      qty: Number(i.inputQty ?? i.qty),
      unit: i.inputUnit || i.unitName,
      // 主单位单价 × 换算率 = 用户当初填的副单位单价
      price: Number((Number(i.price) * Number(i.inputRate ?? 1)).toFixed(4)),
      _rate: Number(i.inputRate ?? 1)
    }))
  })
  editVisible.value = true
}

async function save() {
  if (!form.supplierId) return ElMessage.warning('请选择供应商')
  if (!form.items.length || form.items.some((i) => !i.materialId)) {
    return ElMessage.warning('请补全明细行')
  }
  saving.value = true
  try {
    await purchaseApi.saveOrder({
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
  await purchaseApi.confirmOrder(row.id)
  ElMessage.success('订单已确认')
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
  const data = await purchaseApi.orderDetail(row.id)
  receiving.value = data
  receiveForm.warehouseId = data.order.warehouseId || warehouses.value[0]?.id
  receiveForm.items = data.items.map((i) => {
    const remain = Number(i.qty) - Number(i.receivedQty || 0)
    return {
      orderItemId: i.id,
      materialId: i.materialId,
      materialName: i.materialName,
      unitName: i.unitName,
      orderQty: Number(i.qty),
      receivedQty: Number(i.receivedQty || 0),
      qty: remain > 0 ? remain : 0,
      price: Number(i.price),
      batchNo: '',
      // 后端会拦，前端先标出来免得填完才发现白填一遍
      batchManaged: materials.value.find((m) => m.id === i.materialId)?.batchManaged === 1
    }
  })
  receiveVisible.value = true
}

async function submitReceive() {
  const items = receiveForm.items.filter((i) => i.qty > 0)
  if (!items.length) return ElMessage.warning('请填写入库数量')
  if (!receiveForm.warehouseId) return ElMessage.warning('请选择入库仓库')
  const missingBatch = items.find((i) => i.batchManaged && !String(i.batchNo || '').trim())
  if (missingBatch) return ElMessage.warning(`${missingBatch.materialName} 启用了批次管理，请填写批次号`)
  saving.value = true
  try {
    const receiptId = await purchaseApi.saveReceipt({
      orderId: receiving.value.order.id,
      warehouseId: receiveForm.warehouseId,
      items: items.map((i) => ({
        orderItemId: i.orderItemId,
        materialId: i.materialId,
        qty: i.qty,
        price: i.price,
        batchNo: String(i.batchNo || '').trim() || null
      }))
    })
    await purchaseApi.confirmReceipt(receiptId)
    ElMessage.success('入库成功，库存与应付已同步')
    receiveVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  load()
  suppliers.value = await supplierApi.list()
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
  font-size: 14px;
}
</style>