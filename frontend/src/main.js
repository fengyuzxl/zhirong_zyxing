import { createApp } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import LoginView from './views/LoginView.vue'
import { session } from './session'
import './style.css'
import './process-flow-visual.css'

const routes = [
  { path: '/login', component: LoginView, meta: { public: true } },
  { path: '/', component: () => import('./views/DashboardView.vue') },
  { path: '/business-process/:kind', component: () => import('./views/BusinessProcessView.vue'), meta: { permission: 'finance:view' } },
  { path: '/system', component: () => import('./views/SystemView.vue'), meta: { permission: 'system:view' } },
  { path: '/finance', component: () => import('./views/FinanceView.vue'), meta: { permission: 'finance:view' } },
  { path: '/financing', component: () => import('./views/FinancingView.vue'), meta: { permission: 'financing:view' } },
  { path: '/payment', component: () => import('./views/PaymentView.vue'), meta: { permission: 'payment:view' } },
  { path: '/ai', component: () => import('./views/AiCenterView.vue'), meta: { permission: 'ai:view' } },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({ history: createWebHistory(), routes,
  scrollBehavior(to, from, saved) {
    if (to.hash==='#pending') return {el:'#pending',top:16}
    if (to.hash==='#flow') return {el:'#flow',top:16}
    if (saved) return saved
    if (to.path !== from.path || to.query.view !== from.query.view) return { top: 0 }
  } })
router.beforeEach((to) => {
  if (!to.meta.public && !session.token) return '/login'
  if (to.path === '/login' && session.token) return '/'
  if (to.meta.permission && !session.menus.some(menu => menu.code === to.meta.permission)) return '/'
})

const pageNames = {
  '/login':'账号登录', '/':'工作台', '/finance':'财务管理', '/financing':'融资管理',
  '/payment':'支付风控', '/ai':'AI 能力中心', '/system':'系统基础'
}
router.afterEach((to, from, failure) => {
  if (!failure) document.title = (to.query.view === 'sources' ? '数据与来源' : pageNames[to.path] || '业务办理') + ' · 智融财脑'
})

// Keep the current option visible when a deep link opens a scrollable tab strip.
function revealActive(el) {
  if (el.getAttribute('aria-pressed') !== 'true') return
  const strip = el.parentElement
  if (!strip || strip.scrollWidth <= strip.clientWidth) return
  const bounds = strip.getBoundingClientRect()
  const tab = el.getBoundingClientRect()
  if (tab.left < bounds.left || tab.right > bounds.right) {
    strip.scrollLeft += tab.left - bounds.left - (bounds.width - tab.width) / 2
  }
}
createApp(App).directive('modal', {
  mounted(el) { el.showModal() },
  beforeUnmount(el) { el.close() }
}).directive('reveal-active', {
  mounted: revealActive,
  updated: revealActive
}).use(router).mount('#app')

import './interaction.css'
import './ai-actions.css'
import './ui-refresh.css'
import './platform-polish.css'

import './process.css'

import './finance-repair.css'
import './apple.css'
import './cobalt.css'
