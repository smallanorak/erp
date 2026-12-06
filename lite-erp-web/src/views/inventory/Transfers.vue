<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="调拨单号 / 物料" clearable style="width: 240px"
        @keyup.enter="reload" @clear="reload" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="reload">
        <el-option label="草稿" value="DRAFT" />
        <el-option label="已确认" value="CONFIRMED" />
        <el-option label="已红冲" value="REVERSED" />
        <el-option label="已作废" value="CANCELLED" />
      </el-select>
      <el-button @click="reload">查询</el-button>
      <div class="spacer"></div>
      <el-button type="primary" :disabled="!can('inv:transfer')" @click="openCreate">新建调拨单</el-button>
    </div>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="docNo" label="调拨单号" width="180" />
        <el-table-column prop="fromWarehouseName" label="调出仓" width="130" />
        <el-table-column prop="toWarehouseName" label="调入仓" width="130" />
        <el-table-column prop="transferDate" label="调拨日期" width="115" />
        <el-table-column prop="totalAmount" label="调拨成本" width="130" align="right">
          <template #default="{ row }">{{ money(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="95" align="center">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="250" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'DRAFT'" link type="primary" @click="confirm(row)">确认调拨</el-button>
            <el-button v-if="row.status === 'DRAFT'" link type="danger" @click="cancel(row)">作废</el-button>
            <el-button v-if="row.status === 'CONFIRMED'" link type="warning" @click="reverse(row)">红冲</el-button>
            <el-button link type="info" @click="openDetail(row)">明细</el-button>
            <el-button v-if="row.status === 'DRAFT'" link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination class="pager" layout="total, sizes, prev, pager, next" :total="total"
        :current-page="query.page" :page-size="query.size" :page-sizes="[20, 50, 100]"
        @size-change="(s) => { query.size = s; query.page = 1; load() }"
        @current-change="(p) => { query.page = p; load() }" />
    </div>

    <el-dialog v-model="formVisible" title="新建调拨单" width="860px" :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="调出仓" required>
          <el-select v-model="form.fromWarehouseId" placeholder="选择仓库" style="width: 220px">
            <el-option v-for="w in warehouses" :key="w.id" :value="w.id" :label="w.name" />
          </el-select>
        </el-form-item>
        <el-form-item label="调入仓" required>
          <el-select v-model="form.toWarehouseId" placeholder="选择仓库" style="width: 220px">
            <el-option v-for="w in warehouses" :key="w.id" :value="w.id" :label="w.name" />
          </el-select>
        </el-form-item>
        <el-form-item label="调拨日期">
          <el-date-picker v-model="form.transferDate" type="date" value-format="YYYY-MM-DD" style="width: 200px" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" placeholder="如：分仓备货" />
        </el-form-item>
      </el-form>

      <div class="line-head">
        <span class="muted">调拨不产生损益，源仓减多少金额、目标仓就加多少</span>
        <el-button size="small" @click="addLine">添加一行</el-button>
      </div>
      <el-table :data="form.items" border size="small">
        <el-table-column label="物料" min-width="220">
          <template #default="{ row }">
            <el-select v-model="row.materialId" filterable placeholder="选择物料" style="width: 100%">
              <el-option v-for="m in materials" :key="m.id" :value="m.id"
                :label="`${m.code} · ${m.name}`" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="数量" width="140">
          <template #default="{ row }">
            <el-input-number v-model="row.qty" :min="0" :precision="2" :controls="false" style="width: 100%" />
          </template>
        </el-table-column>
        <el-table-column label="批次号（批次物料必填）" width="200">
          <template #default="{ row }">
            <el-input v-model="row.batchNo" placeholder="可留空" />
          </template>
        </el-table-column>
        <el-table-column label="" width="70" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" @click="form.items.splice($index, 1)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存草稿</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="调拨明细" width="720px">
      <el-table :data="detail?.items || []" border size="small">
        <el-table-column prop="materialCode" label="编码" width="110" />
        <el-table-column prop="materialName" label="物料" min-width="150" />
        <el-table-column prop="qty" label="数量" width="100" align="right" />
        <el-table-column prop="unitCost" label="单位成本" width="110" align="right" />
        <el-table-column prop="amount" label="金额" width="120" align="right" />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { transferApi, materialApi, warehouseApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ page: 1, size: 20, keyword: '', status: '' })

const materials = ref([])
const warehouses = ref([])
const formVisible = ref(false)
const saving = ref(false)
const form = reactive({ fromWarehouseId: null, toWarehouseId: null, transferDate: today(), remark: '', items: [] })

const detail = ref(null)
const detailVisible = ref(false)

function today() {
  return new Date().toISOString().slice(0, 10)
}
function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
function statusText(s) {
  return { DRAFT: '草稿', CONFIRMED: '已调拨', REVERSED: '已红冲', CANCELLED: '已作废' }[s] || s
}
function statusType(s) {
  return { DRAFT: 'info', CONFIRMED: 'success', REVERSED: 'warning', CANCELLED: 'danger' }[s] || ''
}

async function load() {
  loading.value = true
  try {
    const data = await transferApi.page({ ...query })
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

async function openCreate() {
  form.fromWarehouseId = null
  form.toWarehouseId = null
  form.transferDate = today()
  form.remark = ''
  form.items = [{}]
  formVisible.value = true
  if (!materials.value.length) materials.value = await materialApi.list()
  if (!warehouses.value.length) warehouses.value = await warehouseApi.list()
}

function addLine() {
  form.items.push({})
}

async function save() {
  if (!form.fromWarehouseId || !form.toWarehouseId) return ElMessage.warning('请选择调出与调入仓库')
  if (form.fromWarehouseId === form.toWarehouseId) return ElMessage.warning('调出与调入仓库不能相同')
  const items = form.items.filter((i) => i.materialId && Number(i.qty) > 0)
  if (!items.length) return ElMessage.warning('请填写调拨明细')
  saving.value = true
  try {
    await transferApi.save({ ...form, items })
    ElMessage.success('调拨单已保存，确认后才会移动库存')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function confirm(row) {
  await transferApi.confirm(row.id)
  ElMessage.success('调拨完成')
  load()
}
async function cancel(row) {
  await transferApi.cancel(row.id)
  ElMessage.success('已作废')
  load()
}
async function reverse(row) {
  let reason
  try {
    const res = await ElMessageBox.prompt('红冲会把货从目标仓搬回源仓。', `红冲调拨单 ${row.docNo}`, {
      inputValidator: (v) => (v && v.trim() ? true : '请填写原因'),
      type: 'warning'
    })
    reason = res.value.trim()
  } catch {
    return
  }
  await transferApi.reverse(row.id, reason)
  ElMessage.success('已红冲')
  load()
}
async function remove(row) {
  try {
    await ElMessageBox.confirm(`删除草稿 ${row.docNo}？`, '确认', { type: 'warning' })
  } catch {
    return
  }
  await transferApi.remove(row.id)
  ElMessage.success('已删除')
  load()
}
async function openDetail(row) {
  detail.value = await transferApi.detail(row.id)
  detailVisible.value = true
}

onMounted(load)
</script>

<style scoped>
.pager {
  margin-top: 14px;
  justify-content: flex-end;
  display: flex;
}
.line-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 6px 0 8px;
}
</style>