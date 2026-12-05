<template>
  <div class="page">
    <div class="card">
      <h3 class="section-title">公司信息（用于单据打印抬头）</h3>
      <el-form label-width="120px" style="max-width: 620px">
        <el-form-item label="公司名称">
          <el-input v-model="form['company.name']" placeholder="打印在单据顶部" />
        </el-form-item>
        <el-form-item label="公司地址">
          <el-input v-model="form['company.address']" />
        </el-form-item>
        <el-form-item label="联系电话">
          <el-input v-model="form['company.phone']" />
        </el-form-item>
        <el-form-item label="打印页脚">
          <el-input v-model="form['print.footer']" placeholder="如：本单据由 LiteERP 生成" />
        </el-form-item>
        <el-form-item label="效期预警天数">
          <el-input-number v-model="form['inventory.expiryWarnDays']" :min="1" :max="365" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :disabled="!can('sys:setting')" :loading="saving" @click="save">
            保存设置
          </el-button>
          <span class="muted" style="margin-left: 12px">改公司名不需要重新发版</span>
        </el-form-item>
      </el-form>
    </div>

    <div class="card" style="margin-top: 16px">
      <h3 class="section-title">数据备份</h3>
      <p class="muted" style="margin-top: 0">
        下载的是一个 zip：里面是 manifest.json（结构版本 + 关键表行数）和库文件。
        恢复请用命令行 <code>python scripts/restore.py</code>——它会在覆盖前检查端口是否被占用。
      </p>
      <el-button :disabled="!isAdmin" :loading="backingUp" @click="downloadBackup">
        下载备份包
      </el-button>
      <span class="muted" style="margin-left: 12px">只有管理员能下载：包里等同整库数据</span>
    </div>

    <div class="card" style="margin-top: 16px">
      <h3 class="section-title">已加载插件</h3>
      <el-table :data="plugins" border size="small" empty-text="未加载任何插件（核心功能不依赖插件）">
        <el-table-column prop="name" label="插件" min-width="220" />
        <el-table-column prop="order" label="执行顺序" width="110" align="center" />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
              {{ row.enabled ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
      <p class="muted" style="margin-top: 10px">
        扩展方式：实现 <code>ErpPlugin</code> 并声明为 Spring Bean，就能在单据确认/红冲后收到事件，
        不需要改主流程代码。
      </p>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { settingApi, systemApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)
const isAdmin = computed(() => userStore.user?.admin === true)

const form = reactive({})
const plugins = ref([])
const saving = ref(false)
const backingUp = ref(false)

async function load() {
  const values = await settingApi.all()
  Object.keys(values).forEach((key) => {
    form[key] = key === 'inventory.expiryWarnDays' ? Number(values[key]) : values[key]
  })
  plugins.value = (await settingApi.plugins()) || []
}

async function save() {
  saving.value = true
  try {
    const payload = {}
    Object.keys(form).forEach((key) => {
      payload[key] = form[key] === null || form[key] === undefined ? '' : String(form[key])
    })
    await settingApi.save(payload)
    ElMessage.success('设置已保存')
  } finally {
    saving.value = false
  }
}

onMounted(load)

async function downloadBackup() {
  backingUp.value = true
  try {
    const res = await systemApi.backup()
    // 后端出错时返回的是 JSON，不能盲目当 zip 存下来
    const type = res.headers?.['content-type'] || ''
    if (type.includes('application/json')) {
      const text = await new Response(res.data).text()
      const msg = JSON.parse(text).msg || '备份失败'
      ElMessage.error(msg)
      return
    }
    const url = URL.createObjectURL(res.data)
    const a = document.createElement('a')
    const stamp = new Date().toISOString().slice(0, 19).replace(/[-:T]/g, '')
    a.href = url
    a.download = `liteerp-backup-${stamp}.zip`
    a.click()
    URL.revokeObjectURL(url)
    ElMessage.success('备份已下载，建议再拷一份到别的机器')
  } catch (e) {
    ElMessage.error('备份失败：' + (e?.message || e))
  } finally {
    backingUp.value = false
  }
}
</script>

<style scoped>
.section-title {
  margin: 0 0 16px;
  font-size: 15px;
  font-weight: 600;
}
</style>