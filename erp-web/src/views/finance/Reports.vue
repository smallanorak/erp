<template>
  <div class="page">
    <div class="page-toolbar">
      <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD"
        start-placeholder="开始日期" end-placeholder="结束日期" style="width: 260px" @change="loadAll" />
      <el-button @click="loadAll">刷新</el-button>
      <el-button v-if="can('rpt:view')" type="primary" plain @click="exportCurrent">
        <el-icon><Download /></el-icon>导出当前表
      </el-button>
      <div class="spacer"></div>
      <span class="muted">口径：销售额取已确认出库；毛利 = 销售额 - 出库成本；库存金额 = 数量 × 平均成本</span>
    </div>

    <el-row :gutter="12">
      <el-col :span="6" v-for="card in cards" :key="card.label">
        <div class="kpi" :class="card.tone">
          <div class="kpi-label">{{ card.label }}</div>
          <div class="kpi-value">{{ card.value }}</div>
          <div class="kpi-sub">{{ card.sub }}</div>
        </div>
      </el-col>
    </el-row>

    <div class="card" style="margin-top: 16px">
      <el-tabs v-model="tab">
        <el-tab-pane label="毛利排行" name="gross">
          <el-radio-group v-model="groupBy" size="small" @change="loadGross" style="margin-bottom: 10px">
            <el-radio-button label="customer">按客户</el-radio-button>
            <el-radio-button label="material">按物料</el-radio-button>
          </el-radio-group>
          <el-table :data="grossRows" border size="small" max-height="380">
            <el-table-column v-if="groupBy === 'material'" prop="code" label="编码" width="120" />
            <el-table-column prop="name" label="对象" min-width="180" show-overflow-tooltip />
            <el-table-column v-if="groupBy === 'material'" prop="qty" label="数量" width="100" align="right" />
            <el-table-column prop="salesAmount" label="销售额" width="140" align="right">
              <template #default="{ row }">{{ money(row.salesAmount) }}</template>
            </el-table-column>
            <el-table-column prop="costAmount" label="成本" width="140" align="right">
              <template #default="{ row }">{{ money(row.costAmount) }}</template>
            </el-table-column>
            <el-table-column prop="grossProfit" label="毛利" width="140" align="right">
              <template #default="{ row }">{{ money(row.grossProfit) }}</template>
            </el-table-column>
            <el-table-column label="毛利率" width="110" align="right">
              <template #default="{ row }">
                <span :class="Number(row.grossRate) < 10 ? 'warn-text' : ''">{{ row.grossRate }}%</span>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="库存周转" name="turnover">
          <el-alert type="info" :closable="false" show-icon
            title="周转天数 = 库存金额 ÷ 日均出库成本（期初+期末/2 的简化口径）；「零出库」说明这批货压着没动" />
          <el-table :data="turnoverRows" border size="small" max-height="380" style="margin-top: 10px">
            <el-table-column prop="code" label="编码" width="120" />
            <el-table-column prop="name" label="物料" min-width="170" show-overflow-tooltip />
            <el-table-column prop="stockAmount" label="库存金额" width="140" align="right">
              <template #default="{ row }">{{ money(row.stockAmount) }}</template>
            </el-table-column>
            <el-table-column prop="outCost" label="期间出库成本" width="150" align="right">
              <template #default="{ row }">{{ money(row.outCost) }}</template>
            </el-table-column>
            <el-table-column label="周转天数" width="120" align="right">
              <template #default="{ row }">
                <el-tag v-if="row.idle" type="danger" size="small">零出库</el-tag>
                <span v-else>{{ row.turnoverDays ?? '-' }}</span>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="采购价格趋势" name="price">
          <el-table :data="priceRows" border size="small" max-height="380">
            <el-table-column prop="code" label="编码" width="120" />
            <el-table-column prop="name" label="物料" min-width="160" show-overflow-tooltip />
            <el-table-column prop="bizMonth" label="月份" width="110" />
            <el-table-column prop="qty" label="数量" width="100" align="right" />
            <el-table-column prop="avgPrice" label="均价" width="110" align="right">
              <template #default="{ row }">{{ money(row.avgPrice) }}</template>
            </el-table-column>
            <el-table-column prop="minPrice" label="最低" width="110" align="right">
              <template #default="{ row }">{{ money(row.minPrice) }}</template>
            </el-table-column>
            <el-table-column prop="maxPrice" label="最高" width="110" align="right">
              <template #default="{ row }">{{ money(row.maxPrice) }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="按日毛利" name="trend">
          <el-table :data="overview.dailyTrend || []" border size="small" max-height="380">
            <el-table-column prop="bizDate" label="日期" width="130" />
            <el-table-column prop="amount" label="销售额" width="150" align="right">
              <template #default="{ row }">{{ money(row.amount) }}</template>
            </el-table-column>
            <el-table-column prop="gross" label="毛利" width="150" align="right">
              <template #default="{ row }">{{ money(row.gross) }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { reportApi, exportApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)

const range = ref(defaultRange())
const tab = ref('gross')
const groupBy = ref('customer')
const overview = ref({})
const grossRows = ref([])
const turnoverRows = ref([])
const priceRows = ref([])

function defaultRange() {
  const end = new Date()
  const start = new Date()
  start.setDate(1)
  return [iso(start), iso(end)]
}
function iso(d) {
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
}
function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

const params = () => ({ startDate: range.value?.[0], endDate: range.value?.[1] })

const cards = computed(() => {
  const o = overview.value
  return [
    {
      label: '销售额', tone: 'blue',
      value: `¥ ${money(o.salesAmount)}`,
      sub: `${o.salesDocCount || 0} 张出库单 · 退货 ${money(o.returnAmount)}`
    },
    {
      label: '毛利', tone: Number(o.grossProfit) >= 0 ? 'green' : 'red',
      value: `¥ ${money(o.grossProfit)}`,
      sub: `毛利率 ${o.grossRate ?? 0}% · 成本 ${money(o.salesCost)}`
    },
    {
      label: '应收 / 逾期', tone: Number(o.overdueReceivable) > 0 ? 'orange' : 'blue',
      value: `¥ ${money(o.receivable)}`,
      sub: `逾期 ${money(o.overdueReceivable)} · 应付 ${money(o.payable)}`
    },
    {
      label: '库存金额', tone: 'purple',
      value: `¥ ${money(o.stockAmount)}`,
      sub: `采购 ${money(o.purchaseAmount)} · ${o.purchaseDocCount || 0} 单`
    }
  ]
})

async function loadOverview() {
  overview.value = (await reportApi.overview(params())) || {}
}
async function loadGross() {
  grossRows.value = (await reportApi.grossProfit({ ...params(), groupBy: groupBy.value })) || []
}
async function loadTurnover() {
  turnoverRows.value = (await reportApi.turnover(params())) || []
}
async function loadPrice() {
  priceRows.value = (await reportApi.priceTrend(params())) || []
}
async function loadAll() {
  await Promise.all([loadOverview(), loadGross(), loadTurnover(), loadPrice()])
}

/** 导出跟着当前 tab 走：看的是哪张表，导出的就是哪张，不用再选一次 */
async function exportCurrent() {
  const p = params()
  if (tab.value === 'gross') {
    await exportApi.grossProfit({ ...p, groupBy: groupBy.value })
  } else if (tab.value === 'turnover') {
    await exportApi.turnover(p)
  } else if (tab.value === 'price') {
    await exportApi.priceTrend(p)
  } else {
    await exportApi.overview(p)
  }
  ElMessage.success('已开始下载')
}

onMounted(loadAll)
</script>

<style scoped>
.kpi {
  background: #fff;
  border-radius: 10px;
  padding: 16px 18px;
  border-left: 4px solid #409eff;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}
.kpi.green { border-left-color: #67c23a; }
.kpi.red { border-left-color: #f56c6c; }
.kpi.orange { border-left-color: #e6a23c; }
.kpi.purple { border-left-color: #8e6cf0; }
.kpi-label { color: #6b7280; font-size: 13px; }
.kpi-value { font-size: 24px; font-weight: 600; margin: 6px 0 4px; }
.kpi-sub { color: #9ca3af; font-size: 12px; }
.warn-text { color: #e6a23c; font-weight: 600; }
</style>