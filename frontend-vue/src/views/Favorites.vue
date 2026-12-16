<template>
  <div class="page">
    <h2 class="page-title">我的收藏</h2>
    <div class="page-sub">收藏的公告会作为隐式画像的重要信号参与推荐</div>

    <div v-loading="loading">
      <div v-if="list.length" class="notice-grid">
        <div v-for="n in list" :key="n.id" class="notice-card">
          <span class="soft-tag">{{ n.category }}</span>
          <h3 @click="open(n)">{{ n.title }}</h3>
          <div class="notice-summary">{{ n.summary || n.content }}</div>
          <div class="notice-meta">
            <span>浏览 {{ n.viewCount || 0 }}</span>
            <span>{{ n.createdAt }}</span>
          </div>
          <el-button size="small" type="danger" plain @click="remove(n)">取消收藏</el-button>
        </div>
      </div>
      <el-empty v-else description="还没有收藏任何公告" />
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../api'

const router = useRouter()
const list = ref([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    list.value = await api.favorites()
  } finally {
    loading.value = false
  }
}
function open(n) {
  router.push(`/notices/${n.id}`)
}
async function remove(n) {
  await api.favorite(n.id)
  ElMessage.success('已取消收藏')
  load()
}

onMounted(load)
</script>
