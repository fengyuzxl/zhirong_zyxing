import { createApp } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import LoginView from './views/LoginView.vue'
import DashboardView from './views/DashboardView.vue'
import BusinessProcessView from './views/BusinessProcessView.vue'
import SystemView from './views/SystemView.vue'
import FinanceView from './views/FinanceView.vue'
import PaymentView from './views/PaymentView.vue'
import FinancingView from './views/FinancingView.vue'
import AiCenterView from './views/AiCenterView.vue'
import { session } from './session'
import './style.css'
import './process-flow-visual.css'

const PlaceholderView = {
  props: ['title', 'description'],
  template: `<section class="module-page"><p class="eyebrow">智融财脑 / {{ title }}</p><h1>{{ title }}</h1><p>{{ description }}</p><div class="placeholder">模块入口已建立。该页面由对应组员接续完成业务表单、列表和接口联调。</div></section>`
}

const routes = [
  { path: '/login', component: LoginView, meta: { public: true } },
  { path: '/', component: DashboardView },
  { path: '/business-process/:kind', component: BusinessProcessView, meta: { permission: 'finance:view' } },
  { path: '/system', component: SystemView, meta: { permission: 'system:view' } },
  { path: '/finance', component: FinanceView, meta: { permission: 'finance:view' } },
  { path: '/financing', component: FinancingView, meta: { permission: 'financing:view' } },
  { path: '/payment', component: PaymentView, meta: { permission: 'payment:view' } },
  { path: '/ai', component: AiCenterView, meta: { permission: 'ai:view' } },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({ history: createWebHistory(), routes })
router.beforeEach((to) => {
  if (!to.meta.public && !session.token) return '/login'
  if (to.path === '/login' && session.token) return '/'
  if (to.meta.permission && !session.menus.some(menu => menu.code === to.meta.permission)) return '/'
})

createApp(App).use(router).mount('#app')

import './interaction.css'
import './ai-actions.css'
import './ui-refresh.css'
import './platform-polish.css'

import './process.css'

import './finance-repair.css'
