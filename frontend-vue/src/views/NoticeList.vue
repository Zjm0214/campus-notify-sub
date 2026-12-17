<template>
  <div class="page">
    <div class="flex-between">
      <div>
        <h2 class="page-title">公告中心</h2>
        <div class="page-sub">按标签与关键词筛选校园通知，点击卡片查看 AI 解析详情</div>
      </div>
      <el-button v-if="store.isPublisher" type="primary" @click="router.push('/notices/new')">
        <el-icon><Plus /></el-icon> 发布公告
      </el-button>
    </div>

    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="搜索标题 / 正文" clearable style="width: 240px" @keyup.enter="search" />
      <el-select v-model="query.category" placeholder="全部分类" clearable style="width: 160px" @change="search">
        <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
      </el-select>
      <el-select v-if="!store.isStudent" v-model="query.status" placeholder="全部状态" clearable style="width: 150px" @change="search">
        <el-option label="草稿" value="DRAFT" />
        <el-option label="待审核" value="PENDING" />
        <el-option label="已发布" value="APPROVED" />
        <el-option label="已驳回" value="REJECTED" />
      </el-select>
      <el-button type="primary" plain @click="search">查询</el-button>
      <el-button @click="reset">重置</el-button>
    </div>

    <div v-loading="loading">
      <div v-if="list.length" class="notice-grid">
        <div v-for="n in list" :key="n.id" class="notice-card" @click="open(n)">
          <div class="flex-between">
            <span class="soft-tag">{{ n.category || '未分类' }}</span>
            <el-tag v-if="n.urgent" type="danger" size="small" effect="dark">紧急</el-tag>
            <el-tag v-else-if="n.status !== 'APPROVED'" size="small" :type="statusType(n.status)">
              {{ statusText(n.status) }}
            </el-tag>
          </div>
          <h3>{{ n.title }}</h3>
          <div class="notice-summary">{{ n.summary || n.content }}</div>
          <div class="tag-row">
            <span v-for="t in tagsOf(n.tags)" :key="t" class="soft-tag">{{ t }}</span>
          </div>
          <div class="notice-meta">
            <span>浏览 {{ n.viewCount || 0 }}</span>
            <span v-if="n.deadline">截止 {{ n.deadline }}</span>
            <span>{{ n.createdAt }}</span>
          </div>
          <div v-if="canEdit(n) || canWithdraw(n)" style="display: flex; gap: 8px" @click.stop>
            <template v-if="canEdit(n)">
              <el-button size="small" @click="router.push(`/notices/${n.id}/edit`)">编辑</el-button>
              <el-button size="small" type="primary" @click="submit(n)">提交审核</el-button>
            </template>
            <el-button v-if="canWithdraw(n)" size="small" type="warning" @click="withdraw(n)">撤回</el-button>
          </div>
        </div>
      </div>
      <el-empty v-else description="暂无公告" />
    </div>

    <div style="display: flex; justify-content: center; margin-top: 24px">
      <el-pagination
        v-model:current-page="query.page"
        :page-size="query.size"
        :total="total"
        layout="prev, pager, next, total"
        @current-change="load"
      />
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'
import { NOTICE_CATEGORIES } from '../config/notice'
import { useUserStore } from '../stores/user'

const store = useUserStore()
const router = useRouter()
const list = ref([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ page: 1, size: 9, keyword: '', category: '', status: '' })
const categories = NOTICE_CATEGORIES

// 后端规则：仅草稿/已驳回可编辑提交；管理员可操作全部，发布员只能操作自己发布的公告
function canEdit(n) {
  if (!store.isPublisher) return false
  const isOwner = store.user?.id != null && Number(store.user.id) === Number(n.publisherId)
  return (store.isAdmin || isOwner) && ['DRAFT', 'REJECTED'].includes(n.status)
}

// 撤回：审核中/已发布 → 草稿
function canWithdraw(n) {
  if (!store.isPublisher) return false
  const isOwner = store.user?.id != null && Number(store.user.id) === Number(n.publisherId)
  return (store.isAdmin || isOwner) && ['PENDING', 'APPROVED'].includes(n.status)
}

function tagsOf(csv) {
  return (csv || '').split(',').filter(Boolean)
}
function statusText(s) {
  return { DRAFT: '草稿', PENDING: '待审核', APPROVED: '已发布', REJECTED: '已驳回' }[s] || s
}
function statusType(s) {
  return { DRAFT: 'info', PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' }[s] || 'info'
}

async function load() {
  loading.value = true
  try {
    const data = await api.notices(query)
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}
function search() {
  query.page = 1
  load()
}
function reset() {
  query.keyword = ''
  query.category = ''
  query.status = ''
  search()
}
function open(n) {
  api.behavior({ noticeId: n.id, type: 'CLICK', durationSeconds: 0 }).catch(() => {})
  router.push(`/notices/${n.id}`)
}
async function submit(n) {
  await ElMessageBox.confirm(`确认提交《${n.title}》进入审核流程？`, '提交审核')
  await api.submitNotice(n.id)
  ElMessage.success('已提交审核')
  load()
}
async function withdraw(n) {
  await ElMessageBox.confirm(`确认撤回《${n.title}》？撤回后将回到草稿状态。`, '撤回公告')
  await api.withdrawNotice(n.id)
  ElMessage.success('已撤回，公告回到草稿')
  load()
}

onMounted(load)
</script>
