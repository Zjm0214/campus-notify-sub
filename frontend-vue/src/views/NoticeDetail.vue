<template>
  <div class="page">
    <el-button text @click="router.back()" style="margin-bottom: 12px">
      <el-icon><ArrowLeft /></el-icon> 返回
    </el-button>

    <div v-if="notice" class="panel">
      <div class="flex-between" style="align-items: flex-start">
        <div>
          <div class="tag-row" style="margin-bottom: 10px">
            <span class="soft-tag">{{ notice.category }}</span>
            <el-tag v-if="notice.urgent" type="danger" size="small" effect="dark">紧急通知</el-tag>
          </div>
          <h1 style="margin: 0 0 10px; font-size: 24px">{{ notice.title }}</h1>
          <div class="notice-meta">
            <span>浏览 {{ notice.viewCount }}</span>
            <span>发布时间 {{ notice.createdAt }}</span>
            <span v-if="notice.deadline">截止时间 {{ notice.deadline }}</span>
          </div>
        </div>
        <div style="display: flex; gap: 8px">
          <el-button :type="favorite ? 'warning' : 'default'" @click="toggleFavorite">
            {{ favorite ? '已收藏' : '收藏' }}
          </el-button>
          <el-button v-if="store.isPublisher" @click="router.push(`/notices/${notice.id}/edit`)">编辑</el-button>
        </div>
      </div>

      <el-divider />

      <el-alert
        v-if="notice.deadline"
        :title="`该公告将于 ${notice.deadline} 截止，系统会自动生成 24 小时 / 3 小时两批提醒`"
        type="warning"
        :closable="false"
        show-icon
        style="margin-bottom: 16px"
      />

      <div style="font-size: 15px; line-height: 2; white-space: pre-line">{{ notice.content }}</div>

      <el-divider />

      <el-row :gutter="20">
        <el-col :span="12">
          <div class="panel" style="box-shadow: none; background: #f8faff">
            <h3 style="margin-top: 0">AI 智能摘要</h3>
            <p style="line-height: 1.9; color: #4b5563">{{ notice.summary || '暂无摘要' }}</p>
            <div class="muted">面向人群：{{ notice.targetAudience || '未识别' }}</div>
          </div>
        </el-col>
        <el-col :span="12">
          <div class="panel" style="box-shadow: none; background: #f8faff">
            <h3 style="margin-top: 0">AI 解析结果</h3>
            <div class="flex-between" style="margin-bottom: 8px">
              <span>分类：{{ notice.aiCategory || notice.category }}</span>
              <el-tag size="small">{{ ((notice.aiConfidence || 0) * 100).toFixed(1) }}%</el-tag>
            </div>
            <div class="muted">分类置信度</div>
            <el-progress :percentage="Math.round((notice.aiConfidence || 0) * 100)" :stroke-width="8" />
            <div class="muted" style="margin-top: 12px">重要度 {{ ((notice.aiImportance || 0) * 100).toFixed(0) }}%</div>
            <el-progress
              :percentage="Math.round((notice.aiImportance || 0) * 100)"
              :stroke-width="8"
              :color="notice.aiImportance >= 0.7 ? '#f56c6c' : '#2f6bff'"
            />
            <div class="muted" style="margin-top: 10px">截止时间：{{ notice.deadline || '未识别到明确截止时间' }}</div>
          </div>
        </el-col>
      </el-row>

      <div style="margin-top: 16px; display: flex; gap: 10px">
        <el-button type="danger" plain size="small" @click="dislike">不感兴趣</el-button>
        <span class="muted">负反馈会立即从推荐结果中移除该公告</span>
      </div>

      <el-collapse style="margin-top: 20px">
        <el-collapse-item :title="`历史版本（${versions.length} 条修改记录）`">
          <el-timeline>
            <el-timeline-item v-for="v in versions" :key="v.id" :timestamp="v.createdAt">
              <strong>v{{ v.versionNo }} · {{ v.title }}</strong>
              <div class="muted">{{ v.changeNote }}</div>
            </el-timeline-item>
          </el-timeline>
        </el-collapse-item>
      </el-collapse>
    </div>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import { useUserStore } from '../stores/user'

const route = useRoute()
const router = useRouter()
const store = useUserStore()
const notice = ref(null)
const favorite = ref(false)
const versions = ref([])
let startTime = Date.now()
let readSent = false

async function load() {
  const data = await api.notice(route.params.id)
  notice.value = data.notice
  favorite.value = data.favorite
  versions.value = data.versions || []
  api.behavior({ noticeId: notice.value.id, type: 'CLICK' }).catch(() => {})
}

async function toggleFavorite() {
  favorite.value = await api.favorite(notice.value.id)
  api.behavior({ noticeId: notice.value.id, type: 'FAVORITE' }).catch(() => {})
  ElMessage.success(favorite.value ? '已加入收藏' : '已取消收藏')
}

async function dislike() {
  await api.behavior({ noticeId: notice.value.id, type: 'DISLIKE' })
  ElMessage.success('已记录负反馈，将减少此类推荐')
  router.push('/notices')
}

function sendRead() {
  if (readSent || !notice.value) {
    return
  }
  readSent = true
  const seconds = Math.min(Math.round((Date.now() - startTime) / 1000), 1800)
  api.behavior({ noticeId: notice.value.id, type: 'READ', durationSeconds: seconds }).catch(() => {})
}

onMounted(load)
onBeforeUnmount(sendRead)
</script>
