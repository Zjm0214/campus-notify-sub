<template>
  <div class="page">
    <h2 class="page-title">订阅设置</h2>
    <div class="page-sub">显式订阅（标签 / 标签权重 / 年级 / 专业 / 筛选表达式）与免打扰时段</div>

    <div class="panel" style="max-width: 860px" v-loading="loading">
      <el-form label-width="110px">
        <el-form-item label="兴趣标签">
          <el-checkbox-group v-model="form.tags">
            <el-checkbox v-for="t in tags" :key="t.id" :value="t.name" border style="margin: 4px">{{ t.name }}</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="标签权重">
          <div class="weight-box">
            <div class="muted weight-tip">
              权重 0–5：数值越高，该类信息越优先推送、在推荐里也排得越靠前；设为 0 表示不接收该类推送。未调整的标签按 1 计算。
            </div>
            <div v-if="!form.tags.length" class="muted">先在上方勾选兴趣标签，再逐个调整权重</div>
            <div v-for="tag in form.tags" :key="tag" class="weight-row">
              <span class="weight-tag">{{ tag }}</span>
              <el-slider v-model="form.tagWeights[tag]" :min="0" :max="5" :step="1" show-stops class="weight-slider" />
              <el-input-number
                v-model="form.tagWeights[tag]"
                :min="0"
                :max="5"
                :step="1"
                size="small"
                controls-position="right"
                class="weight-input"
              />
            </div>
          </div>
        </el-form-item>
        <el-form-item label="关注年级">
          <el-select v-model="form.grades" multiple clearable placeholder="不选表示不限" style="width: 100%">
            <el-option v-for="g in ['2022', '2023', '2024', '2025', '2026']" :key="g" :label="g + ' 级'" :value="g" />
          </el-select>
        </el-form-item>
        <el-form-item label="关注专业">
          <el-select v-model="form.majors" multiple filterable allow-create placeholder="不选表示不限" style="width: 100%">
            <el-option v-for="m in majors" :key="m" :label="m" :value="m" />
          </el-select>
        </el-form-item>
        <el-form-item label="筛选表达式">
          <el-input v-model="form.filterExpr" placeholder="例如：tag=讲座 and grade=2023" />
          <div class="muted" style="margin-top: 6px">
            支持 tag / category / grade / major / urgent，多个条件用 and 或“且”连接，运算符支持 = 与“包含”
          </div>
        </el-form-item>
        <el-form-item label="免打扰时段">
          <el-time-picker v-model="form.quietStart" value-format="HH:mm" format="HH:mm" placeholder="开始" style="width: 130px" />
          <span style="margin: 0 10px">至</span>
          <el-time-picker v-model="form.quietEnd" value-format="HH:mm" format="HH:mm" placeholder="结束" style="width: 130px" />
          <span class="muted" style="margin-left: 10px">紧急通知不受限制</span>
        </el-form-item>
        <el-form-item label="邮件推送">
          <el-switch v-model="form.emailEnabled" />
          <span class="muted" style="margin-left: 10px">同时接收站内通知与邮件</span>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="save">保存设置</el-button>
        </el-form-item>
      </el-form>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api'

const tags = ref([])
const loading = ref(false)
const saving = ref(false)
const majors = ['计算机科学与技术', '软件工程', '人工智能', '大数据', '电子信息', '机械工程', '工商管理', '外国语']

const form = reactive({
  tags: [],
  tagWeights: {},
  grades: [],
  majors: [],
  filterExpr: '',
  quietStart: '22:00',
  quietEnd: '08:00',
  emailEnabled: true
})

// 勾选/取消标签时同步权重: 新标签默认 1, 取消勾选的标签移除权重
watch(
  () => form.tags.slice(),
  (selected) => {
    const next = {}
    selected.forEach((tag) => {
      const value = Number(form.tagWeights[tag])
      next[tag] = Number.isFinite(value) ? Math.min(5, Math.max(0, value)) : 1
    })
    form.tagWeights = next
  }
)

async function load() {
  loading.value = true
  try {
    tags.value = await api.tags()
    const sub = await api.subscription()
    const weights = sub.tagWeights || {}
    form.tags = (sub.tags || '').split(',').filter(Boolean)
    form.tagWeights = {}
    form.tags.forEach((tag) => {
      form.tagWeights[tag] = weights[tag] ?? 1
    })
    form.grades = (sub.grades || '').split(',').filter(Boolean)
    form.majors = (sub.majors || '').split(',').filter(Boolean)
    form.filterExpr = sub.filterExpr || ''
    form.quietStart = sub.quietStart || '22:00'
    form.quietEnd = sub.quietEnd || '08:00'
    form.emailEnabled = sub.emailEnabled !== false
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    await api.saveSubscription(form)
    ElMessage.success('订阅设置已保存')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.weight-box {
  width: 100%;
}
.weight-tip {
  margin-bottom: 10px;
  line-height: 1.6;
}
.weight-row {
  display: flex;
  align-items: center;
  padding: 2px 0;
}
.weight-tag {
  flex: none;
  width: 90px;
  color: #303133;
}
.weight-slider {
  flex: 1;
  margin: 0 18px 0 8px;
}
.weight-input {
  flex: none;
  width: 100px;
}
</style>
