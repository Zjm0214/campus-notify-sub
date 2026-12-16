import { defineStore } from 'pinia'
import { api } from '../api'
import { clearTokens, getToken } from '../auth/token'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: getToken(),
    user: JSON.parse(localStorage.getItem('user') || 'null')
  }),
  getters: {
    role: (state) => state.user?.role || '',
    isStudent: (state) => state.user?.role === 'STUDENT',
    isPublisher: (state) => ['PUBLISHER', 'ADMIN'].includes(state.user?.role),
    isAdmin: (state) => state.user?.role === 'ADMIN'
  },
  actions: {
    async login(form) {
      const data = await api.login(form)
      this.token = data.token
      this.user = data.user
      localStorage.setItem('token', data.token)
      localStorage.setItem('user', JSON.stringify(data.user))
      return data
    },
    async refresh() {
      const user = await api.me()
      this.user = user
      localStorage.setItem('user', JSON.stringify(user))
    },
    logout() {
      this.token = ''
      this.user = null
      clearTokens()
    }
  }
})
