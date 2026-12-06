<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="keyword" placeholder="账号 / 姓名" clearable style="width: 220px"
        @keyup.enter="reload" @clear="reload" />
      <el-button @click="reload">查询</el-button>
      <div class="spacer"></div>
      <el-button type="primary" @click="openCreate"><el-icon><Plus /></el-icon>新增用户</el-button>
    </div>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="username" label="账号" width="150" />
        <el-table-column prop="realName" label="姓名" width="130" />
        <el-table-column prop="phone" label="手机号" width="150" />
        <el-table-column prop="email" label="邮箱" min-width="180" />
        <el-table-column label="角色" min-width="180">
          <template #default="{ row }">
            <el-tag v-for="name in row.roleNames" :key="name" size="small" style="margin-right: 6px">
              {{ name }}
            </el-tag>
            <span v-if="!row.roleNames?.length" class="muted">未分配</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="warning" @click="resetPassword(row)">重置密码</el-button>
            <el-popconfirm title="确认删除该用户？" @confirm="remove(row)">
              <template #reference><el-button link type="danger">删除</el-button></template>
            </el-popconfirm>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination class="pager" layout="total, sizes, prev, pager, next" :total="total"
        :current-page="query.page" :page-size="query.size" :page-sizes="[20, 50, 100]"
        @size-change="(s) => { query.size = s; query.page = 1; load() }"
        @current-change="(p) => { query.page = p; load() }" />
    </div>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑用户' : '新增用户'" width="520px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="账号" required>
          <el-input v-model="form.username" :disabled="!!form.id" placeholder="3-32 位字母数字" />
        </el-form-item>
        <el-form-item :label="form.id ? '重置密码' : '初始密码'">
          <el-input v-model="form.password" type="password" show-password
            :placeholder="form.id ? '留空表示不修改' : '留空默认 123456'" />
        </el-form-item>
        <el-form-item label="姓名" required>
          <el-input v-model="form.realName" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="form.phone" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="form.email" />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple style="width: 100%">
            <el-option v-for="r in roles" :key="r.id" :label="r.name" :value="r.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
          <div class="form-hint">停用后该账号名下的审批待办会自动移交，避免单据卡在无人可批的节点</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { systemApi } from '../../api'
import { formatTime } from '../../utils/format'

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const keyword = ref('')
const query = reactive({ page: 1, size: 20, keyword: '' })
const roles = ref([])

const dialogVisible = ref(false)
const form = reactive({ id: null, username: '', password: '', realName: '', phone: '', email: '', roleIds: [], status: 1 })

function blankForm() {
  return { id: null, username: '', password: '', realName: '', phone: '', email: '', roleIds: [], status: 1 }
}

async function load() {
  loading.value = true
  try {
    const data = await systemApi.users({ ...query })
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

function openCreate() {
  Object.assign(form, blankForm())
  dialogVisible.value = true
}

function openEdit(row) {
  Object.assign(form, { ...row, password: '' })
  dialogVisible.value = true
}

async function save() {
  if (!form.username || !form.realName) return ElMessage.warning('请填写账号与姓名')
  saving.value = true
  try {
    await systemApi.saveUser({ ...form })
    ElMessage.success('保存成功')
    dialogVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function resetPassword(row) {
  const { value } = await ElMessageBox.prompt('输入新密码（留空则重置为 123456）', '重置密码', {
    inputPlaceholder: '新密码',
    inputValue: ''
  })
  await systemApi.resetPassword(row.id, value || '')
  ElMessage.success('密码已重置')
}

async function remove(row) {
  await systemApi.deleteUser(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(async () => {
  load()
  roles.value = await systemApi.roles()
})
</script>

<style scoped>
.pager {
  margin-top: 14px;
  justify-content: flex-end;
  display: flex;
}

.form-hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
  margin-top: 4px;
}
</style>