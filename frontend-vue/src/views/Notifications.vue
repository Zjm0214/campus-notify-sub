<template>
  <div class="page">
    <h2 class="page-title">消息通知</h2>
    <div class="page-sub">站内通知 + 邮件双渠道；免打扰时段自动顺延，多条消息自动合并</div>

    <div v-loading="loading">
      <div v-if="list.length" class="panel" style="display: flex; flex-direction: column; gap: 12px">
        <div
          v-for="n in list"
          :key="n.id"
          style="border-bottom: 1px solid var(--border); padding-bottom: 12px; cursor: pointer"
          @click="open(n)"
        >
          <div class="flex-between">
            <strong :style="{ color: n.read ? '#6b7280' : '#1f2937' }">{{ n.title }}</strong>
            <span class="muted">{{ n.createdAt }}</span>
          </div>
          <div style="white-space: pre-line; color: #4b5563; font-size: 13px; margin-top: 6px">{{ n.content }}</div>
          <el-tag v-if="!n.read" size="small" type="danger" effect="plain" style="margin-top: 6px">未读</el-tag>
        </div>
      </div>
      <el-empty v-else description="暂无消息" />
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api'

const router = useRouter()
const list = ref([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    list.value = await api.notifications()
  } finally {
    loading.value = false
  }
}
async function open(n) {
  if (!n.read) {
    await api.readNotification(n.id)
  }
  if (n.noticeId) {
    router.push(`/notices/${n.noticeId}`)
  } else {
    load()
  }
}

onMounted(load)
</script>
