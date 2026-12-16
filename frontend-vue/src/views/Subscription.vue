<template>
  <div class="page">
    <h2 class="page-title">订阅设置</h2>
    <div class="page-sub">显式订阅（标签 / 年级 / 专业 / 筛选表达式）与免打扰时段</div>

    <div class="panel" style="max-width: 860px" v-loading="loading">
      <el-form label-width="110px">
        <el-form-item label="兴趣标签">
          <el-checkbox-group v-model="form.tags">
            <el-checkbox v-for="t in tags" :key="t.id" :value="t.name" border style="margin: 4px">{{ t.name }}</el-checkbox>
          </el-checkbox-group>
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
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api'

const tags = ref([])
const loading = ref(false)
const saving = ref(false)
const majors = ['计算机科学与技术', '软件工程', '人工智能', '大数据', '电子信息', '机械工程', '工商管理', '外国语']

const form = reactive({
  tags: [],
  grades: [],
  majors: [],
  filterExpr: '',
  quietStart: '22:00',
  quietEnd: '08:00',
  emailEnabled: true
})

async function load() {
  loading.value = true
  try {
    tags.value = await api.tags()
    const sub = await api.subscription()
    form.tags = (sub.tags || '').split(',').filter(Boolean)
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
