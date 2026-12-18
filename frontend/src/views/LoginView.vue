<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, saveSession } from '../session'
const route = useRoute()
const switchingEquityAccount = typeof route.query.equityEvent === 'string'
const router = useRouter(); const mode = ref('login'); const username = ref(switchingEquityAccount ? '' : 'admin'); const password = ref(switchingEquityAccount ? '' : 'Admin@123'); const realName = ref(''); const error = ref(''); const notice = ref(''); const loading = ref(false)
async function submit() {
  error.value = ''; notice.value = ''; loading.value = true
  try {
    if (mode.value === 'register') {
      await api('/api/auth/register', { method: 'POST', body: JSON.stringify({ username: username.value, realName: realName.value, password: password.value }) })
      notice.value = '注册成功。该账号为普通用户，请使用账号密码登录。'; mode.value = 'login'; password.value = ''
    } else {
      const response = await fetch('/api/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ username: username.value, password: password.value }) })
      const text = await response.text(); const body = text ? JSON.parse(text) : null
      if (!response.ok || !body?.success) throw new Error(body?.message || `后端服务未正常响应（HTTP ${response.status}）。请检查 IDEA 后端启动日志。`)
      saveSession(body.data)
      const eventId = route.query.equityEvent
      if (switchingEquityAccount && /^\d+$/.test(eventId)) {
        await router.replace({ path: '/business-process/equity', query: { step: 'terms', eventId } })
      } else {
        await router.replace(switchingEquityAccount ? '/business-process/equity' : '/')
      }
    }
  } catch (e) { error.value = e instanceof SyntaxError ? '后端返回了无法识别的响应，请检查 IDEA 后端启动日志。' : e.message } finally { loading.value = false }
}
function switchMode(next) { mode.value = next; error.value = ''; notice.value = ''; if (next === 'login') { username.value = 'admin'; password.value = 'Admin@123' } else { username.value = ''; password.value = ''; realName.value = '' } }
</script>
<template><main class="login-page"><section class="login-panel"><div class="login-brand"><b>智</b><div><h1>{{ mode === 'login' ? '智融财脑' : '注册普通用户' }}</h1><p>{{ mode === 'login' ? 'AI 驱动的企业财务与融资管理平台' : '注册后可查看本人业务办理信息与进度' }}</p></div></div><form @submit.prevent="submit"><label>用户名<input v-model.trim="username" autocomplete="username" placeholder="请输入用户名" required /></label><label v-if="mode === 'register'">姓名<input v-model.trim="realName" placeholder="请输入姓名" required /></label><label>密码<input v-model="password" type="password" :autocomplete="mode === 'login' ? 'current-password' : 'new-password'" placeholder="至少 6 位密码" minlength="6" required /></label><p v-if="error" class="form-error">{{ error }}</p><p v-if="notice" class="form-notice">{{ notice }}</p><button :disabled="loading">{{ loading ? '处理中…' : mode === 'login' ? '登录系统' : '注册账号' }}</button></form><p v-if="mode === 'login'" class="login-tip">初始管理员：admin / Admin@123</p><button class="switch-auth" type="button" @click="switchMode(mode === 'login' ? 'register' : 'login')">{{ mode === 'login' ? '没有账号？注册普通用户' : '已有账号？返回登录' }}</button></section></main></template>
