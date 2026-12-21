<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import ProcessDialog from '../components/ProcessDialog.vue'
import { api } from '../session'

const users = ref([]), roles = ref([]), audits = ref([]), business = ref([])
const error = ref(''), loading = ref(false), saving = ref(false)
const showCreate = ref(false), createError = ref('')
const active = ref('users'), search = ref('')
const tableWrap = ref(null)
const tabs = [
  { key: 'users', label: '企业账号' },
  { key: 'business', label: '业务总览' },
  { key: 'audits', label: '审计记录' },
]
const blankForm = () => ({
  username: '', realName: '', password: '',
  roleId: roles.value.find(role => role.roleCode === 'USER')?.id || '',
})
const form = ref(blankForm())
const adminCount = computed(() => users.value.filter(user => user.roles === '企业管理员' && user.status === 'ACTIVE').length)
const userCount = computed(() => users.value.filter(user => user.roles === '普通用户' && user.status === 'ACTIVE').length)
const metrics = computed(() => [
  { label: '企业账号', value: users.value.length },
  { label: '启用管理员', value: adminCount.value },
  { label: '启用普通用户', value: userCount.value },
  { label: '停用账号', value: users.value.filter(user => user.status !== 'ACTIVE').length },
])
const group = ref(0)
const visiblePasswords = ref([])
function togglePassword(id){
  visiblePasswords.value = visiblePasswords.value.includes(id) ? visiblePasswords.value.filter(key=>key!==id) : [...visiblePasswords.value,id]
}
watch([active, search, group],()=>{ visiblePasswords.value=[] })
const filteredUsers = computed(() => {
  const query = search.value.trim().toLowerCase()
  return users.value.filter(user => {
    if(group.value===1 && (user.status!=='ACTIVE' || user.roles!=='企业管理员')) return false
    if(group.value===2 && (user.status!=='ACTIVE' || user.roles!=='普通用户')) return false
    if(group.value===3 && user.status==='ACTIVE') return false
    return [user.username, user.realName, user.roles, user.status === 'ACTIVE' ? '启用' : '停用']
      .join(' ').toLowerCase().includes(query)
  })
})
const recentAudits = computed(() => audits.value.slice(0, 4))
const activeTitle = computed(() => tabs.find(tab => tab.key === active.value)?.label)
const listCount = computed(() => ({
  users: `共 ${filteredUsers.value.length} 个账号`,
  business: `共 ${business.value.length} 个用户`,
  audits: `共 ${audits.value.length} 条记录`,
}[active.value]))
const dateTime = (value, fallback = '—') => value ? String(value).replace('T', ' ').slice(0, 19) : fallback
const actionText = value => ({
  LOGIN: '登录系统', LOGOUT: '退出登录', CREATE_USER: '新增用户', TOGGLE_USER_STATUS: '更新账号状态',
  CHANGE_USER_ROLE: '修改角色', SYNC_TO_FINANCE: '同步财务流水', REVIEW_PAYMENT: '审核支付',
  APPLICATION_REVIEW: '融资进入审核', APPLICATION_APPROVE: '融资批准',
  APPLICATION_DISBURSE: '融资确认放款', CONFIRM_EQUITY_INVESTMENT: '确认股权投资',
}[value] || value)

async function loadUsers() {
  loading.value = true
  error.value = ''
  try {
    const [userRows, roleRows, auditRows, businessRows] = await Promise.all([
      api('/api/system/users'),
      api('/api/system/roles'),
      api('/api/system/users/audit-logs'),
      api('/api/system/users/business-overview'),
    ])
    users.value = userRows
    roles.value = roleRows
    audits.value = auditRows
    business.value = businessRows
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function toggleStatus(user) {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try {
    await api(`/api/system/users/${user.id}/toggle-status`, { method: 'POST' })
    await loadUsers()
  } catch (e) {
    error.value = e.message
  } finally {
    saving.value = false
  }
}

function openCreate() {
  form.value = blankForm()
  createError.value = ''
  showCreate.value = true
}

async function createUser() {
  if (saving.value) return
  saving.value = true
  createError.value = ''
  try {
    await api('/api/system/users', {
      method: 'POST',
      body: JSON.stringify({ ...form.value, roleId: Number(form.value.roleId) }),
    })
    showCreate.value = false
    form.value = blankForm()
    active.value = 'users'
    group.value = 0; search.value = ''
    await loadUsers()
  } catch (e) {
    createError.value = e.message
  } finally {
    saving.value = false
  }
}

async function changeRole(user, event) {
  const select = event.target
  if (saving.value || Number(select.value) === Number(user.roleId)) return
  saving.value = true
  error.value = ''
  try {
    await api(`/api/system/users/${user.id}/role`, {
      method: 'POST',
      body: JSON.stringify({ roleId: Number(select.value) }),
    })
    await loadUsers()
  } catch (e) {
    select.value = user.roleId
    error.value = e.message
  } finally {
    saving.value = false
  }
}

watch([active, search, group], () => tableWrap.value?.scrollTo({ top: 0, left: 0 }), { flush: 'post' })
onMounted(loadUsers)
</script>

<template>
  <section class="system-desk module-canvas">
    <div class="system-desk-heading">
      <h1>系统设置</h1>
      <div class="system-tools">
        <button class="system-button" :disabled="loading || saving" @click="loadUsers">{{ loading ? '加载中…' : '刷新数据' }}</button>
        <button class="system-button system-button-primary" :disabled="loading || saving || !roles.length" @click="openCreate">新增用户</button>
      </div>
    </div>

    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <nav class="system-tabs" aria-label="系统基础视图">
          <button v-reveal-active v-for="tab in tabs" :key="tab.key" class="system-button" :aria-pressed="active === tab.key" @click="active = tab.key">
            {{ tab.label }}
          </button>
        </nav>


    <div class="system-grid">
      <section class="system-surface system-main" aria-labelledby="system-list-title">
        <div class="system-surface-heading system-list-heading">
          <h2 id="system-list-title">{{ activeTitle }}</h2>
          <input v-if="active === 'users'" v-model="search" class="system-search" type="search"
            aria-label="搜索企业账号" placeholder="搜索用户名、姓名或角色" />
        </div>


        <div v-if="active==='users'" role="group" class="account-filters" aria-label="按角色和状态筛选">
          <button v-for="(metric,index) in metrics" :key="metric.label" @click="group=index" :aria-pressed="group===index">
            {{index===0?'全部账号':metric.label}} <b>{{loading && !users.length?'—':metric.value}}</b>
          </button>
        </div>
        <div ref="tableWrap" class="system-table-wrap" tabindex="0" :aria-label="activeTitle + '列表'" :aria-busy="loading">
          <table v-if="active === 'users'" class="system-table accounts-table">
            <thead><tr><th>用户名</th><th>姓名</th><th>角色</th><th>状态</th><th>最近登录</th><th>初始密码</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="user in filteredUsers" :key="user.id">
                <th scope="row">{{ user.username }}</th>
                <td>{{ user.realName }}</td>
                <td>
                  <select class="system-role-select" :aria-label="user.username + '的角色'" :value="user.roleId"
                    :disabled="saving || loading" @change="changeRole(user, $event)">
                    <option v-for="role in roles" :key="role.id" :value="role.id">{{ role.roleName }}</option>
                  </select>
                </td>
                <td><span :class="['system-status', user.status === 'ACTIVE' ? 'is-good' : '']">{{ user.status === 'ACTIVE' ? '启用' : '停用' }}</span></td>
                <td class="system-nowrap">{{ dateTime(user.lastLoginAt, '从未登录') }}</td>
                <td><code><button v-if="user.displayPassword" :aria-label="(visiblePasswords.includes(user.id)?'隐藏':'查看')+user.username+'的初始密码'" class="password-view" @click="togglePassword(user.id)">{{visiblePasswords.includes(user.id)?user.displayPassword:'••••••'}}</button><span v-else>—</span></code></td>
                <td><button class="system-button system-row-button" :disabled="saving || loading" @click="toggleStatus(user)">{{ user.status === 'ACTIVE' ? '停用' : '启用' }}</button></td>
              </tr>
              <tr v-if="!filteredUsers.length"><td colspan="7" class="system-empty">{{ loading ? '正在加载账号…' : search || group ? '没有符合筛选条件的账号。' : '暂无企业账号。' }}</td></tr>
            </tbody>
          </table>

          <table v-else-if="active === 'business'" class="system-table business-table">
            <thead><tr><th>用户</th><th>财务流水</th><th>记账凭证</th><th>融资需求</th><th>融资申请</th><th>支付订单</th><th>待处理支付</th><th>最近操作</th></tr></thead>
            <tbody>
              <tr v-for="item in business" :key="item.id">
                <th scope="row">{{ item.realName || item.username }}<small v-if="item.realName">{{ item.username }}</small></th>
                <td>{{ item.cashCount }}</td><td>{{ item.voucherCount }}</td><td>{{ item.financingNeedCount }}</td>
                <td>{{ item.financingApplicationCount }}</td><td>{{ item.paymentOrderCount }}</td>
                <td><span :class="['system-status', item.paymentPendingCount ? 'is-pending' : '']">{{ item.paymentPendingCount }}</span></td>
                <td class="system-nowrap">{{ dateTime(item.latestActionAt, '暂无操作') }}</td>
              </tr>
              <tr v-if="!business.length"><td colspan="8" class="system-empty">{{ loading ? '正在加载业务数据…' : '暂无办理记录。' }}</td></tr>
            </tbody>
          </table>

          <table v-else class="system-table audit-table">
            <thead><tr><th>时间</th><th>操作人</th><th>动作</th><th>对象</th><th>结果</th><th>来源地址</th></tr></thead>
            <tbody>
              <tr v-for="(item, index) in audits" :key="item.id ?? index">
                <td class="system-nowrap">{{ dateTime(item.createdAt) }}</td><td>{{ item.operatorName }}</td>
                <td>{{ actionText(item.actionCode) }}</td><td>{{ item.objectType }}</td>
                <td><span :class="['system-status', item.resultStatus === 'SUCCESS' ? 'is-good' : '']">{{ item.resultStatus === 'SUCCESS' ? '成功' : item.resultStatus }}</span></td>
                <td>{{ item.ipAddress || '—' }}</td>
              </tr>
              <tr v-if="!audits.length"><td colspan="6" class="system-empty">{{ loading ? '正在加载审计记录…' : '暂无审计记录。' }}</td></tr>
            </tbody>
          </table>
        </div>
        <div class="system-list-footer">{{ listCount }}</div>
      </section>

      <div class="system-sidebar">
        <section class="system-surface" aria-labelledby="system-roles-title">
          <div class="system-surface-heading"><h2 id="system-roles-title">角色权限</h2></div>
          <ul class="system-side-list">
            <li>
              <span class="system-role-mark" aria-hidden="true">管</span>
              <div><strong>企业管理员</strong><p>管理账号与角色，处理审核和风控事项。</p></div>
            </li>
            <li>
              <span class="system-role-mark system-role-mark-user" aria-hidden="true">用</span>
              <div><strong>普通用户</strong><p>查看业务数据，按权限发起和跟踪办理。</p></div>
            </li>
          </ul>
        </section>
        <section class="system-surface system-recent" aria-labelledby="system-recent-title">
          <div class="system-surface-heading"><h2 id="system-recent-title">最近审计</h2><button class="system-button system-row-button" @click="active = 'audits'">查看全部</button></div>
          <ul v-if="recentAudits.length" class="system-side-list system-audit-list">
            <li v-for="(item, index) in recentAudits" :key="item.id ?? index">
              <div><strong>{{ actionText(item.actionCode) }}</strong><p>{{ item.operatorName }} · {{ dateTime(item.createdAt) }}</p></div>
            </li>
          </ul>
          <p v-else class="system-empty">{{ loading ? '正在加载…' : '暂无审计记录。' }}</p>
        </section>
      </div>
    </div>

    <ProcessDialog title="新增用户" :open="showCreate" :busy="saving" @close="showCreate = false">
      <form id="system-create-user" class="system-create-form" @submit.prevent="createUser">
        <label>登录用户名<input v-model.trim="form.username" required autocomplete="off" /></label>
        <label>姓名<input v-model.trim="form.realName" required /></label>
        <label>初始密码<input v-model="form.password" required type="password" minlength="6" autocomplete="new-password" placeholder="至少 6 位" /></label>
        <label>角色<select v-model="form.roleId" required><option v-for="role in roles" :key="role.id" :value="role.id">{{ role.roleName }}</option></select></label>
      </form>
      <p v-if="createError" class="form-error" role="alert">{{ createError }}</p>
      <template #actions>
        <button class="system-button" :disabled="saving" @click="showCreate = false">取消</button>
        <button class="system-button system-button-primary" type="submit" form="system-create-user" :disabled="saving">{{ saving ? '保存中…' : '新增用户' }}</button>
      </template>
    </ProcessDialog>
  </section>
</template>

<style scoped>
.system-desk {
  --system-ink: #132b46;
  --system-blue: #225ba6;
  --system-line: #d7e2f1;
  --system-muted: #4e657f;
  box-sizing: border-box;
  padding: 22px clamp(16px, 2.2vw, 36px) 28px;
  color: var(--system-ink);
}
.system-desk-heading, .system-tools, .system-surface-heading, .system-tabs {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.system-desk-heading { justify-content: space-between; margin-bottom: 18px; }
.system-desk-heading h1 { margin: 0; font-size: clamp(30px, 3vw, 42px); line-height: 1.15; letter-spacing: -.02em; }
.system-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 38px;
  margin: 0;
  padding: 7px 12px;
  border: 1px solid var(--system-line);
  border-radius: 7px;
  background: white;
  box-shadow: none;
  color: var(--system-blue);
  font: inherit;
  font-size: 14px;
  font-weight: 650;
  white-space: nowrap;
}
.system-button:hover:not(:disabled) { border-color: #91b5e1; background: #eaf2ff; color: #164780; }
.system-button:disabled { opacity: .56; cursor: default; }
.system-button-primary, .system-button[aria-pressed="true"] { border-color: var(--system-blue); color: white; background: var(--system-blue); }
.system-button-primary:hover:not(:disabled), .system-button[aria-pressed="true"]:hover:not(:disabled) { color: white; background: #194c8b; }
.system-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  margin: 0 0 16px;
  overflow: hidden;
  border: 1px solid var(--system-line);
  border-radius: 10px;
  background: white;
}
.system-metrics > div { padding: 15px 17px 16px; }
.system-metrics > div + div { border-left: 1px solid var(--system-line); }
.system-metrics > div:first-child { color: white; background: #173657; }
.system-metrics dt { font-size: 13px; font-weight: 650; color: var(--system-muted); }
.system-metrics > div:first-child dt { color: #e0ebf7; }
.system-metrics dd { margin: 7px 0 0; font-size: clamp(21px, 2vw, 29px); font-weight: 700; line-height: 1.2; font-variant-numeric: tabular-nums; }
.system-grid { display: grid; grid-template-columns: minmax(0, 1fr) minmax(235px, 27%); gap: 16px; }
.system-sidebar { display: grid; gap: 14px; min-width: 0; }
.system-surface { min-width: 0; overflow: hidden; border: 1px solid var(--system-line); border-radius: 10px; background: #fff; }
.system-surface-heading { box-sizing: border-box; min-height: 62px; justify-content: space-between; padding: 14px 16px 12px; }
.system-surface-heading h2 { margin: 0; color: var(--system-ink); font-size: 19px; line-height: 1.4; }
.system-tabs { padding: 0 16px 12px; }
.system-search, .system-role-select, .system-create-form :is(input, select) {
  min-height: 36px;
  min-width: 0;
  border: 1px solid #c9d8eb;
  border-radius: 7px;
  padding: 6px 9px;
  color: var(--system-ink);
  background: white;
  font: inherit;
  font-size: 14px;
}
.system-search { width: min(100%, 245px); }
.system-table-wrap { overflow: auto; max-height: min(560px, 62dvh); }
.system-table { width: 100%; border-collapse: separate; border-spacing: 0; margin: 0; border-radius: 0; overflow: visible; font-size: 14px; }
.accounts-table, .business-table { min-width: 680px; }
.audit-table { min-width: 610px; }
.system-table thead th {
  position: sticky;
  z-index: 1;
  top: 0;
  padding: 10px 12px;
  color: var(--system-muted);
  background: #f3f6fb;
  text-align: left;
  white-space: nowrap;
}
.system-table tbody :is(th, td) { padding: 10px 12px; text-align: left; vertical-align: middle; border-bottom: 1px solid #e9eef6; }
.system-table tbody th { color: var(--system-ink); font-weight: 650; background: transparent; }
.system-table tbody tr:nth-child(even) { background: #f9fbfe; }
.system-table tbody tr:hover { background: #eef5fe; }
.system-table small { display: block; color: var(--system-muted); font-size: 12px; }
.system-role-select { min-height: 34px; padding-block: 5px; }
.system-row-button { min-height: 32px; padding: 4px 9px; font-size: 13px; }
.system-nowrap { white-space: nowrap; font-variant-numeric: tabular-nums; }
.system-status { display: inline-block; padding: 3px 7px; border-radius: 6px; background: #eef2f7; color: #4f637d; white-space: nowrap; font-size: 12px; font-weight: 650; }
.system-status.is-good { background: #e4f4ed; color: #17664f; }
.system-status.is-pending { background: #fff1db; color: #895009; }
.system-list-footer, .system-empty { margin: 0; padding: 11px 16px; color: var(--system-muted); font-size: 13px; }
.system-list-footer { border-top: 1px solid #e9eef6; }
.system-side-list { list-style: none; padding: 0; margin: 0; }
.system-side-list li { display: flex; align-items: flex-start; gap: 10px; padding: 12px 16px; border-top: 1px solid #e9eef6; }
.system-side-list strong { color: var(--system-ink); font-size: 14px; overflow-wrap: anywhere; }
.system-side-list p { margin: 3px 0 0; color: var(--system-muted); font-size: 13px; line-height: 1.45; overflow-wrap: anywhere; }
.system-role-mark { display: grid; place-items: center; flex: 0 0 31px; height: 31px; border-radius: 7px; color: var(--system-blue); background: #eaf2ff; font-weight: 750; }
.system-role-mark-user { color: #17664f; background: #e4f4ed; }
.system-create-form { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
.system-create-form label { display: grid; gap: 5px; min-width: 0; color: var(--system-ink); font-size: 14px; font-weight: 650; }
.system-desk :is(button, input, select):focus-visible { outline: 2px solid #3778ce; outline-offset: 1px; }
@media (min-width: 1021px) {
  .system-desk { display: flex; flex-direction: column; height: max(680px, calc(100dvh - 74px)); }
  .system-desk-heading, .system-metrics, .system-surface-heading, .system-tabs, .system-list-footer { flex: none; }
  .system-grid { flex: 1 1 auto; min-height: 0; grid-template-rows: minmax(0, 1fr); }
  .system-main, .system-recent { display: flex; flex-direction: column; min-height: 0; }
  .system-sidebar { min-height: 0; grid-template-rows: auto minmax(0, 1fr); }
  .system-table-wrap { flex: 1 1 auto; min-height: 0; max-height: none; }
  .system-audit-list { flex: 1 1 auto; display: grid; grid-auto-rows: minmax(48px, 1fr); overflow: auto; }
}
@media (max-width: 1020px) {
  .system-grid { grid-template-columns: minmax(0, 1fr); }
  .system-sidebar { grid-template-columns: repeat(2, minmax(0, 1fr)); align-items: start; }
}
@media (max-width: 560px) {
  .system-desk { padding: 16px 14px 24px; }
  .system-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .system-metrics > div:nth-child(3) { border-left: 0; }
  .system-metrics > div:nth-child(n+3) { border-top: 1px solid var(--system-line); }
  .system-sidebar, .system-create-form { grid-template-columns: minmax(0, 1fr); }
  .system-tools { gap: 6px; }
  .system-tabs { gap: 5px; }
  .system-tabs .system-button { padding-inline: 8px; }
}
</style>
