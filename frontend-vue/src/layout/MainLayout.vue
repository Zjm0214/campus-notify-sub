<template>
  <el-container style="height: 100vh">
    <el-aside width="220px" class="layout-aside">
      <div class="brand">
        <span class="dot"></span>
        <span>校园智能订阅</span>
      </div>
      <el-menu
        :default-active="activeMenu"
        router
        background-color="transparent"
        text-color="#c9d6f5"
        active-text-color="#ffffff"
        style="border-right: none; margin-top: 8px"
      >
        <template v-if="store.isStudent">
          <el-menu-item index="/recommend"><el-icon><MagicStick /></el-icon>为你推荐</el-menu-item>
          <el-menu-item index="/notices"><el-icon><Bell /></el-icon>公告中心</el-menu-item>
          <el-menu-item index="/search"><el-icon><Search /></el-icon>语义搜索</el-menu-item>
          <el-menu-item index="/favorites"><el-icon><Star /></el-icon>我的收藏</el-menu-item>
          <el-menu-item index="/subscription"><el-icon><Setting /></el-icon>订阅设置</el-menu-item>
          <el-menu-item index="/notifications"><el-icon><Message /></el-icon>消息通知</el-menu-item>
        </template>

        <template v-else>
          <el-menu-item index="/notices"><el-icon><Document /></el-icon>公告管理</el-menu-item>
          <el-menu-item index="/notices/new"><el-icon><EditPen /></el-icon>发布公告</el-menu-item>
          <el-menu-item index="/subscription"><el-icon><Setting /></el-icon>订阅设置</el-menu-item>
          <el-menu-item index="/notifications"><el-icon><Message /></el-icon>消息通知</el-menu-item>
          <el-menu-item v-if="store.isAdmin" index="/admin"><el-icon><Checked /></el-icon>审核与管理</el-menu-item>
        </template>

        <el-menu-item index="/dashboard"><el-icon><DataAnalysis /></el-icon>可视化大屏</el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="layout-header">
        <div class="flex-between" style="width: 100%">
          <div style="font-weight: 600">{{ route.meta.title || '校园信息智能订阅系统' }}</div>
          <div style="display: flex; align-items: center; gap: 12px">
            <span class="role-chip">{{ roleText }}</span>
            <span>{{ store.user?.realName }}（{{ store.user?.username }}）</span>
            <el-button text type="danger" @click="logout">退出</el-button>
          </div>
        </div>
      </el-header>
      <el-main style="padding: 0; background: var(--bg)">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '../stores/user'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const activeMenu = computed(() => {
  if (route.path.startsWith('/notices/') && route.path !== '/notices/new') {
    return '/notices'
  }
  return route.path
})

const roleText = computed(() => ({
  STUDENT: '学生',
  PUBLISHER: '发布员',
  ADMIN: '管理员'
}[store.role] || '访客'))

function logout() {
  store.logout()
  router.push('/login')
}
</script>
