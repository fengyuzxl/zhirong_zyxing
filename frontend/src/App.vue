<script setup>
import ProcessReturnBar from './components/ProcessReturnBar.vue'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { clearSession, session, activity } from './session'

const route = useRoute()
const router = useRouter()
const collapsed = ref(false)
const isLogin = computed(() => route.path === '/login')
const menuItems = [
  { path: '/', name: '工作台', icon: '⌂', code: 'dashboard:view' }, { path: '/system', name: '系统基础', icon: '⚙', code: 'system:view' },
  { path: '/finance', name: '财务管理', icon: '▣', code: 'finance:view' }, { path: '/financing', name: '融资管理', icon: '⌁', code: 'financing:view' },
  { path: '/payment', name: '支付风控', icon: '¥', code: 'payment:view' }, { path: '/ai', name: 'AI 能力中心', icon: '✦', code: 'ai:view' }
]
const visibleMenuItems = computed(() => menuItems.filter(item => item.code === 'dashboard:view' || session.menus.some(menu => menu.code === item.code)))
watch(() => [activity.pending, activity.message, activity.error], ([pending, message, error], _, onCleanup) => {
  if (pending || !message) return
  const timer = setTimeout(() => { activity.message = '' }, error ? 7500 : 3500)
  onCleanup(() => clearTimeout(timer))
})
async function logout() { clearSession(); await router.push('/login') }
</script>

<template>
  <RouterView v-if="isLogin" />
  <div v-else class="layout" :class="{ collapsed }">
    <aside><div class="brand"><b>智</b><span>智融财脑</span></div><nav><RouterLink v-for="item in visibleMenuItems" :key="item.path" :to="item.path" :aria-label="item.name" :class="{ active: route.path === item.path }"><i aria-hidden="true">{{ item.icon }}</i><span>{{ item.name }}</span></RouterLink></nav><button class="collapse" @click="collapsed = !collapsed">{{ collapsed ? '›' : '‹ 收起菜单' }}</button></aside>
    <main><header><span>企业：{{ session.user?.enterpriseName }}</span><span>{{ session.user?.realName }}（{{ session.user?.roles?.join('、') }}）</span><button class="link-button" @click="logout">退出登录</button></header><ProcessReturnBar /><RouterView /><div v-if="!activity.pending && activity.message" class="interaction-toast" :class="{failed:activity.error}" role="status" aria-live="polite">{{activity.message}}</div></main>
  </div>
</template>
