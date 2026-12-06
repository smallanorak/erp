<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="query.keyword" placeholder="单号 / 往来单位" clearable style="width: 240px"
        @keyup.enter="reload" @clear="reload" />
      <el-button @click="reload">查询</el-button>
      <div class="spacer"></div>
      <span class="muted">收付款单在「应收应付」中核销生成</span>
    </div>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="docNo" label="单号" width="180" />
        <el-table-column label="类型" width="100">
          <template #default="{ row }">
            <el-tag :type="row.type === 'RECEIPT' ? 'success' : 'warning'" size="small">
              {{ row.type === 'RECEIPT' ? '收款' : '付款' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="partnerName" label="往来单位" min-width="180" show-overflow-tooltip />
        <el-table-column prop="amount" label="金额" width="140" align="right">
          <template #default="{ row }">{{ money(row.amount) }}</template>
        </el-table-column>
        <el-table-column label="结算方式" width="120">
          <template #default="{ row }">
            {{ { BANK: '银行转账', CASH: '现金', OTHER: '其他' }[row.method] || row.method }}
          </template>
        </el-table-column>
        <el-table-column prop="settleDate" label="结算日期" width="120" />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 'REVERSED' ? 'info' : 'success'" size="small">
              {{ row.status === 'REVERSED' ? '已反核销' : '已核销' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="170" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="info" @click="openItems(row)">核销明细</el-button>
            <el-button v-if="row.status === 'CONFIRMED' && can('fin:reverse')" link type="warning" @click="reverse(row)">反核销</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination class="pager" layout="total, sizes, prev, pager, next" :total="total"
        :current-page="query.page" :page-size="query.size" :page-sizes="[20, 50, 100]"
        @size-change="(s) => { query.size = s; query.page = 1; load() }"
        @current-change="(p) => { query.page = p; load() }" />
    </div>

    <el-dialog v-model="itemsVisible" title="核销明细" width="520px">
      <el-alert v-if="current?.status === 'REVERSED'" type="info" :closable="false" style="margin-bottom: 12px">
        该单已反核销，下列金额已从往来账余额中退回{{ current.reverseReason ? '，原因：' + current.reverseReason : '' }}
      </el-alert>
      <el-table :data="items" border size="small">
        <el-table-column prop="arApId" label="台账 ID" min-width="180" show-overflow-tooltip />
        <el-table-column prop="amount" label="核销金额" width="130" align="right">
          <template #default="{ row }">{{ money(row.amount) }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { financeApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ page: 1, size: 20, keyword: '' })
const items = ref([])
const itemsVisible = ref(false)
const current = ref(null)

function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

async function load() {
  loading.value = true
  try {
    const data = await financeApi.settlements({ ...query })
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

async function openItems(row) {
  current.value = row
  items.value = await financeApi.settlementItems(row.id)
  itemsVisible.value = true
}

async function reverse(row) {
  let reason
  try {
    const res = await ElMessageBox.prompt(
      '反核销会把这张单核销掉的金额全部退回往来账，单据标记为已反核销并保留原金额。若来源单据已红冲将无法执行。',
      `反核销 ${row.docNo}`,
      {
        inputPlaceholder: '如：收款录错单 / 客户退款',
        inputValidator: (v) => (v && v.trim() ? true : '请填写反核销原因'),
        confirmButtonText: '确认反核销',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    reason = res.value.trim()
  } catch {
    return
  }
  await financeApi.reverseSettlement(row.id, reason)
  ElMessage.success('已反核销，往来账余额已还原')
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