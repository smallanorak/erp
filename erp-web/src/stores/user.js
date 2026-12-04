import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { authApi } from '../api'

export const useUserStore = defineStore('user', () => {
  const token = ref(localStorage.getItem('liteerp_token') || '')
  const user = ref(JSON.parse(localStorage.getItem('liteerp_user') || 'null'))

  const isLoggedIn = computed(() => !!token.value)
  const isAdmin = computed(() => user.value?.admin === true)

  async function login(payload) {
    const data = await authApi.login(payload)
    token.value = data.token
    user.value = data.user
    localStorage.setItem('liteerp_token', data.token)
    localStorage.setItem('liteerp_user', JSON.stringify(data.user))
    return data
  }

  async function refresh() {
    if (!token.value) return
    try {
      user.value = await authApi.me()
      localStorage.setItem('liteerp_user', JSON.stringify(user.value))
    } catch (e) {
      logout()
    }
  }

  function logout() {
    token.value = ''
    user.value = null
    localStorage.removeItem('liteerp_token')
    localStorage.removeItem('liteerp_user')
  }

  return { token, user, isLoggedIn, isAdmin, login, refresh, logout }
})