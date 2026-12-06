<template>
  <div class="page">
    <!--
      权限降级：路由只校验 menu:staff，真正的数据接口分两级——
      部门树要 sys:dept / sys:employee，员工列表只要 sys:employee。
      自建角色容易出现"能进页面但没有 sys:employee"，直接调接口就是 403，
      所以这里按权限裁剪区域，不放开后端鉴权。
    -->
    <el-alert v-if="canTree && !canList" class="scope-tip" type="info" :closable="false" show-icon
      title="当前账号只能查看部门结构"
      description="员工档案列表需要「员工档案」权限（sys:employee）。如需查看同事档案或维护人员，请联系管理员在角色里勾选该权限。" />

    <el-row v-if="canTree" :gutter="12">
      <!-- 部门树：主管只看到自己的部门子树（后端按数据范围返回） -->
      <el-col :span="canList ? 6 : 24">
        <div class="card tree-card">
          <div class="tree-head">
            <span class="tree-title">组织架构</span>
            <el-button v-if="can('sys:dept')" link type="primary" @click="openDept(null)">
              <el-icon><Plus /></el-icon>根部门
            </el-button>
          </div>
          <el-tree :data="tree" node-key="id" default-expand-all highlight-current
            :expand-on-click-node="false" :props="{ label: 'name', children: 'children' }"
            @node-click="onDeptClick">
            <template #default="{ data }">
              <div class="tree-node">
                <span class="node-name">{{ data.name }}</span>
                <span class="node-actions" v-if="can('sys:dept')">
                  <el-button link size="small" @click.stop="openDept(data, true)">子部门</el-button>
                  <el-button link size="small" @click.stop="openDept(data)">编辑</el-button>
                  <el-popconfirm title="删除后不可恢复，确认删除该部门？" @confirm="removeDept(data)">
                    <template #reference>
                      <el-button link size="small" type="danger" @click.stop>删除</el-button>
                    </template>
                  </el-popconfirm>
                </span>
              </div>
            </template>
          </el-tree>
          <el-empty v-if="!tree.length" description="还没有部门" :image-size="60" />
        </div>
      </el-col>

      <el-col v-if="canList" :span="18">
        <div class="page-toolbar">
          <el-input v-model="keyword" placeholder="姓名 / 工号 / 手机号" clearable style="width: 220px"
            @keyup.enter="reload" @clear="reload" />
          <el-button @click="reload">查询</el-button>
          <el-tag v-if="selectedDept" closable type="info" @close="clearDept">
            {{ selectedDept.name }}
          </el-tag>
          <div class="spacer"></div>
          <el-button @click="openMyProfile">我的资料</el-button>
          <el-button v-if="can('sys:employee')" type="primary" @click="openEmployee()">
            <el-icon><Plus /></el-icon>新增员工
          </el-button>
        </div>

        <div class="card">
          <el-table :data="rows" v-loading="loading" stripe border>
            <el-table-column prop="empNo" label="工号" width="110" />
            <el-table-column prop="name" label="姓名" width="110" />
            <el-table-column prop="deptName" label="部门" width="130" />
            <el-table-column prop="position" label="岗位" width="120" />
            <el-table-column prop="phone" label="手机号" width="130" />
            <el-table-column prop="email" label="邮箱" min-width="160" show-overflow-tooltip />
            <el-table-column prop="username" label="登录账号" width="120">
              <template #default="{ row }">
                <span v-if="row.username">{{ row.username }}</span>
                <span v-else class="muted">未绑定</span>
              </template>
            </el-table-column>
            <el-table-column prop="hireDate" label="入职日期" width="120" />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                  {{ row.status === 1 ? '在职' : '离职' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openEmployee(row)">编辑</el-button>
                <el-popconfirm title="确认删除该员工档案？" @confirm="removeEmployee(row)">
                  <template #reference><el-button link type="danger">删除</el-button></template>
                </el-popconfirm>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination class="pager" layout="total, sizes, prev, pager, next" :total="total"
            :current-page="query.page" :page-size="query.size"
            @current-change="(p) => { query.page = p; load() }" />
        </div>
      </el-col>
    </el-row>

    <div v-if="!canTree" class="card">
      <el-empty description="当前账号没有查看组织架构的权限" :image-size="80">
        <el-button type="primary" @click="openMyProfile">查看我的资料</el-button>
      </el-empty>
    </div>

    <!-- 部门编辑 -->
    <el-dialog v-model="deptVisible" :title="deptForm.id ? '编辑部门' : '新增部门'" width="480px">
      <el-form :model="deptForm" label-width="90px">
        <el-form-item label="上级部门">
          <el-select v-model="deptForm.parentId" clearable placeholder="不选表示根部门" style="width: 100%">
            <el-option v-for="d in flatDepts" :key="d.id" :label="d.name" :value="d.id"
              :disabled="deptForm.id === d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="部门编码" required>
          <el-input v-model="deptForm.code" placeholder="如 CG / HQ" />
        </el-form-item>
        <el-form-item label="部门名称" required>
          <el-input v-model="deptForm.name" />
        </el-form-item>
        <el-form-item label="负责人">
          <el-select v-model="deptForm.leaderUserId" clearable filterable
            placeholder="决定“部门主管”节点的审批人" style="width: 100%">
            <el-option v-for="u in users" :key="u.id" :label="`${u.realName}（${u.username}）`" :value="u.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="deptForm.sortNo" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="deptForm.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="deptForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deptVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveDept">保存</el-button>
      </template>
    </el-dialog>

    <!-- 员工档案 -->
    <el-dialog v-model="empVisible" :title="empForm.id ? '编辑员工' : '新增员工'" width="560px">
      <el-form :model="empForm" label-width="90px">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="工号">
              <el-input v-model="empForm.empNo" :disabled="!!empForm.id" placeholder="留空自动生成" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="姓名" required>
              <el-input v-model="empForm.name" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="部门">
              <el-select v-model="empForm.deptId" clearable style="width: 100%">
                <el-option v-for="d in flatDepts" :key="d.id" :label="d.name" :value="d.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="岗位">
              <el-input v-model="empForm.position" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="手机号">
              <el-input v-model="empForm.phone" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="邮箱">
              <el-input v-model="empForm.email" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="登录账号">
              <el-select v-model="empForm.userId" clearable filterable style="width: 100%"
                placeholder="绑定后可审批">
                <el-option v-for="u in users" :key="u.id" :label="`${u.realName}（${u.username}）`" :value="u.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="入职日期">
              <el-date-picker v-model="empForm.hireDate" type="date" value-format="YYYY-MM-DD"
                style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="在职">
              <el-switch v-model="empForm.status" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="备注">
              <el-input v-model="empForm.remark" type="textarea" :rows="2" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="empVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEmployee">保存</el-button>
      </template>
    </el-dialog>

    <!-- 个人资料：普通员工只有这一条自助通道，部门/岗位由主管维护 -->
    <el-dialog v-model="myVisible" title="我的资料" width="460px">
      <el-descriptions v-if="myProfile" :column="1" border size="small">
        <el-descriptions-item label="工号">{{ myProfile.empNo }}</el-descriptions-item>
        <el-descriptions-item label="姓名">{{ myProfile.name }}</el-descriptions-item>
        <el-descriptions-item label="部门">{{ myProfile.deptName }}</el-descriptions-item>
        <el-descriptions-item label="岗位">{{ myProfile.position }}</el-descriptions-item>
      </el-descriptions>
      <el-form :model="myForm" label-width="80px" style="margin-top: 12px">
        <el-form-item label="手机号">
          <el-input v-model="myForm.phone" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="myForm.email" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="myForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <el-empty v-if="!myProfile" description="当前账号未绑定员工档案，请联系主管" :image-size="60" />
      <template #footer>
        <el-button @click="myVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="!myProfile" @click="saveMyProfile">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { orgApi } from '../../api'
import { useUserStore } from '../../stores/user'

const { can } = useUserStore()

// 部门树两个接口接受 sys:dept / sys:employee 任一，员工列表只认 sys:employee
const canTree = computed(() => can('sys:dept') || can('sys:employee'))
const canList = computed(() => can('sys:employee'))

const tree = ref([])
const flatDepts = ref([])
const users = ref([])
const selectedDept = ref(null)

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const keyword = ref('')
const query = reactive({ page: 1, size: 20 })

const deptVisible = ref(false)
const deptForm = reactive({ id: null, parentId: null, code: '', name: '', leaderUserId: null, sortNo: 0, status: 1, remark: '' })

const empVisible = ref(false)
const empForm = reactive({
  id: null, empNo: '', name: '', gender: '', phone: '', email: '',
  deptId: null, position: '', userId: null, hireDate: '', status: 1, remark: ''
})

const myVisible = ref(false)
const myProfile = ref(null)
const myForm = reactive({ phone: '', email: '', remark: '' })

async function loadTree() {
  const [t, list] = await Promise.all([orgApi.deptTree(), orgApi.depts()])
  tree.value = t || []
  flatDepts.value = list || []
}

async function load() {
  loading.value = true
  try {
    const data = await orgApi.employees({
      ...query,
      keyword: keyword.value,
      deptId: selectedDept.value?.id
    })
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

function onDeptClick(data) {
  selectedDept.value = data
  reload()
}

function clearDept() {
  selectedDept.value = null
  reload()
}

function openDept(row, asChild = false) {
  Object.assign(deptForm, {
    id: row?.id || null,
    parentId: asChild ? row.id : row?.parentId || null,
    code: row?.code || '',
    name: asChild ? '' : row?.name || '',
    leaderUserId: row?.leaderUserId || null,
    sortNo: row?.sortNo ?? 0,
    status: row?.status ?? 1,
    remark: row?.remark || ''
  })
  deptVisible.value = true
}

async function saveDept() {
  if (!deptForm.code.trim() || !deptForm.name.trim()) {
    ElMessage.warning('部门编码与名称必填')
    return
  }
  saving.value = true
  try {
    await orgApi.saveDept({ ...deptForm })
    ElMessage.success('已保存')
    deptVisible.value = false
    await loadTree()
    load()
  } finally {
    saving.value = false
  }
}

async function removeDept(row) {
  await orgApi.removeDept(row.id)
  ElMessage.success('已删除')
  if (selectedDept.value?.id === row.id) selectedDept.value = null
  await loadTree()
  load()
}

function openEmployee(row) {
  Object.assign(empForm, row ? { ...row } : {
    id: null, empNo: '', name: '', gender: '', phone: '', email: '',
    deptId: selectedDept.value?.id || null, position: '', userId: null,
    hireDate: '', status: 1, remark: ''
  })
  empVisible.value = true
}

async function saveEmployee() {
  if (!empForm.name.trim()) {
    ElMessage.warning('姓名必填')
    return
  }
  saving.value = true
  try {
    await orgApi.saveEmployee({ ...empForm })
    ElMessage.success('已保存')
    empVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function removeEmployee(row) {
  await orgApi.removeEmployee(row.id)
  ElMessage.success('已删除')
  load()
}

async function openMyProfile() {
  myVisible.value = true
  myProfile.value = await orgApi.myProfile()
  if (myProfile.value) {
    Object.assign(myForm, {
      phone: myProfile.value.phone || '',
      email: myProfile.value.email || '',
      remark: myProfile.value.remark || ''
    })
  }
}

async function saveMyProfile() {
  saving.value = true
  try {
    await orgApi.saveMyProfile({ ...myForm })
    ElMessage.success('已保存')
    myVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  if (!canTree.value) return
  await loadTree()
  // 人员下拉只服务两处：部门负责人（sys:dept）、员工绑定账号（sys:employee）。
  // 两个权限都没有的人不请求，否则接口按权限返回 403，页面上白弹一个错误框。
  if (can('sys:dept') || canList.value) {
    users.value = await orgApi.userOptions({})
  }
  if (canList.value) {
    load()
  }
})
</script>

<style scoped>
.scope-tip {
  margin-bottom: 12px;
}

.tree-card {
  min-height: 520px;
}

.tree-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 8px;
  border-bottom: 1px solid #eef0f4;
  margin-bottom: 8px;
}

.tree-title {
  font-weight: 600;
}

.tree-node {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding-right: 4px;
}

.node-name {
  font-size: 13px;
}

.node-actions {
  opacity: 0;
  transition: opacity 0.15s;
}

.tree-node:hover .node-actions {
  opacity: 1;
}

.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>