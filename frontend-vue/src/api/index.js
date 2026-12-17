import axios from 'axios'
import { ElMessage } from 'element-plus'
import { clearTokens, getToken } from '../auth/token'

// 所有请求统一走 /api, 由 vite 代理转发到 SpringBoot
const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '/api',
  timeout: 15000
})

http.interceptors.request.use((config) => {
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body.code !== 'undefined') {
      if (body.code !== 200) {
        ElMessage.error(body.message || '请求失败')
        return Promise.reject(new Error(body.message || '请求失败'))
      }
      return body.data
    }
    return body
  },
  (error) => {
    const status = error.response?.status
    if (status === 401) {
      clearTokens()
      if (!location.hash.includes('/login')) {
        location.hash = '#/login'
      }
      ElMessage.error('登录已过期，请重新登录')
    } else {
      ElMessage.error(error.response?.data?.message || error.message || '网络异常')
    }
    return Promise.reject(error)
  }
)

export const api = {
  // 认证
  login: (data) => http.post('/auth/login', data),
  me: () => http.get('/auth/me'),

  // 公告
  notices: (params) => http.get('/notices', { params }),
  notice: (id) => http.get(`/notices/${id}`),
  createNotice: (data) => http.post('/notices', data),
  updateNotice: (id, data) => http.put(`/notices/${id}`, data),
  submitNotice: (id) => http.post(`/notices/${id}/submit`),
  withdrawNotice: (id) => http.post(`/notices/${id}/withdraw`),
  approve: (id, comment) => http.post(`/notices/${id}/approve`, { comment }),
  reject: (id, comment) => http.post(`/notices/${id}/reject`, { comment }),
  pending: () => http.get('/notices/pending'),
  versions: (id) => http.get(`/notices/${id}/versions`),
  favorite: (id) => http.post(`/notices/${id}/favorite`),
  favorites: () => http.get('/notices/favorites'),
  semanticSearch: (params) => http.get('/notices/search', { params }),

  // 订阅与行为
  subscription: () => http.get('/subscriptions/me'),
  saveSubscription: (data) => http.put('/subscriptions/me', data),
  tags: () => http.get('/tags'),
  behavior: (data) => http.post('/behaviors', data),

  // 推荐
  recommend: (limit = 10) => http.get('/recommend', { params: { limit } }),

  // 推送
  notifications: () => http.get('/push/notifications'),
  readNotification: (id) => http.post(`/push/notifications/${id}/read`),
  pushTasks: (limit = 200) => http.get('/push/tasks', { params: { limit } }),
  dispatch: () => http.post('/push/dispatch'),

  // 统计大屏
  dashboard: () => http.get('/stats/dashboard'),

  // AI
  aiPreview: (data) => http.post('/ai/preview', data),
  aiDuplicate: (data) => http.post('/ai/duplicate', data),

  // 管理
  users: () => http.get('/users'),
  updateRole: (id, role) => http.put(`/users/${id}/role?role=${role}`),
  logs: (params) => http.get('/logs', { params })
}
