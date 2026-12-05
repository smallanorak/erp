<template>
  <div class="print-root">
    <div class="toolbar no-print">
      <el-button @click="doPrint">打印 / 另存 PDF</el-button>
      <el-button text @click="close">关闭</el-button>
      <span class="tip">对账单是给对方看的凭证，打印后盖财务章寄出即可</span>
    </div>

    <div v-loading="loading" class="paper" v-if="data">
      <div class="paper-head">
        <div>
          <div class="company-name">{{ tenantName }}</div>
          <div class="company-sub">LiteERP · 进销存与往来账</div>
        </div>
        <div class="doc-title">
          <h1>对 账 单</h1>
          <div class="doc-no">{{ data.startDate }} ~ {{ data.endDate }}</div>
        </div>
      </div>

      <div class="meta">
        <div class="meta-item"><span>往来单位</span>{{ data.partnerName }}</div>
        <div class="meta-item"><span>对账类型</span>{{ data.type === 'AR' ? '应收（对方应付我方）' : '应付（我方应付对方）' }}</div>
        <div class="meta-item"><span>打印日期</span>{{ today }}</div>
      </div>

      <table class="summary">
        <tr>
          <th>期初余额</th>
          <th>本期发生</th>
          <th>本期{{ data.type === 'AR' ? '收款' : '付款' }}</th>
          <th>期末余额</th>
        </tr>
        <tr>
          <td>{{ money(data.openingBalance) }}</td>
          <td>{{ money(data.periodAmount) }}</td>
          <td>{{ money(data.periodSettled) }}</td>
          <td class="strong">{{ money(data.closingBalance) }}</td>
        </tr>
      </table>

      <div class="section-title">本期发生明细</div>
      <table class="items">
        <thead>
          <tr>
            <th style="width: 34px">#</th>
            <th style="width: 100px">日期</th>
            <th style="width: 150px">台账单号</th>
            <th style="width: 150px">来源单据</th>
            <th style="width: 100px">发生额</th>
            <th style="width: 100px">已核销</th>
            <th style="width: 100px">余额</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(it, i) in data.items" :key="it.docNo + i">
            <td class="c">{{ i + 1 }}</td>
            <td class="c">{{ it.bizDate }}</td>
            <td>{{ it.docNo }}</td>
            <td>{{ it.sourceNo || '-' }}</td>
            <td class="r">{{ money(it.amount) }}</td>
            <td class="r">{{ money(it.settledAmount) }}</td>
            <td class="r">{{ money(it.balance) }}</td>
          </tr>
          <tr v-if="!data.items || !data.items.length">
            <td colspan="7" class="c muted">本期无发生额</td>
          </tr>
        </tbody>
      </table>

      <div class="section-title" v-if="data.settlements && data.settlements.length">
        本期{{ data.type === 'AR' ? '收款' : '付款' }}记录
      </div>
      <table class="items" v-if="data.settlements && data.settlements.length">
        <thead>
          <tr>
            <th style="width: 34px">#</th>
            <th style="width: 110px">日期</th>
            <th style="width: 170px">单据号</th>
            <th style="width: 110px">方式</th>
            <th>备注</th>
            <th style="width: 110px">金额</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(s, i) in data.settlements" :key="s.docNo + i">
            <td class="c">{{ i + 1 }}</td>
            <td class="c">{{ s.bizDate }}</td>
            <td>{{ s.docNo }}</td>
            <td class="c">{{ s.method || '-' }}</td>
            <td>{{ s.remark || '' }}</td>
            <td class="r">{{ money(s.amount) }}</td>
          </tr>
        </tbody>
      </table>

      <div class="note">
        核对说明：期末余额 = 期初余额 + 本期发生 - 本期{{ data.type === 'AR' ? '收款' : '付款' }}。
        如与贵司账面不符，请于收到本对账单后 7 日内回函说明，逾期视为核对无误。
      </div>

      <div class="sign">
        <div class="sign-item">我方（盖章）：</div>
        <div class="sign-item">对方（盖章）：</div>
        <div class="sign-item">日期：{{ today }}</div>
      </div>

      <div class="foot">本对账单由 LiteERP 生成</div>
    </div>

    <el-empty v-if="!loading && !data" description="未找到该往来单位的对账数据" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { reportApi } from '../../api'
import { useUserStore } from '../../stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const loading = ref(false)
const data = ref(null)
const today = new Date().toLocaleDateString('zh-CN')
const tenantName = computed(() => userStore.user?.tenantName || 'LiteERP')

function money(v) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
function doPrint() {
  window.print()
}
function close() {
  window.close()
  router.replace('/fin/arap')
}

onMounted(async () => {
  loading.value = true
  try {
    data.value = await reportApi.statement({
      type: route.query.type || 'AR',
      partnerId: route.params.partnerId,
      startDate: route.query.startDate || undefined,
      endDate: route.query.endDate || undefined
    })
  } catch (e) {
    ElMessage.error(e?.message || '对账数据加载失败')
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
  min-height: 900px;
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
.summary {
  width: 100%;
  border-collapse: collapse;
  margin-bottom: 16px;
}
.summary th,
.summary td {
  border: 1px solid #333;
  padding: 8px;
  text-align: right;
  font-size: 13px;
}
.summary th {
  background: #f2f4f7;
  text-align: center;
  font-weight: 600;
}
.summary .strong {
  font-weight: 700;
}
.section-title {
  font-weight: 600;
  margin: 14px 0 6px;
}
.items {
  width: 100%;
  border-collapse: collapse;
  font-size: 12.5px;
}
.items th,
.items td {
  border: 1px solid #333;
  padding: 5px 6px;
  height: 26px;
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
.muted {
  color: #999;
}
.note {
  margin-top: 14px;
  font-size: 12px;
  color: #333;
  line-height: 1.7;
}
.sign {
  display: flex;
  gap: 40px;
  margin-top: 40px;
  font-size: 12.5px;
}
.sign-item {
  flex: 1;
  border-bottom: 1px solid #999;
  padding-bottom: 4px;
  color: #333;
}
.foot {
  margin-top: 28px;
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