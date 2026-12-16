<template>
  <div class="login-wrap">
    <div class="login-card">
      <div class="login-head">
        <div class="logo">CN</div>
        <h1>校园信息智能订阅系统</h1>
        <p>AI 分类 · 智能推荐 · 精准推送</p>
      </div>

      <el-form :model="form" label-position="top" @keyup.enter="submit">
        <el-form-item label="用户名">
          <el-input v-model="form.username" size="large" placeholder="请输入用户名" :prefix-icon="User" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password size="large" placeholder="请输入密码" :prefix-icon="Lock" />
        </el-form-item>
        <el-button type="primary" size="large" style="width: 100%" :loading="loading" @click="submit">
          登 录
        </el-button>
      </el-form>

      <div v-if="isDev" class="quick">
        <span class="muted">开发环境演示账号（密码均为 123456）：</span>
        <div class="quick-row">
          <el-button size="small" @click="fill('student')">学生</el-button>
          <el-button size="small" @click="fill('publisher')">发布员</el-button>
          <el-button size="small" @click="fill('admin')">管理员</el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { User, Lock } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'

const route = useRoute()
const router = useRouter()
const store = useUserStore()
const loading = ref(false)
const isDev = import.meta.env.DEV
const form = reactive({ username: '', password: '' })

function fill(name) {
  form.username = name
  form.password = '123456'
}

async function submit() {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入用户名和密码')
    return
  }
  loading.value = true
  try {
    await store.login({ ...form })
    ElMessage.success('登录成功')
    router.push(route.query.redirect || (store.isStudent ? '/recommend' : '/notices'))
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-wrap {
  height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: radial-gradient(circle at 15% 20%, #2f6bff 0%, transparent 42%),
    radial-gradient(circle at 85% 80%, #00c2b8 0%, transparent 45%),
    linear-gradient(135deg, #0b1530 0%, #16264a 100%);
}
.login-card {
  width: 400px;
  background: rgba(255, 255, 255, 0.97);
  border-radius: 18px;
  padding: 34px 34px 26px;
  box-shadow: 0 24px 60px rgba(0, 0, 0, 0.35);
}
.login-head {
  text-align: center;
  margin-bottom: 22px;
}
.logo {
  width: 54px;
  height: 54px;
  margin: 0 auto 12px;
  border-radius: 14px;
  background: linear-gradient(135deg, #2f6bff, #38bdf8);
  color: #fff;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
  letter-spacing: 1px;
}
.login-head h1 {
  font-size: 20px;
  margin: 0 0 6px;
}
.login-head p {
  color: #7b8794;
  font-size: 13px;
  margin: 0;
}
.quick {
  margin-top: 18px;
  border-top: 1px dashed #e5e9f2;
  padding-top: 14px;
}
.quick-row {
  margin-top: 8px;
  display: flex;
  gap: 8px;
}
</style>
