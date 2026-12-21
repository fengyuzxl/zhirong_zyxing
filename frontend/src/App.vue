<script setup>
import { onMounted, onUnmounted, computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { LayoutGrid, Settings, Wallet, ChartNoAxesCombined, ShieldCheck, Sparkles, PanelLeft, LogOut, Search, Bell, UserRound, X } from 'lucide-vue-next'
import ProcessReturnBar from './components/ProcessReturnBar.vue'
import { clearSession, session, activity } from './session'

const route = useRoute()
const router = useRouter()
const collapsed = ref(localStorage.getItem('zhirong.sidebar') === 'compact')
watch(collapsed, value => localStorage.setItem('zhirong.sidebar', value ? 'compact' : 'wide'))
const content = ref(null)
watch(() => route.path, async () => {
  await nextTick()
  if (document.activeElement === document.body || document.activeElement?.closest('.rail')) {
    content.value?.focus({ preventScroll: true })
  }
})

function navigateStrip(event) {
  if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
  const strip = event.target.closest('.finance-tabs,.system-tabs,.ai-tabs,.ledger-links,.series-picker')
  if (!strip || !event.target.matches('button')) return
  const items = [...strip.querySelectorAll('button:enabled')]
  const index = items.indexOf(event.target)
  const target = { Home:0, End:items.length-1, ArrowLeft:index-1, ArrowRight:index+1 }[event.key]
  if (target == null) return
  event.preventDefault()
  const next = items[(target+items.length)%items.length]
  next.focus()
  next.click()
}
const menuItems = [
  { path: '/', name: '工作台', icon: LayoutGrid, color: '#087afa' },
  { path: '/finance', name: '财务管理', icon: Wallet, color: '#12a66d', code: 'finance:view' },
  { path: '/financing', name: '融资管理', icon: ChartNoAxesCombined, color: '#6557df', code: 'financing:view' },
  { path: '/payment', name: '支付风控', icon: ShieldCheck, color: '#ef8021', code: 'payment:view' },
  { path: '/ai', name: 'AI 中心', icon: Sparkles, color: '#a04adb', code: 'ai:view' },
  { path: '/system', name: '系统设置', icon: Settings, color: '#737886', code: 'system:view' }
]
const visibleMenuItems = computed(() => menuItems.filter(item => !item.code || session.menus.some(menu => menu.code === item.code)))
const finder=ref(null)
const term=ref('')
const destinations=computed(()=>{
  const items=[...visibleMenuItems.value]
  const more=[
    ['/finance','data','收支与往来'],['/finance','voucher','凭证管理'],['/finance','report','报表与预测'],
    ['/payment','orders','支付订单'],['/payment','risk','支付风险'],['/payment','reconciliation','自动对账'],
    ['/financing','applications','融资申请'],['/financing','products','融资产品库']
  ]
  for(const [path,tab,name] of more){
    if(!visibleMenuItems.value.some(m=>m.path===path))continue
    items.push({name,path:path+'?tab='+tab})
  }
  const text=term.value.trim()
  const matches=items.filter(x=>x.name.toLowerCase().includes(text.toLowerCase()))
  if(!text) return visibleMenuItems.value
  if(text) for(const [path,key,query,label] of [['/finance','data','transaction','入账流水'],['/payment','orders','orderNo','支付订单']]){
    if(visibleMenuItems.value.some(m=>m.path===path))matches.push({name:'在'+label+'中查找“'+text+'”',path:path+'?tab='+key+'&'+query+'='+encodeURIComponent(text)})
  }
  return matches
})
function find(){ term.value=''; finder.value?.showModal() }
function shortcut(e){
  if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='k' && finder.value && !document.querySelector('dialog[open]')){
    e.preventDefault()
    find()
  }
}
onMounted(()=>window.addEventListener('keydown',shortcut))
onUnmounted(()=>window.removeEventListener('keydown',shortcut))
const compactSystem = computed(() => visibleMenuItems.value.length > 5)
watch(() => [activity.message, activity.error], ([message, error], _, onCleanup) => {
  if (!message) return
  const timer = setTimeout(() => { activity.message = '' }, error ? 5000 : 3000)
  onCleanup(() => clearTimeout(timer))
})
async function logout() { clearSession(); await router.push('/login') }
</script>

<template>
  <RouterView v-if="route.path === '/login'" />
  <div v-else class="layout" :class="{ collapsed }">
    <a class="skip-nav" href="#main-content">跳到主要内容</a>
    <aside class="rail">
      <RouterLink class="identity" to="/" aria-label="智融财脑工作台"><img src="/mark.svg?v=3" alt=""><span>智融财脑</span></RouterLink>
      <nav aria-label="主导航">
        <RouterLink v-for="item in visibleMenuItems" :key="item.path" :to="item.path" :title="item.name" :aria-label="item.name"
          :class="{active:route.path===item.path, 'header-on-mobile':compactSystem && item.path==='/system'}" :style="{'--tint':item.color}">
          <i aria-hidden="true"><component :is="item.icon" :size="18" /></i><span>{{ item.name }}</span>
        </RouterLink>
      </nav>
      <div class="rail-user" :title="[session.user?.realName,...(session.user?.roles || [])].join(' · ')">{{session.user?.realName?.slice(0,1)||'管'}}</div>
      <button class="rail-toggle" :aria-expanded="!collapsed" :title="collapsed?'展开菜单':'收起菜单'" @click="collapsed=!collapsed">
        <PanelLeft :size="19"/><span>收起菜单</span>
      </button>
    </aside>
    <main ref="content" id="main-content" tabindex="-1" @keydown="navigateStrip">
      <header class="account-bar">
        <div class="brand-name">智融财脑</div><div class="company">{{ session.user?.enterpriseName }}</div>
        <button aria-label="查找业务或单据" @click="find"><Search :size="17"/><span class="search-caption">查找业务或单据</span><kbd>Ctrl K</kbd></button>
        <RouterLink to="/#pending" title="待跟进" aria-label="待跟进" style="color:inherit"><Bell :size="20"/></RouterLink>
        <dialog ref="finder" class="quick-find" aria-label="查找业务或单据" @click.self="finder.close()">
          <div class="book-line"><input v-model="term" autofocus type="search" aria-label="查找业务或单据" placeholder="搜索业务名称、流水号或订单号" @keydown.enter="!$event.isComposing && destinations.length && (finder.close(),router.push(destinations[0].path))"/>
          <button aria-label="关闭搜索" @click="finder.close()"><X/></button></div>
          <RouterLink v-for="item in destinations" :to="item.path" :key="item.path" @click="finder.close()">{{item.name}}</RouterLink>
          <p v-if="!destinations.length">没有匹配的业务</p>
        </dialog>
        <div class="avatar"><UserRound :size="17"/></div>
        <div class="account-name" :title="session.user?.roles?.join('、')">{{ session.user?.realName }} <small v-if="session.user?.roles?.length">{{session.user.roles.join("、")}}</small></div>
        <RouterLink v-if="compactSystem" class="mobile-settings" to="/system" aria-label="系统基础" title="系统基础">
          <Settings :size="20" aria-hidden="true"/>
        </RouterLink>
        <button class="exit" title="退出登录" aria-label="退出登录" @click="logout"><LogOut :size="17"/>退出登录</button>
      </header>
      <ProcessReturnBar /><RouterView />
      <div v-if="activity.message" class="interaction-toast" :class="{failed:activity.error}" :role="activity.error ? 'alert' : 'status'">{{activity.message}}</div>
    </main>
  </div>
</template>
