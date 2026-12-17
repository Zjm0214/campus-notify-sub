<template>
  <div class="screen">
    <header class="screen-header">
      <div class="left">
        <span class="pulse"></span>
        <span>校园信息智能订阅系统 · 数据可视化大屏</span>
      </div>
      <div class="right">
        <span class="clock">{{ clock }}</span>
        <el-tag :type="data.overview?.aiOnline ? 'success' : 'danger'" effect="dark" size="small">
          {{ data.overview?.aiOnline ? 'AI 服务在线' : 'AI 服务离线' }}
        </el-tag>
        <el-tag :type="engineTagType" effect="dark" size="small">
          模型 {{ metricInfo.engine }}
        </el-tag>
        <el-button size="small" @click="load(true)">刷新</el-button>
        <el-button size="small" text style="color: #cbd5e1" @click="router.push('/notices')">返回系统</el-button>
      </div>
    </header>

    <div class="stat-row">
      <div class="stat-card" v-for="s in stats" :key="s.label">
        <div class="stat-value">{{ s.value }}</div>
        <div class="stat-label">{{ s.label }}</div>
      </div>
    </div>

    <!-- 指标口径: 指标来源 / 是否降级到规则引擎 / 评估样本与协议 -->
    <div v-if="data.model?.online" class="eval-strip">
      <div class="eval-item">
        <span class="eval-label">推理引擎</span>
        <span class="eval-value" :class="isRuleFallback ? 'warn' : 'ok'">
          {{ metricInfo.engine }}{{ isRuleFallback ? '（规则回退）' : '' }}
        </span>
      </div>
      <div class="eval-item">
        <span class="eval-label">指标来源</span>
        <span class="eval-value" :title="metricInfo.metricsSource">{{ metricsSourceText(metricInfo.metricsSource) }}</span>
      </div>
      <div class="eval-item">
        <span class="eval-label">留出集样本</span>
        <span class="eval-value">{{ metricInfo.sampleCount ?? '-' }} / {{ metricInfo.datasetSize ?? '-' }} 条</span>
      </div>
      <div class="eval-item">
        <span class="eval-label">切分</span>
        <span class="eval-value">{{ splitText }}</span>
      </div>
      <div class="eval-item">
        <span class="eval-label">评估协议</span>
        <span class="eval-value" :title="metricInfo.evalProtocol">{{ metricInfo.evalProtocol || '-' }}</span>
      </div>
      <div class="eval-item">
        <span class="eval-label">交叉验证</span>
        <span class="eval-value" :title="metricInfo.crossValidation?.protocol || ''">{{ cvText }}</span>
      </div>
      <div class="eval-item">
        <span class="eval-label">模型结构</span>
        <span class="eval-value">{{ modelText }}</span>
      </div>
      <div class="eval-item">
        <span class="eval-label">重要度口径</span>
        <span class="eval-value" :title="metricInfo.importanceNature">{{ metricInfo.importanceNature || '未提供' }}</span>
      </div>
    </div>

    <div class="grid" v-loading="loading" element-loading-background="rgba(7,13,28,0.6)">
      <section class="panel-box">
        <div class="panel-title">公告分类分布</div>
        <div ref="pieRef" class="chart"></div>
      </section>
      <section class="panel-box">
        <div class="panel-title">近 7 日公告发布趋势</div>
        <div ref="trendRef" class="chart"></div>
      </section>
      <section class="panel-box">
        <div class="panel-title">推送成功 / 失败趋势</div>
        <div ref="pushRef" class="chart"></div>
      </section>

      <section class="panel-box">
        <div class="panel-title">模型混淆矩阵</div>
        <div ref="cmRef" class="chart"></div>
      </section>
      <section class="panel-box">
        <div class="panel-title">PR 曲线（宏平均）</div>
        <div ref="prRef" class="chart"></div>
      </section>
      <section class="panel-box">
        <div class="panel-title">PCA / LDA 消融对比（KNN 准确率）</div>
        <div ref="ablationRef" class="chart"></div>
      </section>

      <section class="panel-box wide">
        <div class="panel-title">PCA 向量降维散点（按类别聚类）</div>
        <div ref="pcaRef" class="chart"></div>
      </section>
      <section class="panel-box wide">
        <div class="panel-title">LDA 向量降维散点（按类别聚类）</div>
        <div ref="ldaRef" class="chart"></div>
      </section>

      <section class="panel-box">
        <div class="panel-title">热门订阅标签</div>
        <div ref="tagsRef" class="chart"></div>
      </section>
      <section class="panel-box">
        <div class="panel-title">热门公告 TOP5</div>
        <div class="hot-list">
          <div v-for="(n, i) in data.hotNotices || []" :key="n.id" class="hot-item">
            <span class="rank" :class="{ top: i < 3 }">{{ i + 1 }}</span>
            <div class="hot-main">
              <div class="hot-title">{{ n.title }}</div>
              <div class="hot-sub">{{ n.category }} · 浏览 {{ n.viewCount }}</div>
            </div>
          </div>
          <div v-if="!(data.hotNotices || []).length" class="hot-empty">暂无数据</div>
        </div>
      </section>
    </div>

    <div v-if="isRuleFallback" class="ai-tip">
      分类引擎已降级为规则回退（{{ metricInfo.engine }}），下方指标由规则引擎在留出集上计算，与 TextCNN-ONNX 训练模型存在差异。
    </div>
    <div v-if="data.model && !data.model.online" class="ai-tip">
      AI 服务未启动，模型图表暂为空。请先运行 ai-service-python（uvicorn app:app --port 8000）并刷新。
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import { api } from '../api'

const router = useRouter()
const loading = ref(false)
const data = reactive({ overview: {}, model: {}, categoryDist: [], noticeTrend: [], pushTrend: [], topTags: [], hotNotices: [] })
const clock = ref('')

const pieRef = ref(null)
const trendRef = ref(null)
const pushRef = ref(null)
const cmRef = ref(null)
const prRef = ref(null)
const ablationRef = ref(null)
const pcaRef = ref(null)
const ldaRef = ref(null)
const tagsRef = ref(null)

let charts = {}
let clockTimer = null
let refreshTimer = null
let inFlight = false
let alive = true

// /stats/dashboard 会在后端串行聚合 AI 服务（healthy + metrics + scatter×2 + ablation），
// 因此降低轮询频率，并且只在页面可见时刷新。
const REFRESH_INTERVAL = 5 * 60 * 1000
// 路由切换回来时复用短期缓存，避免重复触发后端聚合
const CACHE_TTL = 2 * 60 * 1000
let cache = { at: 0, payload: null }

const PALETTE = ['#4d8dff', '#28d6c4', '#ffc857', '#ff7b7b', '#a78bfa', '#56ccf2', '#f472b6', '#84cc16']

const stats = computed(() => [
  { label: '公告总数', value: data.overview?.totalNotices ?? 0 },
  { label: '已发布', value: data.overview?.approvedNotices ?? 0 },
  { label: '待审核', value: data.overview?.pendingNotices ?? 0 },
  { label: '推送成功率', value: (data.overview?.pushSuccessRate ?? 0) + '%' },
  { label: '模型 F1', value: data.model?.metrics?.f1 ?? '-' },
  { label: '模型准确率', value: data.model?.metrics?.accuracy ?? '-' }
])

// 指标口径字段可能在 model.metrics 或 model 层, 统一取值避免后端结构调整导致空白
const metricInfo = computed(() => {
  const model = data.model || {}
  const m = model.metrics || {}
  return {
    engine: m.engine || model.engine || '-',
    metricsSource: m.metricsSource || model.metricsSource || '',
    sampleCount: m.sampleCount ?? model.sampleCount,
    datasetSize: m.datasetSize ?? model.datasetSize,
    split: m.split || model.split || null,
    evalProtocol: m.evalProtocol || model.evalProtocol || '',
    crossValidation: m.crossValidation || model.crossValidation || null,
    model: m.model || model.model || null,
    importanceNature: m.importanceNature || model.importanceNature || data.importanceNature || ''
  }
})

// engine 回落到 rule-fallback 时必须显式提示, 不能当作正常 TextCNN 指标展示
const isRuleFallback = computed(() => /fallback|rule/i.test(metricInfo.value.engine))

const engineTagType = computed(() => {
  if (!data.model?.online) return 'danger'
  return isRuleFallback.value ? 'warning' : 'success'
})

const METRICS_SOURCE_TEXT = {
  'trained-holdout': '训练脚本落盘（留出集）',
  'bootstrap-holdout': '服务启动时补算（留出集）',
  'runtime-recomputed': '运行时重算（引擎不一致）'
}

function metricsSourceText(source) {
  if (!source) return '未提供'
  return METRICS_SOURCE_TEXT[source] || source
}

const splitText = computed(() => {
  const s = metricInfo.value.split
  if (!s) return '-'
  const parts = []
  if (s.strategy) parts.push(s.strategy)
  if (s.seed != null) parts.push(`seed ${s.seed}`)
  if (s.trainSize != null && s.evalSize != null) parts.push(`训练 ${s.trainSize} / 评估 ${s.evalSize}`)
  return parts.join(' · ') || '-'
})

const cvText = computed(() => {
  const cv = metricInfo.value.crossValidation
  if (!cv) return '-'
  const score = cv.accuracyMean != null
    ? (cv.accuracyStd != null ? `${cv.accuracyMean} ± ${cv.accuracyStd}` : String(cv.accuracyMean))
    : ''
  const folds = cv.folds != null ? `${cv.folds} 折` : ''
  if (score && folds) return `${score}（${folds}）`
  return score || folds || '-'
})

const modelText = computed(() => {
  const m = metricInfo.value.model
  if (!m) return '-'
  const parts = []
  if (m.family) parts.push(m.family)
  if (m.ensembleSize != null) parts.push(`集成 ×${m.ensembleSize}`)
  if (m.maxLen != null) parts.push(`maxLen ${m.maxLen}`)
  if (m.trainSamples != null) parts.push(`训练 ${m.trainSamples}`)
  if (m.augmentedSamples != null) parts.push(`增强 ${m.augmentedSamples}`)
  return parts.join(' · ') || '-'
})

const axisStyle = {
  axisLine: { lineStyle: { color: '#2b3a55' } },
  axisTick: { show: false },
  axisLabel: { color: '#93a4c3', fontSize: 11 },
  splitLine: { lineStyle: { color: 'rgba(147,164,195,0.12)' } }
}

function initCharts() {
  const map = {
    pie: pieRef, trend: trendRef, push: pushRef, cm: cmRef, pr: prRef,
    ablation: ablationRef, pca: pcaRef, lda: ldaRef, tags: tagsRef
  }
  Object.entries(map).forEach(([key, el]) => {
    if (el.value) charts[key] = echarts.init(el.value)
  })
}

function renderPie() {
  charts.pie?.setOption({
    color: PALETTE,
    tooltip: { trigger: 'item', backgroundColor: '#101a30', borderColor: '#2b3a55', textStyle: { color: '#e2e8f0' } },
    legend: { bottom: 0, textStyle: { color: '#93a4c3', fontSize: 11 }, itemWidth: 10, itemHeight: 10 },
    series: [{
      type: 'pie',
      radius: ['42%', '68%'],
      center: ['50%', '45%'],
      label: { color: '#cbd5e1', fontSize: 11, formatter: '{b}\n{d}%' },
      labelLine: { lineStyle: { color: '#334155' } },
      data: data.categoryDist || []
    }]
  })
}

function renderTrend() {
  const dates = (data.noticeTrend || []).map((d) => d.date)
  const values = (data.noticeTrend || []).map((d) => d.count)
  charts.trend?.setOption({
    tooltip: { trigger: 'axis', backgroundColor: '#101a30', borderColor: '#2b3a55', textStyle: { color: '#e2e8f0' } },
    grid: { left: 40, right: 20, top: 24, bottom: 28 },
    xAxis: { type: 'category', data: dates, ...axisStyle },
    yAxis: { type: 'value', ...axisStyle },
    series: [{
      type: 'line', smooth: true, data: values, symbolSize: 7,
      lineStyle: { width: 3, color: '#4d8dff' },
      itemStyle: { color: '#4d8dff' },
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: 'rgba(77,141,255,0.45)' },
          { offset: 1, color: 'rgba(77,141,255,0.02)' }
        ])
      }
    }]
  })
}

function renderPush() {
  const dates = (data.pushTrend || []).map((d) => d.date)
  charts.push?.setOption({
    color: ['#28d6c4', '#ff7b7b'],
    tooltip: { trigger: 'axis', backgroundColor: '#101a30', borderColor: '#2b3a55', textStyle: { color: '#e2e8f0' } },
    legend: { textStyle: { color: '#93a4c3' }, top: 0, right: 0, itemWidth: 10, itemHeight: 10 },
    grid: { left: 40, right: 16, top: 32, bottom: 28 },
    xAxis: { type: 'category', data: dates, ...axisStyle },
    yAxis: { type: 'value', ...axisStyle },
    series: [
      { name: '成功', type: 'bar', stack: 'total', barWidth: 14, data: (data.pushTrend || []).map((d) => d.success) },
      { name: '失败', type: 'bar', stack: 'total', barWidth: 14, data: (data.pushTrend || []).map((d) => d.fail) }
    ]
  })
}

function renderConfusion() {
  const metrics = data.model?.metrics || {}
  const labels = metrics.labels || []
  const matrix = metrics.confusionMatrix || []
  const points = []
  let max = 1
  matrix.forEach((row, i) => row.forEach((v, j) => {
    points.push([j, i, v])
    if (v > max) max = v
  }))
  charts.cm?.setOption({
    tooltip: {
      backgroundColor: '#101a30', borderColor: '#2b3a55', textStyle: { color: '#e2e8f0' },
      formatter: (p) => `真实: ${labels[p.value[1]] || '-'}<br/>预测: ${labels[p.value[0]] || '-'}<br/>数量: ${p.value[2]}`
    },
    grid: { left: 78, right: 16, top: 16, bottom: 70 },
    xAxis: { type: 'category', data: labels, ...axisStyle, axisLabel: { color: '#93a4c3', fontSize: 9, interval: 0, rotate: 30 } },
    yAxis: { type: 'category', data: labels, ...axisStyle, axisLabel: { color: '#93a4c3', fontSize: 9 } },
    visualMap: {
      min: 0, max, calculable: false, orient: 'horizontal', left: 'center', bottom: 0,
      textStyle: { color: '#93a4c3', fontSize: 10 },
      inRange: { color: ['#10203a', '#1f6feb', '#28d6c4'] }
    },
    series: [{
      type: 'heatmap', data: points,
      label: { show: true, color: '#e2e8f0', fontSize: 10 },
      emphasis: { itemStyle: { shadowBlur: 8, shadowColor: 'rgba(0,0,0,0.5)' } }
    }]
  })
}

function renderPr() {
  const curve = data.model?.metrics?.prCurve || []
  charts.pr?.setOption({
    tooltip: { trigger: 'axis', backgroundColor: '#101a30', borderColor: '#2b3a55', textStyle: { color: '#e2e8f0' } },
    grid: { left: 46, right: 20, top: 24, bottom: 36 },
    xAxis: {
      type: 'value', name: 'Recall', min: 0, max: 1, nameTextStyle: { color: '#93a4c3' },
      ...axisStyle
    },
    yAxis: {
      type: 'value', name: 'Precision', min: 0, max: 1, nameTextStyle: { color: '#93a4c3' },
      ...axisStyle
    },
    series: [{
      type: 'line', smooth: true, showSymbol: false,
      data: curve.map((p) => [p.recall, p.precision]),
      lineStyle: { width: 3, color: '#ffc857' },
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: 'rgba(255,200,87,0.35)' },
          { offset: 1, color: 'rgba(255,200,87,0.02)' }
        ])
      }
    }]
  })
}

function renderAblation() {
  const items = data.model?.ablation || []
  charts.ablation?.setOption({
    tooltip: { trigger: 'axis', backgroundColor: '#101a30', borderColor: '#2b3a55', textStyle: { color: '#e2e8f0' } },
    grid: { left: 40, right: 20, top: 30, bottom: 46 },
    xAxis: { type: 'category', data: items.map((i) => i.name), ...axisStyle, axisLabel: { color: '#93a4c3', fontSize: 10, interval: 0 } },
    yAxis: { type: 'value', min: 0, max: 1, ...axisStyle },
    series: [{
      type: 'bar', barWidth: 26,
      data: items.map((i, idx) => ({ value: i.value, itemStyle: { color: PALETTE[idx % PALETTE.length], borderRadius: [6, 6, 0, 0] } })),
      label: { show: true, position: 'top', color: '#e2e8f0', fontSize: 11 }
    }]
  })
}

function renderScatter(chart, points) {
  const groups = {}
  ;(points || []).forEach((p) => {
    if (!groups[p.label]) groups[p.label] = []
    groups[p.label].push({ value: [p.x, p.y], text: p.text, label: p.label })
  })
  const series = Object.entries(groups).map(([name, items], idx) => ({
    name,
    type: 'scatter',
    symbolSize: 8,
    itemStyle: { color: PALETTE[idx % PALETTE.length], opacity: 0.85 },
    data: items
  }))
  chart?.setOption({
    color: PALETTE,
    tooltip: {
      backgroundColor: '#101a30', borderColor: '#2b3a55', textStyle: { color: '#e2e8f0' },
      formatter: (p) => `<b>${p.value.label || p.seriesName}</b><br/>${p.data.text || ''}`
    },
    legend: { textStyle: { color: '#93a4c3', fontSize: 10 }, itemWidth: 9, itemHeight: 9, top: 0 },
    grid: { left: 30, right: 20, top: 40, bottom: 24 },
    xAxis: { type: 'value', ...axisStyle, axisLabel: { show: false } },
    yAxis: { type: 'value', ...axisStyle, axisLabel: { show: false } },
    series
  })
}

function renderTags() {
  const items = (data.topTags || []).slice().reverse()
  charts.tags?.setOption({
    tooltip: { trigger: 'axis', backgroundColor: '#101a30', borderColor: '#2b3a55', textStyle: { color: '#e2e8f0' } },
    grid: { left: 70, right: 28, top: 16, bottom: 20 },
    xAxis: { type: 'value', ...axisStyle },
    yAxis: { type: 'category', data: items.map((i) => i.name), ...axisStyle },
    series: [{
      type: 'bar', barWidth: 12,
      data: items.map((i) => i.value),
      itemStyle: {
        borderRadius: [0, 6, 6, 0],
        color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
          { offset: 0, color: '#1f6feb' },
          { offset: 1, color: '#28d6c4' }
        ])
      }
    }]
  })
}

async function applyData(payload) {
  Object.assign(data, payload || {})
  await nextTick()
  renderPie()
  renderTrend()
  renderPush()
  renderConfusion()
  renderPr()
  renderAblation()
  renderScatter(charts.pca, data.model?.scatterPca)
  renderScatter(charts.lda, data.model?.scatterLda)
  renderTags()
}

async function load(force = false) {
  if (inFlight) return
  // 后台标签页不发起请求，回到前台时由 visibilitychange 触发
  if (!force && document.visibilityState === 'hidden') return
  if (!force && cache.payload && Date.now() - cache.at < CACHE_TTL) {
    await applyData(cache.payload)
    return
  }
  inFlight = true
  loading.value = true
  try {
    const res = await api.dashboard()
    if (!alive) return
    cache = { at: Date.now(), payload: res }
    await applyData(res)
  } finally {
    inFlight = false
    loading.value = false
  }
}

function tick() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  clock.value = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

function resize() {
  Object.values(charts).forEach((c) => c && c.resize())
}

function onVisibilityChange() {
  if (document.visibilityState === 'visible') load()
}

onMounted(async () => {
  tick()
  clockTimer = setInterval(tick, 1000)
  await nextTick()
  initCharts()
  window.addEventListener('resize', resize)
  document.addEventListener('visibilitychange', onVisibilityChange)
  refreshTimer = setInterval(() => {
    if (document.visibilityState === 'visible') load()
  }, REFRESH_INTERVAL)
  await load()
})

onBeforeUnmount(() => {
  alive = false
  clearInterval(clockTimer)
  clearInterval(refreshTimer)
  clockTimer = null
  refreshTimer = null
  document.removeEventListener('visibilitychange', onVisibilityChange)
  window.removeEventListener('resize', resize)
  Object.values(charts).forEach((c) => c && c.dispose())
  charts = {}
})
</script>

<style scoped>
.screen {
  min-height: 100vh;
  background: radial-gradient(circle at 20% 0%, #11224a 0%, transparent 45%),
    radial-gradient(circle at 80% 100%, #0a3a44 0%, transparent 45%),
    #070d1c;
  color: #dbe7ff;
  padding: 16px 20px 28px;
  box-sizing: border-box;
}
.screen-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 4px 16px;
}
.screen-header .left {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 20px;
  font-weight: 700;
  letter-spacing: 1px;
}
.pulse {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: #28d6c4;
  box-shadow: 0 0 14px #28d6c4;
  animation: breathe 1.6s infinite ease-in-out;
}
@keyframes breathe {
  0%, 100% { opacity: 0.5; transform: scale(0.9); }
  50% { opacity: 1; transform: scale(1.2); }
}
.screen-header .right {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 13px;
  color: #93a4c3;
}
.stat-row {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 14px;
  margin-bottom: 14px;
}
.stat-card {
  background: linear-gradient(135deg, rgba(31, 111, 235, 0.18), rgba(40, 214, 196, 0.06));
  border: 1px solid rgba(77, 141, 255, 0.28);
  border-radius: 10px;
  padding: 14px 16px;
}
.stat-value {
  font-size: 26px;
  font-weight: 800;
  color: #ffffff;
  font-family: 'DIN Alternate', 'Microsoft YaHei', sans-serif;
}
.stat-label {
  color: #8ea3c6;
  font-size: 12px;
  margin-top: 4px;
}
.eval-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 26px;
  background: rgba(12, 22, 43, 0.75);
  border: 1px solid rgba(77, 141, 255, 0.18);
  border-radius: 10px;
  padding: 10px 14px;
  margin-bottom: 14px;
}
.eval-item {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 12px;
}
.eval-label {
  color: #7e93b8;
}
.eval-value {
  color: #dbe7ff;
  font-weight: 600;
  max-width: 420px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.eval-value.ok {
  color: #28d6c4;
}
.eval-value.warn {
  color: #ffc857;
}
.grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 14px;
}
.panel-box {
  grid-column: span 2;
  background: rgba(12, 22, 43, 0.85);
  border: 1px solid rgba(77, 141, 255, 0.18);
  border-radius: 10px;
  padding: 10px 12px 6px;
  height: 292px;
  display: flex;
  flex-direction: column;
}
.panel-box.wide {
  grid-column: span 3;
}
.panel-title {
  font-size: 13px;
  color: #a9bde0;
  font-weight: 600;
  padding-left: 8px;
  border-left: 3px solid #4d8dff;
  margin-bottom: 6px;
}
.chart {
  flex: 1;
  width: 100%;
  min-height: 0;
}
.hot-list {
  flex: 1;
  overflow: auto;
  padding-right: 4px;
}
.hot-item {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 9px 4px;
  border-bottom: 1px dashed rgba(147, 164, 195, 0.14);
}
.rank {
  width: 22px;
  height: 22px;
  border-radius: 6px;
  background: rgba(77, 141, 255, 0.18);
  color: #8ea3c6;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  flex-shrink: 0;
}
.rank.top {
  background: linear-gradient(135deg, #ffc857, #ff7b7b);
  color: #1a1a1a;
  font-weight: 700;
}
.hot-title {
  font-size: 13px;
  color: #dbe7ff;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 420px;
}
.hot-sub {
  font-size: 11px;
  color: #7e93b8;
  margin-top: 2px;
}
.hot-empty {
  color: #6b7f9e;
  text-align: center;
  padding-top: 40px;
  font-size: 13px;
}
.ai-tip {
  margin-top: 12px;
  font-size: 12px;
  color: #ffc857;
  background: rgba(255, 200, 87, 0.08);
  border: 1px solid rgba(255, 200, 87, 0.25);
  padding: 8px 12px;
  border-radius: 8px;
}
</style>
