<template>
  <div class="page">
    <h2 class="page-title">审核与管理</h2>
    <div class="page-sub">公告审核通过后，经 Kafka（或本地异步降级）触发 AI 解析、向量入库与推送任务生成</div>

    <el-tabs v-model="tab">
      <el-tab-pane label="待审核公告" name="audit">
        <div class="toolbar">
          <el-button @click="loadPending">刷新</el-button>
          <span class="muted">共 {{ pending.length }} 条待审核</span>
        </div>
        <el-table :data="pending" border v-loading="loading" @row-click="(row) => router.push(`/notices/${row.id}`)">
          <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip />
          <el-table-column prop="aiCategory" label="AI 分类" width="110" />
          <el-table-column label="置信度" width="100">
            <template #default="{ row }">{{ ((row.aiConfidence || 0) * 100).toFixed(1) }}%</template>
          </el-table-column>
          <el-table-column label="重要度" width="100">
            <template #default="{ row }">{{ ((row.aiImportance || 0) * 100).toFixed(0) }}%</template>
          </el-table-column>
          <el-table-column prop="deadline" label="截止时间" width="170" />
          <el-table-column label="操作" width="170" fixed="right">
            <template #default="{ row }">
              <el-button size="small" type="success" @click.stop="approve(row)">通过</el-button>
              <el-button size="small" type="danger" @click.stop="reject(row)">驳回</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="推送任务" name="tasks">
        <div class="toolbar">
          <el-button @click="loadTasks">刷新</el-button>
          <el-button type="primary" @click="dispatch">立即派发到期任务</el-button>
          <span class="muted">显示条数</span>
          <el-input-number
            v-model="taskLimit"
            :min="1"
            :max="1000"
            :step="100"
            size="small"
            controls-position="right"
            style="width: 130px"
            @change="loadTasks"
          />
        </div>
        <el-table :data="tasks" border size="small" max-height="560">
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="noticeId" label="公告" width="80" />
          <el-table-column prop="userId" label="用户" width="80" />
          <el-table-column prop="channel" label="渠道" width="90" />
          <el-table-column prop="bizType" label="类型" width="100" />
          <el-table-column prop="status" label="状态" width="100">
            <template #default="{ row }">
              <el-tag size="small" :type="{ PENDING: 'warning', SENT: 'success', FAILED: 'danger', CANCELED: 'info' }[row.status]">
                {{ row.status }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="plannedAt" label="计划时间" width="170" />
          <el-table-column prop="sentAt" label="发送时间" width="170" />
          <el-table-column prop="mergeCount" label="合并条数" width="90" />
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="操作日志" name="logs">
        <el-table :data="logs" border size="small" max-height="560" v-loading="loading">
          <el-table-column prop="createdAt" label="时间" width="170" />
          <el-table-column prop="username" label="用户" width="120" />
          <el-table-column prop="action" label="操作" width="150" />
          <el-table-column prop="targetType" label="对象" width="100" />
          <el-table-column prop="detail" label="详情" min-width="220" show-overflow-tooltip />
          <el-table-column prop="ip" label="IP" width="130" />
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="用户管理" name="users">
        <el-table :data="users" border v-loading="loading">
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="username" label="用户名" width="130" />
          <el-table-column prop="realName" label="姓名" width="120" />
          <el-table-column prop="grade" label="年级" width="100" />
          <el-table-column prop="major" label="专业" width="180" />
          <el-table-column prop="email" label="邮箱" min-width="200" />
          <el-table-column label="角色" width="180">
            <template #default="{ row }">
              <el-select :model-value="row.role" size="small" @change="(v) => changeRole(row, v)">
                <el-option label="学生" value="STUDENT" />
                <el-option label="发布员" value="PUBLISHER" />
                <el-option label="管理员" value="ADMIN" />
              </el-select>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'

const router = useRouter()
const tab = ref('audit')
const pending = ref([])
const tasks = ref([])
const logs = ref([])
const users = ref([])
const loading = ref(false)
const taskLimit = ref(200)

async function loadPending() {
  loading.value = true
  try {
    pending.value = await api.pending()
  } finally {
    loading.value = false
  }
}
async function loadTasks() {
  loading.value = true
  try {
    tasks.value = await api.pushTasks(taskLimit.value)
  } finally {
    loading.value = false
  }
}
async function loadLogs() {
  loading.value = true
  try {
    const data = await api.logs({ page: 1, size: 50 })
    logs.value = data.content || []
  } finally {
    loading.value = false
  }
}
async function loadUsers() {
  loading.value = true
  try {
    users.value = await api.users()
  } finally {
    loading.value = false
  }
}

async function approve(row) {
  const { value } = await ElMessageBox.prompt('审核意见（可选）', `通过《${row.title}》`, {
    confirmButtonText: '通过并发布',
    cancelButtonText: '取消',
    inputPlaceholder: '例如：内容规范，同意发布'
  })
  await api.approve(row.id, value || '同意发布')
  ElMessage.success('审核通过，已触发异步 AI 解析与推送任务')
  loadPending()
}
async function reject(row) {
  const { value } = await ElMessageBox.prompt('请填写驳回原因', `驳回《${row.title}》`, {
    confirmButtonText: '驳回',
    inputPattern: /\S+/,
    inputErrorMessage: '驳回原因不能为空'
  })
  await api.reject(row.id, value)
  ElMessage.success('已驳回')
  loadPending()
}
async function dispatch() {
  const data = await api.dispatch()
  ElMessage.success(`已派发 ${data.sent} 条推送任务`)
  loadTasks()
}
async function changeRole(row, role) {
  await api.updateRole(row.id, role)
  ElMessage.success('角色已更新')
  loadUsers()
}

watch(tab, (v) => {
  if (v === 'tasks') loadTasks()
  if (v === 'logs') loadLogs()
  if (v === 'users') loadUsers()
})

onMounted(loadPending)
</script>
