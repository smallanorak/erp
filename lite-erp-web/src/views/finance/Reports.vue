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
        <el-tab-pane label="今日" name="today">
          <div class="today-grid">
            <div class="today-item">
              <div class="today-label">今日销售额</div>
              <div class="today-value">¥ {{ money(today.salesAmount) }}</div>
              <div class="today-sub">{{ today.salesDocCount || 0 }} 张出库单</div>
            </div>
            <div class="today-item">
              <div class="today-label">今日毛利</div>
              <div class="today-value" :class="Number(today.grossProfit) < 0 ? 'warn-text' : ''">
                ¥ {{ money(today.grossProfit) }}
              </div>
              <div class="today-sub">毛利率 {{ today.grossRate ?? 0 }}%</div>
            </div>
            <div class="today-item">
              <div class="today-label">今日入库</div>
              <div class="today-value">¥ {{ money(today.purchaseAmount) }}</div>
              <div class="today-sub">{{ today.purchaseDocCount || 0 }} 张入库单</div>
            </div>
          </div>

          <h4 class="today-h">逾期应收金额最大的三笔</h4>
          <el-table :data="overdueTop" border size="small" empty-text="没有逾期应收，账期都还在">
            <el-table-column prop="partnerName" label="往来单位" min-width="180" show-overflow-tooltip />
            <el-table-column prop="docNo" label="单号" width="170" show-overflow-tooltip />
            <el-table-column prop="dueDate" label="到期日" width="120" />
            <el-table-column label="逾期天数" width="110" align="right">
              <template #default="{ row }">
                <span class="warn-text">{{ row.overdueDays }} 天</span>
              </template>
            </el-table-column>
            <el-table-column label="未结余额" width="150" align="right">
              <template #default="{ row }">{{ money(row.balance) }}</template>
            </el-table-column>
          </el-table>

          <h4 class="today-h">30 天内到期批次</h4>
          <el-table :data="expiringTop" border size="small" empty-text="没有临期批次">
            <el-table-column prop="materialName" label="物料" min-width="180" show-overflow-tooltip />
            <el-table-column prop="batchNo" label="批次" width="160" show-overflow-tooltip />
            <el-table-column prop="expiryDate" label="到期日" width="120" />
            <el-table-column label="剩余天数" width="110" align="right">
              <template #default="{ row }">
                <span :class="Number(row.shelfDays) <= 7 ? 'warn-text' : ''">{{ row.shelfDays }} 天</span>
              </template>
            </el-table-column>
            <el-table-column prop="qty" label="数量" width="110" align="right" />
          </el-table>
        </el-tab-pane>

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

        <el-tab-pane label="月度趋势" name="month">
          <div class="chart-head">
            <span class="legend"><i class="dot sales"></i>销售额</span>
            <span class="legend"><i class="dot gross"></i>毛利</span>
            <span class="muted">近 6 个月，退货按退货日期扣回当月</span>
          </div>
          <svg class="trend-chart" :viewBox="`0 0 ${CHART_W} ${CHART_H}`" role="img"
            aria-label="近 6 个月销售额与毛利柱状图">
            <line :x1="PAD_L" :y1="CHART_H - PAD_B" :x2="CHART_W - PAD_L" :y2="CHART_H - PAD_B" class="axis" />
            <g v-for="bar in trendBars" :key="bar.month">
              <rect :x="bar.x - bar.barW - 2" :y="bar.y1" :width="bar.barW" :height="bar.h1" class="bar-sales"
                rx="2">
                <title>{{ bar.month }} 销售额 {{ money(bar.salesAmount) }}</title>
              </rect>
              <rect :x="bar.x + 2" :y="bar.y2" :width="bar.barW" :height="bar.h2" class="bar-gross" rx="2">
                <title>{{ bar.month }} 毛利 {{ money(bar.grossProfit) }}（{{ bar.grossRate }}%）</title>
              </rect>
              <text :x="bar.x" :y="CHART_H - 8" class="axis-label" text-anchor="middle">{{ bar.label }}</text>
            </g>
          </svg>
          <el-table :data="trendRows" border size="small" style="margin-top: 12px">
            <el-table-column prop="month" label="月份" width="120" />
            <el-table-column label="销售额" width="150" align="right">
              <template #default="{ row }">{{ money(row.salesAmount) }}</template>
            </el-table-column>
            <el-table-column label="成本" width="150" align="right">
              <template #default="{ row }">{{ money(row.salesCost) }}</template>
            </el-table-column>
            <el-table-column label="毛利" width="150" align="right">
              <template #default="{ row }">{{ money(row.grossProfit) }}</template>
            </el-table-column>
            <el-table-column label="毛利率" width="110" align="right">
              <template #default="{ row }">
                <span :class="Number(row.grossRate) < 10 ? 'warn-text' : ''">{{ row.grossRate }}%</span>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="库龄分析" name="aging">
          <el-alert type="info" :closable="false" show-icon
            title="按入库流水先进先出摊销：出库先吃最早的批次，剩下的按入库日分档；金额按当前平均成本计价，四档合计 = 库存金额" />
          <el-row :gutter="12" style="margin-top: 12px">
            <el-col :span="6" v-for="b in agingBuckets" :key="b.label">
              <div class="kpi" :class="agingTone(b.label)">
                <div class="kpi-label">{{ b.label }}</div>
                <div class="kpi-value">¥ {{ money(b.amount) }}</div>
                <div class="kpi-sub">占比 {{ b.ratio }}% · 数量 {{ b.qty }}</div>
              </div>
            </el-col>
          </el-row>
          <div v-if="Number(aging.unmatchedQty) > 0" class="aging-note">
            另有 {{ aging.unmatchedQty }} 件库存没有入库流水（历史期初直接建账），已按最老一档计入「90天以上」，请核对期初。
          </div>
          <el-table :data="agingRows" border size="small" max-height="360" style="margin-top: 12px">
            <el-table-column prop="warehouseName" label="仓库" width="130" show-overflow-tooltip />
            <el-table-column prop="materialCode" label="编码" width="120" />
            <el-table-column prop="materialName" label="物料" min-width="170" show-overflow-tooltip />
            <el-table-column label="库龄档" width="110">
              <template #default="{ row }">
                <el-tag :type="row.bucket === '90天以上' ? 'danger' : row.bucket === '61-90天' ? 'warning' : 'info'"
                  size="small">{{ row.bucket }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="qty" label="数量" width="110" align="right" />
            <el-table-column label="金额" width="140" align="right">
              <template #default="{ row }">{{ money(row.amount) }}</template>
            </el-table-column>
            <el-table-column label="账龄" width="100" align="right">
              <template #default="{ row }">{{ row.ageDays == null ? '无流水' : row.ageDays + ' 天' }}</template>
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
import { reportApi, exportApi, financeApi, inventoryApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)

const range = ref(defaultRange())
/** 默认落在「今日」：打开报表第一眼要知道今天卖了多少、谁欠钱没还 */
const tab = ref('today')
const today = ref({})
const overdueTop = ref([])
const expiringTop = ref([])
const groupBy = ref('customer')
const overview = ref({})
const grossRows = ref([])
const turnoverRows = ref([])
const priceRows = ref([])
const trendRows = ref([])
const aging = ref({ buckets: [], rows: [], unmatchedQty: 0 })
const agingRows = computed(() => aging.value.rows || [])
const agingBuckets = computed(() => aging.value.buckets || [])

const CHART_W = 720
const CHART_H = 200
const PAD_L = 12
const PAD_B = 28

/** 柱状图不引图表库：两个系列、六个月，SVG 手画比多 80KB 依赖划算 */
const trendBars = computed(() => {
  const rows = trendRows.value || []
  if (!rows.length) return []
  const max = Math.max(1, ...rows.map((r) => Math.max(0, Number(r.salesAmount) || 0)))
  const innerW = CHART_W - PAD_L * 2
  const slot = innerW / rows.length
  const barW = Math.min(24, slot / 3)
  const usableH = CHART_H - PAD_B - 10
  return rows.map((r, i) => {
    const x = PAD_L + slot * i + slot / 2
    const h1 = Math.max(0, (Number(r.salesAmount) || 0) / max) * usableH
    const h2 = Math.max(0, (Number(r.grossProfit) || 0) / max) * usableH
    return {
      ...r,
      x,
      barW,
      h1,
      h2,
      y1: CHART_H - PAD_B - h1,
      y2: CHART_H - PAD_B - h2,
      label: String(r.month || '').slice(5)
    }
  })
})

function agingTone(label) {
  if (label === '90天以上') return 'red'
  if (label === '61-90天') return 'orange'
  return 'blue'
}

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
async function loadTrend() {
  trendRows.value = (await reportApi.monthlyTrend(6)) || []
}
async function loadAging() {
  aging.value = (await reportApi.inventoryAging()) || { buckets: [], rows: [], unmatchedQty: 0 }
}
async function loadToday() {
  const day = iso(new Date())
  const [o, arap, batches] = await Promise.all([
    reportApi.overview({ startDate: day, endDate: day }),
    financeApi.arap({ type: 'AR', status: 'OPEN', page: 1, size: 100 }),
    inventoryApi.expiring(30)
  ])
  today.value = o || {}
  const now = new Date()
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
  overdueTop.value = (arap?.records || [])
    .filter((r) => r.dueDate && Number(r.balance) > 0)
    .map((r) => ({
      ...r,
      overdueDays: Math.floor((startOfToday - new Date(`${r.dueDate}T00:00:00`).getTime()) / 86400000)
    }))
    .filter((r) => r.overdueDays > 0)
    .sort((a, b) => Number(b.balance) - Number(a.balance))
    .slice(0, 3)
  expiringTop.value = (batches || []).slice(0, 3)
}

async function loadAll() {
  await Promise.all([loadToday(), loadOverview(), loadGross(), loadTurnover(), loadPrice(), loadTrend(), loadAging()])
}

/** 导出跟着当前 tab 走：看的是哪张表，导出的就是哪张，不用再选一次 */
async function exportCurrent() {
  const p = params()
  if (tab.value === 'gross') {
    await exportApi.grossProfit({ ...p, groupBy: groupBy.value })
  } else if (tab.value === 'today') {
    const day = iso(new Date())
    await exportApi.overview({ startDate: day, endDate: day })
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
.today-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.today-item {
  padding: 14px 16px;
  background: #f8fafc;
  border-radius: 8px;
}
.today-label { color: #6b7280; font-size: 13px; }
.today-value { font-size: 22px; font-weight: 600; margin: 6px 0 2px; }
.today-sub { color: #9ca3af; font-size: 12px; }
.today-h { margin: 18px 0 8px; font-size: 14px; font-weight: 600; }
.aging-note {
  margin-top: 10px;
  padding: 8px 12px;
  background: #fef0f0;
  border-left: 3px solid #f56c6c;
  color: #b45309;
  font-size: 13px;
}
.chart-head {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 6px;
  font-size: 13px;
}
.legend { display: inline-flex; align-items: center; gap: 6px; color: #4b5563; }
.legend .dot { width: 10px; height: 10px; border-radius: 2px; display: inline-block; }
.dot.sales { background: #409eff; }
.dot.gross { background: #67c23a; }
.trend-chart { width: 100%; height: 210px; }
.trend-chart .axis { stroke: #e5e7eb; stroke-width: 1; }
.trend-chart .bar-sales { fill: #409eff; }
.trend-chart .bar-gross { fill: #67c23a; }
.trend-chart .axis-label { font-size: 11px; fill: #9ca3af; }
</style>