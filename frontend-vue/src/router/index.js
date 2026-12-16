import { createRouter, createWebHashHistory } from 'vue-router'
import { consumeUrlToken, getToken } from '../auth/token'

const routes = [
  { path: '/login', component: () => import('../views/Login.vue'), meta: { public: true } },
  { path: '/dashboard', component: () => import('../views/Dashboard.vue') },
  {
    path: '/',
    component: () => import('../layout/MainLayout.vue'),
    redirect: '/notices',
    children: [
      { path: 'notices', component: () => import('../views/NoticeList.vue'), meta: { title: '公告中心' } },
      { path: 'notices/new', component: () => import('../views/NoticeEdit.vue'), meta: { title: '发布公告', roles: ['PUBLISHER', 'ADMIN'] } },
      { path: 'notices/:id/edit', component: () => import('../views/NoticeEdit.vue'), meta: { title: '编辑公告', roles: ['PUBLISHER', 'ADMIN'] } },
      { path: 'notices/:id', component: () => import('../views/NoticeDetail.vue'), meta: { title: '公告详情' } },
      { path: 'recommend', component: () => import('../views/Recommend.vue'), meta: { title: '为你推荐' } },
      { path: 'search', component: () => import('../views/Search.vue'), meta: { title: '语义搜索' } },
      { path: 'favorites', component: () => import('../views/Favorites.vue'), meta: { title: '我的收藏' } },
      { path: 'subscription', component: () => import('../views/Subscription.vue'), meta: { title: '订阅设置' } },
      { path: 'notifications', component: () => import('../views/Notifications.vue'), meta: { title: '消息通知' } },
      { path: 'admin', component: () => import('../views/Admin.vue'), meta: { title: '管理后台', roles: ['ADMIN'] } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/notices' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

// 嵌入式客户端（PyQt QWebEngine）通过 Authorization 请求头注入登录态，URL 中不再携带 token
function isEmbedded(to) {
  if (to.query.embed === '1') {
    sessionStorage.setItem('embed-mode', '1')
    return true
  }
  return sessionStorage.getItem('embed-mode') === '1'
}

router.beforeEach((to) => {
  // 兼容既有的 ?token= 链接：只把 token 消费到内存，并立即从 URL 中移除，
  // 避免 token 进入浏览器历史、访问日志和 localStorage
  if (to.query.token) {
    consumeUrlToken(to.query.token)
    const query = { ...to.query }
    delete query.token
    return { path: to.path, query, hash: to.hash, replace: true }
  }
  if (to.meta.public) {
    return true
  }
  if (!getToken()) {
    if (isEmbedded(to)) {
      return true
    }
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  const user = JSON.parse(localStorage.getItem('user') || 'null')
  if (to.meta.roles && user && !to.meta.roles.includes(user.role)) {
    return '/notices'
  }
  return true
})

export default router
