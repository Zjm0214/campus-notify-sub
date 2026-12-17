<template>
  <div class="page">
    <h2 class="page-title">为你推荐</h2>
    <div class="page-sub">
      混合推荐 = 内容向量相似度 60% + 协同过滤 40%（内容相似度按你设置的标签权重加权），每条推荐都附带可解释理由
    </div>

    <div v-loading="loading">
      <div v-if="list.length" class="notice-grid">
        <div v-for="item in list" :key="item.notice.id" class="notice-card" @click="open(item.notice)">
          <div class="flex-between">
            <span class="soft-tag">{{ item.notice.category }}</span>
            <el-tag type="success" effect="plain">推荐分 {{ item.score }}</el-tag>
          </div>
          <h3>{{ item.notice.title }}</h3>
          <div class="notice-summary">{{ item.notice.summary || item.notice.content }}</div>
          <div class="tag-row">
            <el-tag v-if="item.tagWeight > 1" size="small" type="success" effect="dark">
              「{{ item.matchedTag }}」权重 {{ item.tagWeight }}
            </el-tag>
            <el-tag v-for="r in item.reasons" :key="r" size="small" type="warning" effect="plain">{{ r }}</el-tag>
          </div>
          <div>
            <div class="muted">内容相似度 {{ item.contentScore }}</div>
            <el-progress :percentage="Math.round(item.contentScore * 100)" :stroke-width="6" :show-text="false" />
            <div class="muted" style="margin-top: 6px">协同过滤 {{ item.cfScore }}</div>
            <el-progress :percentage="Math.round(item.cfScore * 100)" :stroke-width="6" color="#67c23a" :show-text="false" />
          </div>
          <div class="notice-meta">
            <span>浏览 {{ item.notice.viewCount || 0 }}</span>
            <span v-if="item.notice.deadline">截止 {{ item.notice.deadline }}</span>
          </div>
        </div>
      </div>
      <el-empty v-else description="暂无推荐，先去公告中心浏览几条吧" />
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
    list.value = await api.recommend(12)
  } finally {
    loading.value = false
  }
}
function open(n) {
  api.behavior({ noticeId: n.id, type: 'CLICK', durationSeconds: 0 }).catch(() => {})
  router.push(`/notices/${n.id}`)
}

onMounted(load)
</script>
