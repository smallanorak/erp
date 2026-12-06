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
      <div v-if="isAdmin" class="backup-latest">{{ latestBackupText }}</div>
    </div>

    <div class="card" style="margin-top: 16px">
      <h3 class="section-title">经营日报推送</h3>
      <p class="muted" style="margin-top: 0">
        每天 09:00 把前一天的销售额、毛利、应收与库存余额推到群里。
        企业微信、钉钉、飞书的群机器人都可以直接填 webhook 地址；渠道留「自动识别」即可。
      </p>
      <el-form label-width="120px" style="max-width: 720px">
        <el-form-item label="开启推送">
          <el-switch v-model="form['digest.enabled']" active-value="true" inactive-value="false" />
          <span class="muted" style="margin-left: 12px">关闭时不发，配置保留</span>
        </el-form-item>
        <el-form-item label="推送渠道">
          <el-select v-model="form['digest.channel']" style="width: 180px">
            <el-option label="自动识别" value="auto" />
            <el-option label="企业微信" value="wecom" />
            <el-option label="钉钉" value="dingtalk" />
            <el-option label="飞书" value="feishu" />
            <el-option label="通用 JSON" value="generic" />
          </el-select>
        </el-form-item>
        <el-form-item label="Webhook 地址">
          <el-input
            v-model="form['digest.webhook']"
            placeholder="https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=..."
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :disabled="!can('sys:setting')" :loading="saving" @click="save">
            保存设置
          </el-button>
          <el-button :disabled="!can('sys:setting')" :loading="previewing" @click="previewDigest">
            预览
          </el-button>
          <el-button :disabled="!can('sys:setting')" :loading="testing" @click="sendDigestTest">
            发送测试
          </el-button>
        </el-form-item>
      </el-form>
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

    <div class="card" style="margin-top: 16px">
      <h3 class="section-title">智能助手接入</h3>
      <p class="muted" style="margin-top: 0">
        凭据来自 FAQ 平台：先在平台控制台注册账号，在「接入凭据」里申请 appId / appSecret（明文只显示一次），
        填到这里保存即生效。AppSecret 只存密文，页面只回掩码；改完不用重启。
        下面的话术、缓存、限流、降级都在 ERP 本地生效，命中本地就不再发远程请求。
      </p>
      <el-form label-width="120px" style="max-width: 760px">
        <el-form-item label="启用远程">
          <el-switch v-model="faqForm.enabled" />
          <span class="muted" style="margin-left: 12px">关闭后只走本地话术与降级话术</span>
        </el-form-item>
        <el-form-item label="服务地址">
          <el-input v-model="faqForm.baseUrl" placeholder="如 http://127.0.0.1:8080，结尾不要带斜杠" />
        </el-form-item>
        <el-form-item label="appId">
          <el-input v-model="faqForm.appId" placeholder="平台签发的接入标识，如 faq_x6wn0xuob8cwkmcf" />
        </el-form-item>
        <el-form-item label="appSecret">
          <el-input
            v-model="faqForm.appSecret"
            type="password"
            show-password
            :placeholder="faq.hasSecret ? `已保存 ${faq.appSecretMasked}，留空表示不修改` : '平台只显示一次，粘贴后保存'"
          />
        </el-form-item>
        <el-form-item label="助手标题">
          <el-input v-model="faqForm.title" />
        </el-form-item>
        <el-form-item label="欢迎语">
          <el-input v-model="faqForm.greeting" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="降级话术">
          <el-input
            v-model="faqForm.degradeReply"
            type="textarea"
            :rows="2"
            placeholder="平台连不上时给用户看的话，留空用内置兜底"
          />
        </el-form-item>
        <el-form-item label="缓存与限流">
          <el-input-number v-model="faqForm.cacheTtlSeconds" :min="0" :max="86400" :step="60" />
          <span class="muted" style="margin: 0 12px">秒缓存</span>
          <el-input-number v-model="faqForm.rateLimitPerMinute" :min="0" :max="600" />
          <span class="muted" style="margin-left: 12px">次/人/分钟，0 表示不限</span>
        </el-form-item>
        <el-form-item label="本地话术">
          <el-switch v-model="faqForm.localPhraseEnabled" />
          <span class="muted" style="margin-left: 12px">命中即本地作答，不消耗平台额度</span>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :disabled="!can('sys:setting')" :loading="faqSaving" @click="saveFaqConfig">
            保存配置
          </el-button>
          <el-button :disabled="!can('sys:setting')" :loading="faqTesting" @click="testFaqConfig">
            测试连接
          </el-button>
          <span class="muted" style="margin-left: 12px">{{ faqTestText }}</span>
        </el-form-item>
      </el-form>

      <h3 class="section-title" style="margin-top: 8px">本地话术（命中即本地作答）</h3>
      <el-table :data="phrases" border size="small" empty-text="还没有自定义话术，内置话术已在生效">
        <el-table-column prop="title" label="标题" width="160" />
        <el-table-column prop="keywords" label="关键词（逗号分隔）" min-width="220" />
        <el-table-column prop="answer" label="回复内容" min-width="280" show-overflow-tooltip />
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" align="center">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="!can('sys:setting')" @click="openPhrase(row)">编辑</el-button>
            <el-button link type="danger" :disabled="!can('sys:setting')" @click="removePhrase(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-button style="margin-top: 12px" :disabled="!can('sys:setting')" @click="openPhrase(null)">
        新增话术
      </el-button>
    </div>

    <el-dialog v-model="phraseVisible" :title="phraseForm.id ? '编辑话术' : '新增话术'" width="560px">
      <el-form label-width="96px">
        <el-form-item label="标题">
          <el-input v-model="phraseForm.title" placeholder="如：新增采购订单" />
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="phraseForm.keywords" placeholder="多个用逗号分隔，问题里包含任一个即命中" />
        </el-form-item>
        <el-form-item label="回复内容">
          <el-input v-model="phraseForm.answer" type="textarea" :rows="4" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="phraseForm.sortNo" :min="0" :max="999" />
          <el-switch v-model="phraseForm.enabled" style="margin-left: 16px" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="phraseVisible = false">取消</el-button>
        <el-button type="primary" :loading="phraseSaving" @click="savePhrase">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="digestVisible" title="经营日报预览" width="640px">
      <pre class="digest-preview">{{ digestText }}</pre>
      <template #footer>
        <el-button @click="digestVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { settingApi, systemApi, faqApi } from '../../api'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
const can = (code) => userStore.can(code)
const isAdmin = computed(() => userStore.user?.admin === true)

const form = reactive({})
const plugins = ref([])
const saving = ref(false)
const backingUp = ref(false)
const previewing = ref(false)
const testing = ref(false)
const digestVisible = ref(false)
const digestText = ref('')
const latestBackup = ref(null)

// ---------- 智能助手接入 ----------
const faq = reactive({ hasSecret: false, appSecretMasked: '', source: 'NONE', lastTestMessage: '' })
const faqForm = reactive({
  enabled: false,
  baseUrl: '',
  appId: '',
  appSecret: '',
  title: '智能助手',
  greeting: '',
  degradeReply: '',
  timeoutMs: 8000,
  maxAttempts: 2,
  cacheTtlSeconds: 600,
  rateLimitPerMinute: 20,
  localPhraseEnabled: true
})
const faqSaving = ref(false)
const faqTesting = ref(false)
const faqTestText = ref('')
const phrases = ref([])
const phraseVisible = ref(false)
const phraseSaving = ref(false)
const phraseForm = reactive({ id: null, title: '', keywords: '', answer: '', sortNo: 0, enabled: true })

async function load() {
  const values = await settingApi.all()
  Object.keys(values).forEach((key) => {
    form[key] = key === 'inventory.expiryWarnDays' ? Number(values[key]) : values[key]
  })
  plugins.value = (await settingApi.plugins()) || []
  if (isAdmin.value) {
    latestBackup.value = await systemApi.backupLatest()
  }
  await loadFaq()
}

async function loadFaq() {
  try {
    const config = await faqApi.config()
    Object.assign(faq, {
      hasSecret: config.hasSecret,
      appSecretMasked: config.appSecretMasked,
      source: config.source,
      lastTestMessage: config.lastTestMessage || ''
    })
    Object.assign(faqForm, {
      enabled: config.enabled,
      baseUrl: config.baseUrl || '',
      appId: config.appId || '',
      // 密钥不回显，留空表示沿用
      appSecret: '',
      title: config.title,
      greeting: config.greeting,
      degradeReply: config.degradeReply,
      timeoutMs: config.timeoutMs,
      maxAttempts: config.maxAttempts,
      cacheTtlSeconds: config.cacheTtlSeconds,
      rateLimitPerMinute: config.rateLimitPerMinute,
      localPhraseEnabled: config.localPhraseEnabled
    })
    faqTestText.value = config.lastTestMessage || ''
    phrases.value = (await faqApi.phrases()) || []
  } catch (e) {
    // 没有 sys:setting 权限时读不到，页面对应区域置灰即可，不打断其他设置
    faqTestText.value = '需要「系统设置」权限才能查看接入配置'
  }
}

async function saveFaqConfig() {
  faqSaving.value = true
  try {
    const payload = { ...faqForm }
    // 留空就不传，后端保持原密钥
    if (!payload.appSecret) delete payload.appSecret
    const saved = await faqApi.saveConfig(payload)
    faq.hasSecret = saved.hasSecret
    faq.appSecretMasked = saved.appSecretMasked
    faq.source = saved.source
    faqForm.appSecret = ''
    ElMessage.success('已保存，下一个提问就用新配置')
  } finally {
    faqSaving.value = false
  }
}

async function testFaqConfig() {
  faqTesting.value = true
  try {
    const result = await faqApi.testConfig()
    faqTestText.value = result.ok ? `连接正常，耗时 ${result.costMs} ms` : result.message
    if (result.ok) {
      ElMessage.success('连接正常')
    } else {
      ElMessage.warning(result.message)
    }
  } finally {
    faqTesting.value = false
  }
}

function openPhrase(row) {
  Object.assign(phraseForm, row
    ? { id: row.id, title: row.title, keywords: row.keywords, answer: row.answer, sortNo: row.sortNo, enabled: row.enabled }
    : { id: null, title: '', keywords: '', answer: '', sortNo: 0, enabled: true })
  phraseVisible.value = true
}

async function savePhrase() {
  if (!phraseForm.title.trim() || !phraseForm.keywords.trim() || !phraseForm.answer.trim()) {
    ElMessage.warning('标题、关键词、回复内容都要填')
    return
  }
  phraseSaving.value = true
  try {
    await faqApi.savePhrase({ ...phraseForm })
    phraseVisible.value = false
    phrases.value = (await faqApi.phrases()) || []
    ElMessage.success('话术已保存')
  } finally {
    phraseSaving.value = false
  }
}

async function removePhrase(row) {
  await ElMessageBox.confirm(`删除话术「${row.title}」？`, '提示', { type: 'warning' })
  await faqApi.removePhrase(row.id)
  phrases.value = (await faqApi.phrases()) || []
  ElMessage.success('已删除')
}

const latestBackupText = computed(() => {
  const info = latestBackup.value
  if (!info || !info.found) {
    return '服务器上还没有备份包。用 scripts/backup.py 放到 backups/ 目录后，这里会显示时间。'
  }
  const mb = (info.sizeBytes / 1024 / 1024).toFixed(1)
  return `最近一次：${info.modifiedAt?.replace('T', ' ').slice(0, 16)} · ${mb} MB · ${info.fileName}`
})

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

async function previewDigest() {
  previewing.value = true
  try {
    const data = await settingApi.digestPreview()
    digestText.value = data.content
    digestVisible.value = true
  } finally {
    previewing.value = false
  }
}

async function sendDigestTest() {
  testing.value = true
  try {
    const data = await settingApi.digestTest()
    const channel = { wecom: '企业微信', dingtalk: '钉钉', feishu: '飞书', generic: '通用 JSON' }[data.channel] || data.channel
    ElMessage.success(`已发送到${channel}，去群里看一眼`)
  } finally {
    testing.value = false
  }
}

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

.digest-preview {
  margin: 0;
  padding: 12px 14px;
  background: #f7f8fa;
  border-radius: 6px;
  font-size: 13px;
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
}

.backup-latest {
  margin-top: 12px;
  font-size: 13px;
  color: #6b7280;
}
</style>