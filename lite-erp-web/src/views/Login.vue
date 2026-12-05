<template>
  <div class="login-wrapper">
    <div class="login-card">
      <div class="brand">
        <div class="logo">LE</div>
        <div>
          <h1>LiteERP</h1>
          <p class="muted">中小企业轻量进销存 · 开源</p>
        </div>
      </div>

      <el-form :model="form" :rules="rules" ref="formRef" @submit.prevent="submit" label-position="top">
        <el-form-item label="账号" prop="username">
          <el-input v-model="form.username" size="large" placeholder="admin" autocomplete="username" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            size="large"
            type="password"
            show-password
            placeholder="请输入密码"
            autocomplete="current-password"
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-form-item label="账套编码（单账套可留空）">
          <el-input v-model="form.tenantCode" size="large" placeholder="demo" clearable />
        </el-form-item>
        <el-button type="primary" size="large" style="width: 100%" :loading="loading" @click="submit">
          登 录
        </el-button>
      </el-form>

      <div class="tip muted">
        同一套系统服务多家公司时，同名账号需要填写账套编码区分。
      </div>
    </div>

    <!-- 首次登录强制改密：初始管理员用默认或随机口令时出现，不保存就不让进 -->
    <el-dialog
      v-model="pwdVisible"
      title="首次登录，请设置新密码"
      width="420px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :show-close="false"
    >
      <p class="muted" style="margin-top: 0">
        当前使用的是初始口令，为了账套安全，请先改成只有你知道的密码。
      </p>
      <el-form :model="pwdForm" :rules="pwdRules" ref="pwdFormRef" label-position="top">
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="至少 8 位" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirm">
          <el-input v-model="pwdForm.confirm" type="password" show-password placeholder="再输入一次" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button type="primary" :loading="pwdSaving" @click="savePassword">保存并进入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useUserStore } from '../stores/user'
import { authApi } from '../api'
import { ElMessage } from 'element-plus'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const formRef = ref()
const loading = ref(false)
// 不再预填 admin/admin123：把默认口令印在输入框里，等于把"没改密码"变成常态
const form = reactive({ username: '', password: '', tenantCode: '' })
const rules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const pwdVisible = ref(false)
const pwdSaving = ref(false)
const pwdFormRef = ref()
const pwdForm = reactive({ newPassword: '', confirm: '' })
const pwdRules = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 8, message: '至少 8 位', trigger: 'blur' }
  ],
  confirm: [
    { required: true, message: '请再输入一次', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== pwdForm.newPassword) callback(new Error('两次输入不一致'))
        else callback()
      },
      trigger: 'blur'
    }
  ]
}

function enter() {
  router.replace(route.query.redirect || '/dashboard')
}

async function submit() {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    loading.value = true
    try {
      const data = await userStore.login({
        username: form.username.trim(),
        password: form.password,
        tenantCode: form.tenantCode.trim() || undefined
      })
      if (data.user?.mustChangePassword) {
        pwdVisible.value = true
        return
      }
      ElMessage.success('登录成功')
      enter()
    } catch (e) {
      // 错误提示已由拦截器统一处理
    } finally {
      loading.value = false
    }
  })
}

async function savePassword() {
  if (!pwdFormRef.value) return
  await pwdFormRef.value.validate(async (valid) => {
    if (!valid) return
    pwdSaving.value = true
    try {
      await authApi.changePassword({
        oldPassword: form.password,
        newPassword: pwdForm.newPassword
      })
      userStore.markPasswordChanged()
      pwdVisible.value = false
      ElMessage.success('密码已更新')
      enter()
    } finally {
      pwdSaving.value = false
    }
  })
}
</script>

<style scoped>
.login-wrapper {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #eef4ff 0%, #f7f9fc 45%, #e9eef7 100%);
}

.login-card {
  width: 380px;
  background: #fff;
  border-radius: 14px;
  padding: 32px 30px 24px;
  box-shadow: 0 18px 48px rgba(31, 111, 235, 0.12);
}

.brand {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 24px;
}

.logo {
  width: 46px;
  height: 46px;
  border-radius: 12px;
  background: var(--lite-primary);
  color: #fff;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  letter-spacing: 1px;
}

h1 {
  margin: 0;
  font-size: 20px;
}

.tip {
  margin-top: 18px;
  line-height: 1.6;
}
</style>