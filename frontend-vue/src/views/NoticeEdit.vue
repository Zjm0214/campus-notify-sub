<template>
  <div class="page">
    <h2 class="page-title">{{ isEdit ? '编辑公告' : '发布公告' }}</h2>
    <div class="page-sub">保存时自动进行 AI 分类、摘要、实体抽取与重复检测</div>

    <el-row :gutter="20">
      <el-col :span="15">
        <div class="panel">
          <el-form :model="form" label-width="92px">
            <el-form-item label="标题" required>
              <el-input v-model="form.title" maxlength="200" show-word-limit placeholder="请输入公告标题" />
            </el-form-item>
            <el-form-item label="正文" required>
              <el-input v-model="form.content" type="textarea" :rows="12" placeholder="请输入公告正文，建议包含时间、地点、面向人群等信息" />
            </el-form-item>
            <el-form-item label="分类">
              <el-select v-model="form.category" placeholder="留空则由 AI 自动分类" clearable style="width: 220px">
                <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
              </el-select>
            </el-form-item>
            <el-form-item label="标签">
              <el-select v-model="form.tags" multiple filterable allow-create default-first-option placeholder="选择或输入标签" style="width: 100%">
                <el-option v-for="t in tagOptions" :key="t.id" :label="t.name" :value="t.name" />
              </el-select>
            </el-form-item>
            <el-form-item label="目标年级">
              <el-select v-model="form.targetGrades" multiple allow-create filterable placeholder="不选表示面向全体" style="width: 100%">
                <el-option v-for="g in ['2022', '2023', '2024', '2025', '2026']" :key="g" :label="g + ' 级'" :value="g" />
              </el-select>
            </el-form-item>
            <el-form-item label="目标专业">
              <el-select v-model="form.targetMajors" multiple allow-create filterable placeholder="不选表示面向全体" style="width: 100%">
                <el-option v-for="m in majors" :key="m" :label="m" :value="m" />
              </el-select>
            </el-form-item>
            <el-form-item label="截止时间">
              <el-date-picker
                v-model="form.deadline"
                type="datetime"
                value-format="YYYY-MM-DD HH:mm:ss"
                placeholder="选择截止时间（可留空，AI 会尝试从正文识别）"
                style="width: 100%"
              />
            </el-form-item>
            <el-form-item label="紧急通知">
              <el-switch v-model="form.urgent" />
              <span class="muted" style="margin-left: 10px">紧急通知可突破免打扰时段</span>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="saving" @click="save(false)">保存草稿</el-button>
              <el-button type="success" :loading="saving" @click="save(true)">保存并提交审核</el-button>
              <el-button :loading="aiLoading" @click="preview">AI 解析预览</el-button>
            </el-form-item>
          </el-form>
        </div>
      </el-col>

      <el-col :span="9">
        <div class="panel">
          <h3 style="margin-top: 0">AI 解析预览</h3>
          <div v-if="!ai" class="empty" style="padding: 30px 0">点击“AI 解析预览”查看分类、摘要、截止时间与重复检测</div>
          <div v-else style="font-size: 13px; line-height: 1.9">
            <el-alert
              v-if="duplicate.isDuplicate"
              :title="`疑似重复通知（相似度 ${duplicate.score}），与公告 #${duplicate.similarId} 高度相似`"
              type="warning"
              :closable="false"
              show-icon
              style="margin-bottom: 12px"
            />
            <div>分类：<b>{{ ai.category }}</b>（置信度 {{ (ai.confidence * 100).toFixed(1) }}%）</div>
            <div>重要度：<b>{{ (ai.importance * 100).toFixed(0) }}%</b></div>
            <div>截止时间：<b>{{ ai.deadline || '未识别' }}</b></div>
            <div>面向人群：<b>{{ ai.audience }}</b></div>
            <div style="margin-top: 8px">摘要：{{ ai.summary }}</div>
            <el-divider />
            <div class="muted">分类概率分布</div>
            <div v-for="(v, k) in ai.probabilities" :key="k" style="margin-top: 6px">
              <div class="flex-between"><span>{{ k }}</span><span>{{ (v * 100).toFixed(1) }}%</span></div>
              <el-progress :percentage="Math.round(v * 100)" :show-text="false" :stroke-width="5" />
            </div>
            <div class="muted" style="margin-top: 10px">推理引擎：{{ ai.engine }}</div>
          </div>
        </div>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import { NOTICE_CATEGORIES } from '../config/notice'

const route = useRoute()
const router = useRouter()
const isEdit = !!route.params.id
const saving = ref(false)
const aiLoading = ref(false)
const ai = ref(null)
const duplicate = ref({ isDuplicate: false, score: 0, similarId: null })
const tagOptions = ref([])
const categories = NOTICE_CATEGORIES
const majors = ['计算机科学与技术', '软件工程', '人工智能', '大数据', '电子信息', '机械工程', '工商管理', '外国语']

const form = reactive({
  title: '',
  content: '',
  category: '',
  tags: [],
  targetGrades: [],
  targetMajors: [],
  deadline: null,
  urgent: false
})

async function load() {
  tagOptions.value = await api.tags()
  if (isEdit) {
    const data = await api.notice(route.params.id)
    const n = data.notice
    form.title = n.title
    form.content = n.content
    form.category = n.category
    form.tags = (n.tags || '').split(',').filter(Boolean)
    form.targetGrades = (n.targetGrades || '').split(',').filter(Boolean)
    form.targetMajors = (n.targetMajors || '').split(',').filter(Boolean)
    form.deadline = n.deadline
    form.urgent = n.urgent
  }
}

async function preview() {
  if (!form.title || !form.content) {
    ElMessage.warning('请先填写标题和正文')
    return
  }
  aiLoading.value = true
  try {
    ai.value = await api.aiPreview({ title: form.title, content: form.content })
    duplicate.value = await api.aiDuplicate({
      title: form.title,
      content: form.content,
      excludeId: isEdit ? Number(route.params.id) : null
    })
  } catch (e) {
    // 错误提示已由拦截器处理
  } finally {
    aiLoading.value = false
  }
}

async function save(submitAfter) {
  if (!form.title || !form.content) {
    ElMessage.warning('标题和正文不能为空')
    return
  }
  saving.value = true
  try {
    const payload = { ...form, changeNote: isEdit ? '编辑公告' : '创建公告' }
    const notice = isEdit ? await api.updateNotice(route.params.id, payload) : await api.createNotice(payload)
    if (submitAfter) {
      await api.submitNotice(notice.id)
      ElMessage.success('已提交审核')
    } else {
      ElMessage.success('已保存草稿')
    }
    router.push('/notices')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>
