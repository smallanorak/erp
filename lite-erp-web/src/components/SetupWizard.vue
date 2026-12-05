<template>
  <el-dialog
    v-model="visible"
    title="三步把系统用起来"
    width="660px"
    :close-on-click-modal="false"
    :show-close="false"
    class="setup-wizard"
  >
    <el-steps :active="step" align-center finish-status="success" style="margin-bottom: 22px">
      <el-step title="建仓库" description="货存在哪儿" />
      <el-step title="建物料" description="卖什么" />
      <el-step title="导期初" description="账从哪天算" />
    </el-steps>

    <div class="sample-box">
      <div class="sample-text">
        <strong>先看效果？导入一套样例数据</strong>
        <span>3 个客户、5 个物料、2 张单据（1 采购入库 + 1 销售出库），报表和库存立刻有数，不合适可以删。</span>
      </div>
      <el-button :loading="importing" @click="importSample">导入样例</el-button>
    </div>

    <div v-if="step === 0">
      <p class="hint">先建一个发货仓。以后可以再加分仓，调拨、批次都按仓管理。</p>
      <el-form label-width="90px">
        <el-form-item label="仓库名称" required>
          <el-input v-model="warehouse.name" placeholder="例如：主仓 / 青岛中心仓" />
        </el-form-item>
        <el-form-item label="仓库编码">
          <el-input v-model="warehouse.code" placeholder="留空自动生成 WH01" />
        </el-form-item>
      </el-form>
    </div>

    <div v-else-if="step === 1">
      <p class="hint">
        录几个真实在卖的东西。有大小包装的（钢材按吨买、按公斤卖），在物料编辑里可以再配副单位。
      </p>
      <el-table :data="materials" border size="small">
        <el-table-column label="名称" min-width="150">
          <template #default="{ row }"><el-input v-model="row.name" size="small" placeholder="铜球阀 DN25" /></template>
        </el-table-column>
        <el-table-column label="单位" width="90">
          <template #default="{ row }"><el-input v-model="row.unitName" size="small" placeholder="个" /></template>
        </el-table-column>
        <el-table-column label="进价" width="110">
          <template #default="{ row }">
            <el-input-number v-model="row.purchasePrice" :min="0" :precision="2" :controls="false" size="small" style="width: 100%" />
          </template>
        </el-table-column>
        <el-table-column label="售价" width="110">
          <template #default="{ row }">
            <el-input-number v-model="row.salePrice" :min="0" :precision="2" :controls="false" size="small" style="width: 100%" />
          </template>
        </el-table-column>
        <el-table-column width="50" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" @click="materials.splice($index, 1)">删</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-button class="add-row" @click="materials.push({ name: '', unitName: '个', purchasePrice: 0, salePrice: 0 })">
        + 再加一个
      </el-button>
    </div>

    <div v-else>
      <p class="hint">把仓库里现有的货、客户欠的钱一次性导进来，之后的账才准。没有历史数据也可以直接进系统。</p>
      <div class="entry-list">
        <div class="entry" @click="go('/inv/stocks')">
          <strong>库存期初</strong>
          <span>每个物料在哪个仓、有多少、成本多少</span>
        </div>
        <div class="entry" @click="go('/fin/arap')">
          <strong>应收应付期初</strong>
          <span>客户欠多少、欠供应商多少，含账龄</span>
        </div>
      </div>
    </div>

    <template #footer>
      <el-button text @click="skip">{{ step === 2 ? '完成' : '以后再说' }}</el-button>
      <el-button v-if="step > 0" @click="step--">上一步</el-button>
      <el-button type="primary" :loading="saving" @click="next">
        {{ step === 2 ? '进入系统' : '下一步' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { materialApi, systemApi, warehouseApi } from '../api'

const visible = ref(false)
const step = ref(0)
const saving = ref(false)
const importing = ref(false)

const warehouse = reactive({ code: '', name: '主仓' })
const materials = ref([{ name: '', unitName: '个', purchasePrice: 0, salePrice: 0 }])

/** 每租户记一次，避免换个账号登录又被向导挡一次 */
function markerKey() {
  let tenant = 'default'
  try {
    tenant = JSON.parse(localStorage.getItem('liteerp_user') || '{}').tenantId || 'default'
  } catch {
    // 用户信息损坏时退回默认，向导最多多弹一次，不影响使用
  }
  return `liteerp.setup.done.${tenant}`
}

async function maybeShow() {
  if (localStorage.getItem(markerKey())) return
  const [mat, wh] = await Promise.all([
    materialApi.page({ page: 1, size: 1, keyword: '' }),
    warehouseApi.page({ page: 1, size: 1, keyword: '' })
  ])
  // 只有"真空白"才弹：已经有主数据的库，不该被当成新装的
  if ((mat?.total || 0) > 0 || (wh?.total || 0) > 0) {
    localStorage.setItem(markerKey(), '1')
    return
  }
  visible.value = true
}

async function next() {
  if (step.value === 0) {
    if (!warehouse.name.trim()) return ElMessage.warning('请先填写仓库名称')
    saving.value = true
    try {
      await warehouseApi.save({
        code: warehouse.code.trim() || undefined,
        name: warehouse.name.trim(),
        status: 1
      })
      step.value = 1
    } finally {
      saving.value = false
    }
    return
  }

  if (step.value === 1) {
    const rows = materials.value.filter((m) => m.name.trim())
    if (!rows.length) return ElMessage.warning('至少录一个物料，或者点"以后再说"跳过')
    saving.value = true
    try {
      for (const [i, row] of rows.entries()) {
        await materialApi.save({
          code: `M${String(i + 1).padStart(3, '0')}`,
          name: row.name.trim(),
          unitName: row.unitName?.trim() || '个',
          purchasePrice: row.purchasePrice,
          salePrice: row.salePrice,
          status: 1
        })
      }
      step.value = 2
    } finally {
      saving.value = false
    }
    return
  }

  finish()
}

function go(path) {
  finish()
  window.location.hash = '#' + path
}

/** 向导只在空账套里出现，这里再确认一次是"我现在就要有数"，不是手滑点错 */
async function importSample() {
  try {
    await ElMessageBox.confirm(
      '会写入 3 个客户、5 个物料，以及 1 张采购入库单和 1 张销售出库单（都已确认，库存与应收应付同步生成）。',
      '导入样例数据',
      { confirmButtonText: '导入', cancelButtonText: '取消', type: 'info' }
    )
  } catch {
    return
  }
  importing.value = true
  try {
    await systemApi.sampleImport()
    ElMessage.success('样例数据已就绪，去「经营看板」看看')
    go('/dashboard')
  } finally {
    importing.value = false
  }
}

function skip() {
  finish()
}

function finish() {
  localStorage.setItem(markerKey(), '1')
  visible.value = false
}

defineExpose({ maybeShow })
</script>

<style scoped>
.sample-box {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  margin-bottom: 18px;
  background: #f5f9ff;
  border: 1px solid #d9ecff;
  border-radius: 8px;
}
.sample-text {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.sample-text strong {
  font-size: 13px;
  color: #303133;
}
.sample-text span {
  font-size: 12px;
  color: #9ca3af;
  line-height: 1.5;
}
.hint {
  color: #6b7280;
  font-size: 13px;
  margin: 0 0 12px;
  line-height: 1.7;
}
.add-row {
  margin-top: 10px;
  width: 100%;
  border-style: dashed;
}
.entry-list {
  display: grid;
  gap: 10px;
}
.entry {
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  padding: 12px 14px;
  cursor: pointer;
  transition: all 0.2s;
}
.entry:hover {
  border-color: #409eff;
  background: #f5f9ff;
}
.entry strong {
  display: block;
  margin-bottom: 4px;
}
.entry span {
  color: #9ca3af;
  font-size: 12px;
}
</style>