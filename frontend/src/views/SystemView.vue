<script setup>
import { computed, onMounted, ref } from 'vue'
import { api } from '../session'

const users = ref([]), roles = ref([]), audits = ref([]), business = ref([]), error = ref(''), loading = ref(false)
const form = ref({ username: '', realName: '', password: '', roleId: '' })
const adminCount = computed(() => users.value.filter(x => x.roles === '企业管理员' && x.status === 'ACTIVE').length)
const userCount = computed(() => users.value.filter(x => x.roles === '普通用户' && x.status === 'ACTIVE').length)
const actionText = value => ({ LOGIN: '登录系统', LOGOUT: '退出登录', CREATE_USER: '新增用户', TOGGLE_USER_STATUS: '更新账号状态', CHANGE_USER_ROLE: '修改角色', SYNC_TO_FINANCE: '同步财务流水', REVIEW_PAYMENT: '审核支付', APPLICATION_REVIEW: '融资进入审核', APPLICATION_APPROVE: '融资批准', APPLICATION_DISBURSE: '融资确认放款', CONFIRM_EQUITY_INVESTMENT: '确认股权投资' }[value] || value)

async function loadUsers() {
  loading.value = true; error.value = ''
  try {
    const result = await Promise.all([api('/api/system/users'), api('/api/system/roles'), api('/api/system/users/audit-logs'), api('/api/system/users/business-overview')])
    ;[users.value, roles.value, audits.value, business.value] = result
    if (!form.value.roleId) form.value.roleId = roles.value.find(x => x.roleCode === 'USER')?.id || ''
  } catch (e) { error.value = e.message } finally { loading.value = false }
}
async function toggleStatus(user) { try { await api(`/api/system/users/${user.id}/toggle-status`, { method: 'POST' }); await loadUsers() } catch (e) { error.value = e.message } }
async function createUser() { try { await api('/api/system/users', { method: 'POST', body: JSON.stringify({ ...form.value, roleId: Number(form.value.roleId) }) }); form.value = { username: '', realName: '', password: '', roleId: roles.value.find(x => x.roleCode === 'USER')?.id || '' }; await loadUsers() } catch (e) { error.value = e.message } }
async function changeRole(user, event) { try { await api(`/api/system/users/${user.id}/role`, { method: 'POST', body: JSON.stringify({ roleId: Number(event.target.value) }) }); await loadUsers() } catch (e) { error.value = e.message } }
onMounted(loadUsers)
</script>

<template>
  <section class="system-page">
    <header class="system-header">
      <div><p class="eyebrow">系统基础 / 账号安全与访问控制</p><h1>用户与权限管理</h1><p>采用“管理员、普通用户”两级权限模型；业务数据按企业隔离，关键管理操作自动留存审计记录。</p></div>
      <button class="secondary" @click="loadUsers" :disabled="loading">{{ loading ? '加载中…' : '刷新数据' }}</button>
    </header>
    <p v-if="error" class="form-error">{{ error }}</p>

    <div class="permission-summary">
      <article><span>启用管理员</span><strong>{{ adminCount }}</strong><small>拥有系统管理和全部业务操作权限</small></article>
      <article><span>启用普通用户</span><strong>{{ userCount }}</strong><small>可浏览财务、融资、支付与 AI 业务数据</small></article>
      <article><span>访问控制</span><strong>两级</strong><small>页面菜单、操作按钮和后端接口三层校验</small></article>
    </div>

    <div class="permission-grid">
      <article class="permission-card admin"><div class="role-icon">管</div><div><h2>管理员</h2><p>企业管理者或项目负责人使用。</p><ul><li>查看并管理全部业务模块</li><li>新增用户、修改角色、启用或停用账号</li><li>审核凭证、处理风险、执行对账与管理操作</li></ul></div></article>
      <article class="permission-card user"><div class="role-icon">用</div><div><h2>普通用户</h2><p>企业一般业务人员统一使用，不再细分财务、融资、支付等身份。</p><ul><li>浏览工作台、财务、融资、支付和 AI 模块</li><li>查看报表、预测、订单、风险和申请进度</li><li>不可访问系统管理，也不可执行审核、扫描、停用等管理操作</li></ul></div></article>
    </div>

    <article class="panel user-create-panel"><div><h2>新增用户</h2><p>新建账号默认分配为普通用户；仅在确有管理职责时分配管理员角色。</p></div><form class="user-form" @submit.prevent="createUser"><input v-model.trim="form.username" required placeholder="登录用户名"/><input v-model.trim="form.realName" required placeholder="姓名"/><input v-model="form.password" required type="password" minlength="6" placeholder="初始密码（至少 6 位）"/><select v-model="form.roleId"><option v-for="role in roles" :key="role.id" :value="role.id">{{ role.roleName }}</option></select><button>新增用户</button></form></article>

    <article class="panel"><div class="panel-title"><div><h2>企业账号列表</h2><p>初始密码仅用于本地初始化；角色变更在用户下一次重新登录时生效，系统始终保留至少一名启用管理员。</p></div></div><table><thead><tr><th>用户名</th><th>初始密码</th><th>姓名</th><th>角色</th><th>账号状态</th><th>最近登录</th><th>管理操作</th></tr></thead><tbody><tr v-for="user in users" :key="user.id"><td>{{ user.username }}</td><td><code class="password-cell">{{ user.displayPassword }}</code></td><td>{{ user.realName }}</td><td><select class="role-select" :value="user.roleId" @change="changeRole(user, $event)"><option v-for="role in roles" :key="role.id" :value="role.id">{{ role.roleName }}</option></select></td><td><span :class="['badge', user.status === 'ACTIVE' ? 'active' : 'disabled']">{{ user.status === 'ACTIVE' ? '启用' : '停用' }}</span></td><td>{{ user.lastLoginAt || '从未登录' }}</td><td><button class="text-action" @click="toggleStatus(user)">{{ user.status === 'ACTIVE' ? '停用账号' : '启用账号' }}</button></td></tr></tbody></table></article>

    <article class="panel business-overview"><div class="panel-title"><div><h2>全局业务办理总览</h2><p>按账号统计已发起的财务流水、凭证、融资需求、融资申请和支付订单；管理员可据此掌握用户办理进度。</p></div></div><table><thead><tr><th>用户</th><th>财务流水</th><th>记账凭证</th><th>融资需求</th><th>融资申请</th><th>支付订单</th><th>待处理支付</th><th>最近操作</th></tr></thead><tbody><tr v-for="item in business" :key="item.id"><td><strong>{{ item.realName }}</strong><small class="detail-text">{{ item.username }}</small></td><td>{{ item.cashCount }}</td><td>{{ item.voucherCount }}</td><td>{{ item.financingNeedCount }}</td><td>{{ item.financingApplicationCount }}</td><td>{{ item.paymentOrderCount }}</td><td><span :class="['badge', item.paymentPendingCount ? 'warning' : 'active']">{{ item.paymentPendingCount }}</span></td><td>{{ item.latestActionAt || '暂无操作' }}</td></tr></tbody></table></article>

    <article class="panel audit-panel"><div class="panel-title"><div><h2>最近关键业务与权限审计</h2><p>记录登录、权限变更，以及支付确认、融资放款、股权到账同步财务等关键业务操作，便于持续追溯。</p></div></div><table><thead><tr><th>时间</th><th>操作人</th><th>动作</th><th>对象</th><th>结果</th><th>来源地址</th></tr></thead><tbody><tr v-for="item in audits" :key="`${item.createdAt}-${item.actionCode}-${item.operatorName}`"><td>{{ item.createdAt }}</td><td>{{ item.operatorName }}</td><td>{{ actionText(item.actionCode) }}</td><td>{{ item.objectType }}</td><td><span class="badge active">{{ item.resultStatus === 'SUCCESS' ? '成功' : item.resultStatus }}</span></td><td>{{ item.ipAddress || '—' }}</td></tr><tr v-if="!audits.length"><td colspan="6" class="empty-cell">暂无审计记录</td></tr></tbody></table></article>
  </section>
</template>

