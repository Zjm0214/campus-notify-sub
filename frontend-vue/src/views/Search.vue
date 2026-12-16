<template>
  <div class="page">
    <h2 class="page-title">自然语言语义搜索</h2>
    <div class="page-sub">输入一句话描述你想找的内容，例如“最近有什么计算机相关的讲座”</div>

    <div class="toolbar">
      <el-input
        v-model="query"
        size="large"
        style="max-width: 560px"
        placeholder="用自然语言描述你想找的公告"
        clearable
        @keyup.enter="doSearch"
      />
      <el-button type="primary" size="large" :loading="loading" @click="doSearch">搜索</el-button>
    </div>

    <div v-loading="loading">
      <div v-if="searched && !list.length" class="empty">没有找到相关公告，换个说法试试</div>
      <div v-if="list.length" class="notice-grid">
        <div v-for="n in list" :key="n.id" class="notice-card" @click="open(n)">
          <span class="soft-tag">{{ n.category }}</span>
          <h3>{{ n.title }}</h3>
          <div class="notice-summary">{{ n.summary || n.content }}</div>
          <div class="notice-meta">
            <span>浏览 {{ n.viewCount || 0 }}</span>
            <span v-if="n.deadline">截止 {{ n.deadline }}</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api'

const router = useRouter()
const query = ref('')
const list = ref([])
const loading = ref(false)
const searched = ref(false)

async function doSearch() {
  if (!query.value.trim()) {
    return
  }
  loading.value = true
  try {
    list.value = await api.semanticSearch({ q: query.value, limit: 12 })
    searched.value = true
  } finally {
    loading.value = false
  }
}
function open(n) {
  router.push(`/notices/${n.id}`)
}
</script>
