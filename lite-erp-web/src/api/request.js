import axios from 'axios'
import { ElMessage } from 'element-plus'

/** 统一的接口根路径：部署在子路径或反代到别处时，用 VITE_API_BASE 覆盖，不必改代码 */
export const apiBase = import.meta.env.VITE_API_BASE || '/api'

const request = axios.create({
  baseURL: apiBase,
  timeout: 20000
})

/**
 * 给非 axios 的调用（如 SSE 流式问答用的 fetch）复用同一套鉴权头。
 * 组件里不要再自己去读 localStorage——两份实现迟早漂移。
 */
export function authHeaders(extra = {}) {
  const token = localStorage.getItem('liteerp_token')
  return token ? { ...extra, Authorization: `Bearer ${token}` } : extra
}

/** 401 的统一处理：清 token、回登录页、提示一次。 */
export function onUnauthorized() {
  localStorage.removeItem('liteerp_token')
  if (!location.hash.includes('/login')) {
    location.hash = '#/login'
  }
  ElMessage.error('登录已过期，请重新登录')
}

request.interceptors.request.use((config) => {
  const token = localStorage.getItem('liteerp_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

request.interceptors.response.use(
  (response) => {
    const body = response.data
    // 非统一响应结构（如文件流）直接返回
    if (body === null || typeof body !== 'object' || !('code' in body)) {
      return body
    }
    if (body.code === 0) {
      return body.data
    }
    if (body.code === 401) {
      onUnauthorized()
      return Promise.reject(new Error(body.msg || '登录已过期'))
    }
    // silent：由调用方自行把错误落到字段上，不再弹全局提示
    if (!response.config?.silent) {
      ElMessage({ type: 'error', message: body.msg || '请求失败', duration: 5000, showClose: true })
    }
    return Promise.reject(new Error(body.msg || '请求失败'))
  },
  (error) => {
    const status = error.response?.status
    const silent = error.config?.silent
    if (status === 401) {
      onUnauthorized()
    } else if (silent) {
      // 交给调用方处理，不弹提示
    } else if (status === 403) {
      ElMessage({ type: 'error', message: '无访问权限', duration: 5000, showClose: true })
    } else {
      ElMessage({
        type: 'error',
        message: error.response?.data?.msg || error.message || '网络异常',
        duration: 5000,
        showClose: true
      })
    }
    return Promise.reject(error)
  }
)

export default request