import { reactive } from 'vue'

function readSession() {
  try {
    const saved = JSON.parse(localStorage.getItem('zhirong-session') || 'null')
    if (saved?.token && saved.user && Array.isArray(saved.menus)) return saved
  } catch { /* A malformed session must not block the sign-in screen. */ }
}
const saved = readSession()
export const session = reactive(saved || { token: '', user: null, menus: [] })

export function saveSession(payload) {
  activity.message = ''
  session.token = payload.token
  session.user = payload.user
  session.menus = payload.menus || []
  localStorage.setItem('zhirong-session', JSON.stringify(payload))
}

export function clearSession() {
  activity.message = ''
  session.token = ''
  session.user = null
  session.menus = []
  localStorage.removeItem('zhirong-session')
}

export const activity = reactive({ pending: 0, message: '', error: false })
const writes = new Set()
export async function api(path, options = {}) {
  const method = (options.method || 'GET').toUpperCase()
  const mutation = method !== 'GET'
  const key = method + ':' + path
  if (mutation && writes.has(key)) throw new Error('该操作正在处理中，请勿重复提交')
  if (mutation) writes.add(key)
  activity.pending++
  try {
    const headers = { ...(options.headers || {}) }
    if (session.token) headers.Authorization = `Bearer ${session.token}`
    if (options.body && !(options.body instanceof FormData)) headers['Content-Type'] = 'application/json'
    const response = await fetch(path, { ...options, headers })
    if (import.meta.env.VITE_CLOUD === 'true' && response.status === 401 && session.token) {
      clearSession()
      window.location.replace('/login')
    }
    const contentType = response.headers.get('content-type') || ''
    const body = contentType.includes('application/json')
      ? await response.json()
      : { success: false, message: await response.text() || '服务返回了非 JSON 响应' }
    if (!response.ok || !body.success) throw new Error(body.message || '请求失败')
    if (mutation) { activity.error = false; activity.message = body.data?.message || '操作已完成' }
    return body.data
  } catch (error) {
    if (error instanceof TypeError && error.message === 'Failed to fetch') error.message = '网络连接失败，请检查网络后重试。'
    activity.error = true; activity.message = error.message || '请求失败，请重试'
    throw error
  } finally {
    activity.pending--
    if (mutation) writes.delete(key)
  }
}
