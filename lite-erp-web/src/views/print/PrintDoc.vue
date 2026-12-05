<template>
  <div class="print-root">
    <div class="toolbar no-print">
      <el-button @click="doPrint">打印 / 另存 PDF</el-button>
      <el-button text @click="close">关闭</el-button>
      <span class="tip">打印对话框里选「另存为 PDF」即可归档</span>
    </div>

    <div v-loading="loading" class="paper" v-if="doc">
      <div class="paper-head">
        <div class="company">
          <div class="company-name">{{ tenantName }}</div>
          <div class="company-sub">LiteERP · 进销存与往来账</div>
        </div>
        <div class="doc-title">
          <h1>{{ cfg.title }}</h1>
          <div class="doc-no">NO. {{ doc.docNo }}</div>
        </div>
      </div>

      <div class="meta">
        <div class="meta-item"><span>往来单位</span>{{ partnerName }}</div>
        <div class="meta-item"><span>仓库</span>{{ doc.warehouseName }}</div>
        <div class="meta-item"><span>日期</span>{{ doc.receiptDate || doc.shipDate }}</div>
        <div class="meta-item"><span>状态</span>{{ statusText }}</div>
        <div class="meta-item" v-if="doc.orderNo"><span>关联订单</span>{{ doc.orderNo }}</div>
      </div>

      <table class="items">
        <thead>
          <tr>
            <th style="width: 42px">序号</th>
            <th style="width: 100px">物料编码</th>
            <th>物料名称</th>
            <th style="width: 90px">单位</th>
            <th style="width: 80px">数量</th>
            <th style="width: 90px">单价</th>
            <th style="width: 100px">金额</th>
            <th style="width: 110px">批次号</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(it, i) in items" :key="it.id">
            <td class="c">{{ i + 1 }}</td>
            <td>{{ it.materialCode }}</td>
            <td>{{ it.materialName }}</td>
            <td class="c">{{ it.unitName }}</td>
            <td class="r">{{ fmt(it.qty) }}</td>
            <td class="r">{{ fmt(it.price) }}</td>
            <td class="r">{{ fmt(it.amount) }}</td>
            <td class="c">{{ it.batchNo || '' }}</td>
          </tr>
          <tr class="sum">
            <td colspan="4" class="c">合计</td>
            <td class="r">{{ fmt(totalQty) }}</td>
            <td></td>
            <td class="r">{{ fmt(doc.totalAmount) }}</td>
            <td></td>
          </tr>
        </tbody>
      </table>

      <div class="capital">金额大写：{{ chineseAmount }}</div>

      <div class="sign">
        <div class="sign-item">制单：</div>
        <div class="sign-item">审核：</div>
        <div class="sign-item">{{ cfg.signLabel }}：</div>
        <div class="sign-item">日期：{{ today }}</div>
      </div>

      <div class="foot">本单据由 LiteERP 生成，共 {{ items.length }} 行明细</div>
    </div>

    <el-empty v-if="!loading && !doc" description="未找到该单据" />
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { purchaseApi, salesApi } from '../../api'
import { useUserStore } from '../../stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const loading = ref(false)
const doc = ref(null)
const items = ref([])

const TYPES = {
  'pur-receipt': {
    title: '采 购 入 库 单',
    signLabel: '仓管签字',
    partnerKey: 'supplierName',
    loader: (id) => purchaseApi.receiptDetail(id)
  },
  'sal-shipment': {
    title: '销 售 出 库 单',
    signLabel: '客户签收',
    partnerKey: 'customerName',
    loader: (id) => salesApi.shipmentDetail(id)
  }
}

const cfg = computed(() => TYPES[route.params.type] || TYPES['pur-receipt'])
const partnerName = computed(() => doc.value?.[cfg.value.partnerKey] || '-')
const tenantName = computed(() => userStore.user?.tenantName || 'LiteERP')
const today = new Date().toLocaleDateString('zh-CN')

const statusText = computed(() => ({
  DRAFT: '草稿（未过账）',
  CONFIRMED: '已过账',
  REVERSED: '已红冲',
  CANCELLED: '已作废'
})[doc.value?.status] || doc.value?.status)

const totalQty = computed(() => items.value.reduce((s, i) => s + Number(i.qty || 0), 0))

function fmt(v) {
  if (v === null || v === undefined || v === '') return '-'
  return Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/** 金额大写：中小企业开单据几乎都要，纯前端算，不劳后端 */
const chineseAmount = computed(() => {
  const n = Number(doc.value?.totalAmount || 0)
  if (!n) return '零元整'
  const digits = '零壹贰叁肆伍陆柒捌玖'
  const units = ['', '拾', '佰', '仟']
  const bigUnits = ['', '万', '亿']
  const yuan = Math.floor(n)
  const cents = Math.round((n - yuan) * 100)
  let s = ''
  let group = 0
  let rest = yuan
  while (rest > 0 && group < 3) {
    let part = rest % 10000
    let str = ''
    let zero = false
    for (let i = 0; part > 0; i++) {
      const d = part % 10
      if (d === 0) {
        zero = true
      } else {
        str = digits[d] + units[i] + (zero ? '零' : '') + str
        zero = false
      }
      part = Math.floor(part / 10)
    }
    s = str + bigUnits[group] + s
    rest = Math.floor(rest / 10000)
    group++
  }
  s = (s || '零') + '元'
  if (cents === 0) return s + '整'
  const jiao = Math.floor(cents / 10)
  const fen = cents % 10
  if (jiao > 0) s += digits[jiao] + '角'
  if (fen > 0) s += digits[fen] + '分'
  return s
})

function doPrint() {
  window.print()
}
function close() {
  window.close()
  // 有些浏览器不允许脚本关窗口，退回到单据列表
  router.replace(route.params.type === 'pur-receipt' ? '/pur/receipts' : '/sal/shipments')
}

onMounted(async () => {
  loading.value = true
  try {
    const data = await cfg.value.loader(route.params.id)
    doc.value = data.receipt || data.shipment
    items.value = data.items || []
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.print-root {
  min-height: 100vh;
  background: #eef1f6;
  padding: 18px 0 40px;
}

.toolbar {
  max-width: 820px;
  margin: 0 auto 14px;
  display: flex;
  align-items: center;
  gap: 12px;
}

.tip {
  color: #6b7280;
  font-size: 12px;
}

.paper {
  width: 820px;
  min-height: 1000px;
  margin: 0 auto;
  background: #fff;
  padding: 36px 44px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.08);
  color: #1a1a1a;
  font-size: 13px;
}

.paper-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  border-bottom: 2px solid #1a1a1a;
  padding-bottom: 10px;
}

.company-name {
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 1px;
}

.company-sub {
  font-size: 11px;
  color: #666;
  margin-top: 4px;
}

.doc-title {
  text-align: right;
}

.doc-title h1 {
  margin: 0;
  font-size: 22px;
  letter-spacing: 6px;
  font-weight: 700;
}

.doc-no {
  font-size: 12px;
  margin-top: 6px;
  color: #333;
}

.meta {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 6px 18px;
  padding: 12px 0;
  font-size: 12.5px;
}

.meta-item span {
  color: #666;
  margin-right: 6px;
}

.items {
  width: 100%;
  border-collapse: collapse;
  font-size: 12.5px;
}

.items th,
.items td {
  border: 1px solid #333;
  padding: 6px 6px;
  height: 28px;
}

.items th {
  background: #f2f4f7;
  font-weight: 600;
}

.items .c {
  text-align: center;
}

.items .r {
  text-align: right;
}

.items .sum td {
  font-weight: 600;
  background: #fafafa;
}

.capital {
  margin-top: 10px;
  font-size: 12.5px;
}

.sign {
  display: flex;
  gap: 40px;
  margin-top: 46px;
  font-size: 12.5px;
}

.sign-item {
  flex: 1;
  border-bottom: 1px solid #999;
  padding-bottom: 4px;
  color: #333;
}

.foot {
  margin-top: 32px;
  font-size: 11px;
  color: #999;
  text-align: center;
}

@media print {
  .no-print {
    display: none !important;
  }
  .print-root {
    background: #fff;
    padding: 0;
  }
  .paper {
    width: auto;
    box-shadow: none;
    padding: 0;
  }
  @page {
    size: A4;
    margin: 14mm 12mm;
  }
}
</style>