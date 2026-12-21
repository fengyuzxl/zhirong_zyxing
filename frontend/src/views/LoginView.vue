<script setup>
import { Eye, EyeOff } from 'lucide-vue-next'
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, saveSession } from '../session'
const reveal = ref(false)
const route = useRoute()
const cloud = import.meta.env.VITE_CLOUD === 'true'
const switchingEquityAccount = typeof route.query.equityEvent === 'string'
const router = useRouter(); const mode = ref('login'); const username = ref(cloud || switchingEquityAccount ? '' : 'admin'); const password = ref(cloud || switchingEquityAccount ? '' : 'Admin@123'); const realName = ref(''); const error = ref(''); const notice = ref(''); const loading = ref(false)
async function submit() {
  if (loading.value) return
  error.value = ''; notice.value = ''; loading.value = true
  try {
    if (mode.value === 'register') {
      await api('/api/auth/register', { method: 'POST', body: JSON.stringify({ username: username.value, realName: realName.value, password: password.value }) })
      notice.value = '注册成功。该账号为普通用户，请使用账号密码登录。'; mode.value = 'login'; reveal.value = false; password.value = ''
    } else {
      const response = await fetch('/api/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ username: username.value, password: password.value }) })
      const text = await response.text(); const body = text ? JSON.parse(text) : null
      if (!response.ok || !body?.success) throw new Error(body?.message || `服务暂时不可用（HTTP ${response.status}）。请稍后重试。`)
      saveSession(body.data)
      const eventId = route.query.equityEvent
      if (switchingEquityAccount && /^\d+$/.test(eventId)) {
        await router.replace({ path: '/business-process/equity', query: { step: 'terms', eventId } })
      } else {
        await router.replace(switchingEquityAccount ? '/business-process/equity' : '/')
      }
    }
  } catch (e) { error.value = e instanceof TypeError || e instanceof SyntaxError ? '暂时无法连接服务，请检查网络或稍后重试。' : e.message } finally { loading.value = false }
}
function switchMode(next) { reveal.value = false; mode.value = next; error.value = ''; notice.value = ''; if (next === 'login') { username.value = cloud || switchingEquityAccount ? '' : 'admin'; password.value = cloud || switchingEquityAccount ? '' : 'Admin@123' } else { username.value = ''; password.value = ''; realName.value = '' } }
</script>

<template>
  <main class="auth">
    <section class="auth-sheet">
      <img src="/mark.svg?v=3" width="72" height="72" alt="">
      <h1>{{ mode === 'login' ? '智融财脑' : '注册普通用户' }}</h1>
      <p>{{ mode === 'login' ? '企业财务与融资管理平台' : '查看本人业务办理信息与进度' }}</p>
      <form :aria-busy="loading" @submit.prevent="submit">
        <label>用户名<input v-model.trim="username" autocomplete="username" placeholder="请输入用户名" required></label>
        <label v-if="mode === 'register'">姓名<input v-model.trim="realName" autocomplete="name" placeholder="请输入姓名" required></label>
        <div class="password-field">
          <label>密码<input v-model="password" :type="reveal ? 'text' : 'password'" :autocomplete="mode === 'login' ? 'current-password' : 'new-password'" :placeholder="mode === 'login' ? '请输入密码' : '至少 6 位密码'" minlength="6" required></label>
          <button type="button" :aria-label="reveal?'隐藏密码':'显示密码'" @click="reveal=!reveal"><component :is="reveal?EyeOff:Eye" :size="19"/></button>
        </div>
        <p v-if="error" class="form-error" role="alert">{{ error }}</p>
        <p v-if="notice" class="form-notice" role="status">{{ notice }}</p>
        <button class="primary" :disabled="loading">{{ loading ? '处理中…' : mode === 'login' ? '登录' : '注册账号' }}</button>
      </form>
      <button v-if="!cloud" class="change-mode" :disabled="loading" @click="switchMode(mode === 'login' ? 'register' : 'login')">{{ mode === 'login' ? '注册普通用户' : '返回登录' }}</button>
      <details v-if="!cloud && mode === 'login' && !switchingEquityAccount"><summary>演示账号</summary><div>admin / Admin@123</div><button type="button" @click="username='admin';password='Admin@123';reveal=false;error=''">填入管理员账号</button></details>
    </section>
  </main>
</template>
