<template>
  <div class="page">
    <div class="page-toolbar">
      <el-input v-model="keyword" placeholder="账号 / 模块 / 动作 / 对象" clearable style="width: 240px"
        @keyup.enter="reload" @clear="reload" />
      <el-select v-model="successFilter" style="width: 130px" @change="reload">
        <el-option label="全部结果" value="" />
        <el-option label="成功" value="1" />
        <el-option label="失败" value="0" />
      </el-select>
      <el-button @click="reload">查询</el-button>
    </div>

    <div class="card">
      <el-table :data="rows" v-loading="loading" stripe border>
        <el-table-column prop="createdAt" label="时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="username" label="账号" width="120" />
        <el-table-column prop="module" label="模块" width="110" />
        <el-table-column prop="action" label="动作" width="150" />
        <el-table-column prop="target" label="对象" min-width="200" show-overflow-tooltip />
        <el-table-column prop="requestUri" label="请求地址" min-width="180" show-overflow-tooltip />
        <el-table-column prop="requestIp" label="IP" width="130" />
        <el-table-column label="结果" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.success === 1 ? 'success' : 'danger'" size="small">
              {{ row.success === 1 ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="costMs" label="耗时(ms)" width="100" align="right" />
        <el-table-column prop="errorMsg" label="错误信息" min-width="180" show-overflow-tooltip />
      </el-table>

      <el-pagination class="pager" layout="total, sizes, prev, pager, next" :total="total"
        :current-page="query.page" :page-size="query.size" :page-sizes="[20, 50, 100]"
        @size-change="(s) => { query.size = s; query.page = 1; load() }"
        @current-change="(p) => { query.page = p; load() }" />
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import request from '../../api/request'
import { formatTime } from '../../utils/format'

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const keyword = ref('')
const successFilter = ref('')
const query = reactive({ page: 1, size: 20 })

async function load() {
  loading.value = true
  try {
    const params = { ...query, keyword: keyword.value, success: successFilter.value }
    const data = await request.get('/system/audit', { params })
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

onMounted(load)
</script>

<style scoped>
.pager {
  margin-top: 14px;
  justify-content: flex-end;
  display: flex;
}
</style>
