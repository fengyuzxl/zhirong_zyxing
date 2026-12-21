<script setup>
import { vLocateRecord } from '../locateRecord'
import DetailDialog from '../components/DetailDialog.vue'
import FollowUpDetail from '../components/FollowUpDetail.vue'
import FollowUpList from '../components/FollowUpList.vue'
import { useFollowUpPage } from '../useFollowUpPage'
import AiInsightReport from '../components/AiInsightReport.vue'
import BusinessWorkbench from '../components/BusinessWorkbench.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, session } from '../session'

const pageRoute = useRoute()
const router = useRouter()
const tabs = [{ key: 'overview', label: '支付驾驶舱' }, { key: 'orders', label: '支付订单' }, { key: 'channels', label: '渠道与路由' }, { key: 'reconciliation', label: '自动对账' }, { key: 'risk', label: '支付风控' }]
const active = ref('overview'), loading = ref(false), error = ref(''), overview = ref({}), channels = ref([]), methods = ref([]), orders = ref([]), transactions = ref([]), reconciliation = ref([]), risks = ref([]), route = ref(null), routeTrialResult = ref(null), routeTrialMessage = ref('请从下方选择一个渠道，开始独立试算。'), routeTrial = ref({ amount: '', currency: 'CNY' }), selectedRouteChannel = ref(null), reconResult = ref(null), riskScan = ref(null), checkout = ref(null), checkoutResult = ref(null), orderQuery = ref(''), riskQuery = ref(''), reconDetails = ref([]), selectedBatch = ref(''), showRiskGuide = ref(false), currencyHint = ref(''), payables = ref([]), fundingSources = ref([]), aiInsights = ref({ insights: [], dataSources: [] }), moduleAi = ref(null), moduleAiLoading = ref(false)
const canWrite = computed(() => ['企业管理员', '普通用户'].some(role => session.user?.roles?.includes(role)))
const isAdmin = computed(() => session.user?.roles?.includes('企业管理员'))
const followingRisks = computed(() => active.value === 'risk' && pageRoute.query.followUp === 'riskCount')
const followingDifferences = computed(() => active.value === 'reconciliation' && pageRoute.query.followUp === 'differenceCount')
const inFollowUp = computed(() => followingRisks.value || followingDifferences.value)
const isPendingRisk = item => ['OPEN', 'REVIEWING'].includes(item.status)
const pendingDifferences = ref([])
const differenceSearch = ref('')
const filteredDifferences = computed(() => {
  const query = differenceSearch.value.trim().toLowerCase()
  return query ? pendingDifferences.value.filter(row =>
    [row.orderNo, row.channelOrderNo, row.batchNo, row.differenceReason].join(' ').toLowerCase().includes(query),
  ) : pendingDifferences.value
})
const { page: differencePage, pageSize: differencePageSize, rows: shownDifferences, total: differenceTotal, totalPages: differencePages } =
  useFollowUpPage(filteredDifferences, differenceSearch)
const pendingDifferenceLoading = ref(false)
const pendingDifferenceError = ref('')
const chosenRisk = ref(null)
const chosenDifference = ref(null)
const detailBusy = ref(false)
const detailError = ref('')
const differenceEvidence = ref('')
const differenceComment = ref('')
watch([followingDifferences, reconciliation, () => overview.value.differenceCount], async ([following, batches, count], _, onCleanup) => {
  pendingDifferences.value = []
  pendingDifferenceError.value = ''
  pendingDifferenceLoading.value = false
  if (!following || !count) return
  let current = true
  onCleanup(() => { current = false })
  pendingDifferenceLoading.value = true
  try {
    const details = await Promise.all(batches.filter(batch => Number(batch.differenceCount) > 0).map(async batch => {
      const rows = await api(`/api/payment/reconciliation/${encodeURIComponent(batch.batchNo)}/details`)
      return rows.filter(row => row.status === 'OPEN').map(row => ({ ...row, batchNo: batch.batchNo }))
    }))
    if (current) pendingDifferences.value = details.flat()
  } catch (e) {
    if (current) pendingDifferenceError.value = e.message
  } finally {
    if (current) pendingDifferenceLoading.value = false
  }
})
const differenceOrder = computed(() => {
  const item = chosenDifference.value
  if (!item) return null
  return orders.value.find(row => row.status === 'SUCCESS' && [item.orderNo, item.channelOrderNo].includes(row.orderNo))
})
function openRiskDetail(item) {
  detailError.value = ''
  chosenRisk.value = item
}
function openDifferenceDetail(item) {
  detailError.value = ''
  differenceEvidence.value = ''
  differenceComment.value = ''
  chosenDifference.value = item
}
async function saveFollowUp(action, close) {
  if (!isAdmin.value || detailBusy.value) return
  detailBusy.value = true
  detailError.value = ''
  try {
    await action()
    close()
    await loadAll()
  } catch (e) {
    detailError.value = e.message
  } finally {
    detailBusy.value = false
  }
}
function submitRisk(action) {
  const id = chosenRisk.value?.id
  if (!id) return
  return saveFollowUp(
    () => api(`/api/payment/risks/${id}/handle?action=${action}`, { method: 'POST' }),
    () => { chosenRisk.value = null },
  )
}
function submitDifference() {
  if (!chosenDifference.value || !differenceOrder.value || !differenceEvidence.value || !differenceComment.value) return
  const evidence = differenceEvidence.value
  const comment = differenceComment.value
  return saveFollowUp(
    () => api(`/api/flow/payment/${differenceOrder.value.id}/differences/${chosenDifference.value.id}/resolve`, {
      method: 'POST', body: JSON.stringify({ evidence, comment }),
    }),
    () => { chosenDifference.value = null },
  )
}
const orderForm = ref({ payeePartnerId: '2', payableId: '', amount: '', purpose: '供应商货款支付', paymentMethodId: '', currency: 'CNY', fundingApplicationId: '' })
const partnerOptions = ref([])
const currency = value => new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY', minimumFractionDigits: 2 }).format(Number(value || 0))
const percent = value => `${(Number(value || 0) * 100).toFixed(1)}%`
const orderStatus = value => ({ CREATED: '已创建', SUBMITTED: '待支付', PAYING: '支付中', PAYMENT_REVIEW: '待管理员确认', SUCCESS: '支付成功', FAILED: '支付失败', CLOSED: '已关闭' }[value] || value)
const riskLevel = value => ({ LOW: '低风险', MEDIUM: '中风险', HIGH: '高风险' }[value] || value)
const riskRule = value => ({ LARGE_PAYMENT: '大额支付', HIGH_FREQUENCY: '高频支付', NIGHT_PAYMENT: '夜间支付', ABNORMAL_CHANNEL: '异常渠道', DUPLICATE_PAYMENT: '重复付款', BLACKLIST: '黑名单命中' }[value] || value)
const differenceType = value => ({ PLATFORM_ONLY: '平台未达', CHANNEL_ONLY: '渠道未达', AMOUNT_MISMATCH: '金额不一致', TIME_MISMATCH: '时间不一致' }[value] || value)
const dateTime = value => value ? String(value).replace('T', ' ').slice(0, 19) : '—'
const amountOrDash = value => value == null ? '—' : currency(value)
const riskSections = computed(() => {
  const risk = chosenRisk.value
  if (!risk) return []
  const order = orders.value.find(row => row.id === risk.orderId)
  return [{ fields: [
    ['关联订单', risk.orderNo], ['收款方', order?.payeeName], ['订单金额', amountOrDash(risk.amount)],
    ['支付用途', order?.purpose], ['风险规则', riskRule(risk.ruleCode)], ['风险等级', riskLevel(risk.riskLevel)],
    ['风险得分', risk.riskScore], ['状态', risk.status === 'REVIEWING' ? '核查中' : '待处理'],
    ['发现时间', dateTime(risk.createdAt)], ['风险原因', risk.reasonText],
  ] }]
})
const differenceSections = computed(() => {
  const item = chosenDifference.value
  if (!item) return []
  return [
    { fields: [['差异类型', differenceType(item.differenceType)], ['判定依据', item.differenceReason]] },
    { title: '平台交易', fields: [
      ['订单号', item.orderNo], ['交易号', item.transactionNo], ['金额', amountOrDash(item.platformAmount)],
      ['交易时间', dateTime(item.platformCallbackAt || item.platformRequestAt)],
    ] },
    { title: '渠道账单', fields: [
      ['渠道', item.channelName], ['订单号', item.channelOrderNo], ['交易号', item.channelTransactionNo],
      ['账单导入批次', item.importBatchNo], ['金额', amountOrDash(item.channelAmount)],
      ['交易时间', dateTime(item.channelTransactionTime)],
    ] },
  ]
})
const reconStatus = value => ({ COMPLETED: '已完成', RUNNING: '执行中', PENDING: '待执行', FAILED: '失败' }[value] || value)
const filteredOrders = computed(() => { const q=orderQuery.value.trim().toLowerCase(); return !q?orders.value:orders.value.filter(x=>[x.orderNo,x.payeeName,x.purpose,x.channelName,x.status,x.amount].join(' ').toLowerCase().includes(q)) })
const filteredRisks = computed(() => {
  const rows = followingRisks.value ? risks.value.filter(isPendingRisk) : risks.value
  const query = riskQuery.value.trim().toLowerCase()
  return query ? rows.filter(x => [x.orderNo, x.ruleCode, riskRule(x.ruleCode), x.reasonText, x.status].join(' ').toLowerCase().includes(query)) : rows
})
const { page: riskPage, pageSize: riskPageSize, rows: shownRisks, total: riskTotal, totalPages: riskPages } =
  useFollowUpPage(filteredRisks, riskQuery)
const payableOptions = computed(() => payables.value.filter(x => ['OPEN','PARTIAL','OVERDUE'].includes(x.status) && Number(x.totalAmount) > Number(x.settledAmount)))
const selectedPayable = computed(() => payableOptions.value.find(item => Number(item.id) === Number(orderForm.value.payableId)))
function goToOrder(item){ orderQuery.value=item.orderNo || String(item.orderId||''); active.value='orders'; window.scrollTo({top:0,behavior:'smooth'}) }
function supportedCurrencies(item) { try { return Array.isArray(item?.supportedCurrencies) ? item.supportedCurrencies : JSON.parse(item?.supportedCurrencies || '[]') } catch { return [] } }
function supportsCurrency(item, value = orderForm.value.currency) { return supportedCurrencies(item).includes(value) }
function syncMethodForCurrency(showHint = false) { const current = methods.value.find(item => Number(item.id) === Number(orderForm.value.paymentMethodId)); if (current && supportsCurrency(current)) return; const compatible = methods.value.find(item => supportsCurrency(item)); if (!compatible) { error.value = `暂无支持 ${orderForm.value.currency} 的支付方式`; return } orderForm.value.paymentMethodId = compatible.id; route.value = null; if (showHint) currencyHint.value = `已自动切换为“${compatible.methodName}”，该方式支持 ${orderForm.value.currency} 结算。` }
function onCurrencyChange () { error.value = ''; syncMethodForCurrency(true) }
function chooseMethod (item) { if (!supportsCurrency(item)) { currencyHint.value = `“${item.methodName}”不支持 ${orderForm.value.currency}；请切换币种或使用可用的支付方式。`; return } orderForm.value.paymentMethodId = item.id; currencyHint.value = ''; route.value = null }
function choosePayable () { const item = payableOptions.value.find(x => Number(x.id) === Number(orderForm.value.payableId)); if (!item) return; orderForm.value.payeePartnerId = String(item.partnerId); if (!orderForm.value.amount) orderForm.value.amount = Number(item.totalAmount) - Number(item.settledAmount); orderForm.value.purpose = '结算应付款 ' + item.businessNo }
function clearPayableLink () { orderForm.value.payableId = ''; orderForm.value.amount = ''; orderForm.value.purpose = '供应商货款支付'; currencyHint.value = '' }

async function loadAll() { loading.value = true; error.value = ''; try { const data = await Promise.all([api('/api/payment/overview'), api('/api/payment/channels'), api('/api/payment/methods'), api('/api/payment/orders'), api('/api/payment/transactions'), api('/api/payment/reconciliation'), api('/api/payment/risks'), api('/api/finance/master-data'), api('/api/finance/receivable-payable'), api('/api/payment/funding-sources'), api('/api/payment/ai-insights')]); [overview.value, channels.value, methods.value, orders.value, transactions.value, reconciliation.value, risks.value, { partners: partnerOptions.value }, payables.value, fundingSources.value, aiInsights.value] = data; if (!orderForm.value.paymentMethodId) orderForm.value.paymentMethodId = methods.value[0]?.id || ''; syncMethodForCurrency() } catch (e) { error.value = e.message } finally { loading.value = false } }
async function generatePaymentAi(type) { const questions={route:'请基于当前支付渠道能力、订单状态和币种限制，生成路由选择建议，并说明费率、成功率、时效与风险的权衡。',risk:'请汇总当前支付订单、开放风险事件与待确认事项，按紧急程度生成管理员处理清单。',recon:'请解读当前自动对账结果和差异，说明每类差异可能原因、核验步骤及后续处理建议。'}; moduleAiLoading.value=true; moduleAi.value=null; error.value=''; try { moduleAi.value=await api('/api/ai/ask',{method:'POST',body:JSON.stringify({sceneCode:'PAYMENT_EXPLAIN',question:questions[type]+' 请按以下报告结构详细输出：一、结论摘要；二、关键指标与数据依据；三、问题成因与待核验假设；四、按紧急程度列出的行动清单（每项说明责任角色、操作步骤、完成标准和建议时限）；五、风险与数据限制。不得虚构缺失数值、材料或已完成操作，必须区分系统流程、导入、手工、演示和模拟数据；不充足的数据明确写无法判断。'})}) } catch(e){error.value=e.message} finally {moduleAiLoading.value=false} }
async function recommendRoute() { if (!Number(orderForm.value.amount)) { error.value = '请先输入支付金额，再试算智能路由'; return } try { route.value = await api(`/api/payment/channels/recommend?amount=${encodeURIComponent(orderForm.value.amount)}&currency=${encodeURIComponent(orderForm.value.currency)}`) } catch (e) { error.value = e.message } }
function inspectChannel (channel) { selectedRouteChannel.value = channel; routeTrialResult.value = null; routeTrialMessage.value = `已选择“${channel.channelName}”。输入金额后点击“开始完整试算”，不会创建订单。`; error.value = '' }
function runRouteTrial () { const channel = selectedRouteChannel.value; const amount = Number(routeTrial.value.amount); if (!channel) { routeTrialMessage.value = '请先从下方选择一个渠道，再执行试算。'; return } if (!amount || amount <= 0) { routeTrialMessage.value = '请输入大于 0 的模拟金额后再试算。'; return } const currencyCode=routeTrial.value.currency; const candidates=channels.value.map(item=>{const currencyOk=supportedCurrencies(item).includes(currencyCode);const limitOk=!Number(item.singleLimit||0)||amount<=Number(item.singleLimit);const fee=amount*Number(item.feeRate||0)+Number(item.fixedFee||0);const riskPenalty=item.riskLevel==='HIGH'?35:item.riskLevel==='MEDIUM'?15:0;const score=currencyOk&&limitOk?Math.max(0,Number(item.successRate||0)*100-Number(item.feeRate||0)*3000-Number(item.avgResponseMs||0)/25-riskPenalty+Math.max(0,30-Number(item.priorityNo||30))):0;return {...item,currencyOk,limitOk,fee,score,eligible:currencyOk&&limitOk}}).sort((a,b)=>b.score-a.score); const selected=candidates.find(x=>Number(x.id)===Number(channel.id)); const best=candidates.find(x=>x.eligible); if(!selected?.eligible){routeTrialResult.value={channelName:channel.channelName,amount,currency:currencyCode,eligible:false,candidates,reason:!selected.currencyOk?`${channel.channelName} 不支持 ${currencyCode} 结算`:`试算金额超过 ${channel.channelName} 的单笔限额`};routeTrialMessage.value='试算已完成：当前渠道不可承载该笔交易，请查看候选渠道比较。';return} const expectedSettlement=amount+selected.fee; const riskScore=Math.round((1-Number(selected.successRate||0))*100+(selected.riskLevel==='LOW'?5:selected.riskLevel==='MEDIUM'?20:40)); routeTrialResult.value={channelName:channel.channelName,amount,currency:currencyCode,eligible:true,estimatedFee:selected.fee,expectedSettlement,riskScore,successRate:selected.successRate,avgResponseMs:selected.avgResponseMs,candidates,bestChannel:best?.channelName,callbackSimulated:false,steps:['币种与单笔限额校验通过','按费率和固定费用计算渠道成本','按成功率、响应时间、优先级和风险等级计算评分','仅完成模拟，不生成支付订单或资金流水']}; routeTrialMessage.value='完整路由试算已完成，结果和候选渠道比较已更新。' }
function simulateRouteCallback () { if(!routeTrialResult.value?.eligible) return; routeTrialResult.value.callbackSimulated=true; routeTrialResult.value.steps=[...routeTrialResult.value.steps,'已模拟渠道回调：验签成功，等待真实订单进入管理员核验流程']; routeTrialMessage.value='已模拟渠道回调。该结果仅用于演示，不会写入订单、交易或对账数据。' }
function resetRouteTrial () { routeTrial.value={amount:'',currency:'CNY'};routeTrialResult.value=null;selectedRouteChannel.value=null;routeTrialMessage.value='试算已重置。请选择渠道重新开始。' }
async function createOrder() { try { const result = await api('/api/payment/orders', { method: 'POST', body: JSON.stringify({ ...orderForm.value, payeePartnerId: Number(orderForm.value.payeePartnerId), payableId: orderForm.value.payableId ? Number(orderForm.value.payableId) : null, paymentMethodId: orderForm.value.paymentMethodId ? Number(orderForm.value.paymentMethodId) : null, fundingApplicationId: orderForm.value.fundingApplicationId ? Number(orderForm.value.fundingApplicationId) : null, amount: Number(orderForm.value.amount) }) }); route.value = { ...result.recommendedChannel, fxRate: result.fxRate, settlementAmount: result.settlementAmount }; if (result.autoRouted) { orderForm.value.paymentMethodId = result.paymentMethodId; currencyHint.value = '订单已自动使用兼容当前币种的支付方式创建。' } orderForm.value.amount = ''; await loadAll(); active.value = 'orders' } catch (e) { error.value = e.message } }
async function createPaymentFundingNeed (id) { try { const result = await api(`/api/financing/needs/from-payment/${id}`, { method: 'POST' }); window.alert(result.message || '已创建资金保障需求'); await loadAll() } catch (e) { error.value = e.message } }
async function orderAction(id, action) { try { await api(`/api/payment/orders/${id}/${action}`, { method: 'POST' }); await loadAll() } catch (e) { error.value = e.message } }
async function reviewPayment(id, action) {
  try {
    await api(`/api/payment/orders/${id}/review?action=${action}`, { method: 'POST' })
    const target = orders.value.find(order => order.id === id)
    if (action === 'approve' && String(id) === pageRoute.query.returnOrderId &&
        target?.orderNo === pageRoute.query.orderNo) {
      await router.push({ path: '/business-process/payment', query: { step: 'close', orderId: String(id) } })
    } else {
      await loadAll()
    }
  } catch (e) {
    error.value = e.message
  }
}
async function closeDraft (id) { const reason = window.prompt('请输入关闭此未提交草稿的原因：'); if (!reason?.trim()) return; try { await api(`/api/payment/orders/${id}/close?reason=${encodeURIComponent(reason.trim())}`, { method: 'POST' }); await loadAll() } catch (e) { error.value = e.message } }
async function openCheckout (id) { try { confirmError.value = ''; checkoutResult.value = null; checkout.value = await api(`/api/payment/orders/${id}/checkout`, { method: 'POST' }); await loadAll() } catch (e) { error.value = e.message } }
const confirming = ref(false)
const confirmError = ref('')
async function confirmCheckout () {
  if (confirming.value) return
  confirming.value = true
  confirmError.value = ''
  try { checkoutResult.value = await api(`/api/payment/checkouts/${checkout.value.id}/confirm`, { method: 'POST' }); await loadAll() } catch (e) { confirmError.value = e.message } finally { confirming.value = false } }
async function runRecon() { try { reconResult.value = await api('/api/payment/reconciliation/run', { method: 'POST' }); await loadAll(); await showReconDetails(reconResult.value.batchNo) } catch (e) { error.value = e.message } }
async function scanRisks() { try { riskScan.value = await api('/api/payment/risks/scan', { method: 'POST' }); await loadAll() } catch (e) { error.value = e.message } }
async function handleRisk(id, action) { try { await api(`/api/payment/risks/${id}/handle?action=${action}`, { method: 'POST' }); await loadAll() } catch (e) { error.value = e.message } }
const reconDetailOpen=ref(false),reconDetailLoading=ref(false),reconDetailError=ref('')
let reconDetailVersion=0
async function showReconDetails(batchNo) { const version=++reconDetailVersion;selectedBatch.value=batchNo;reconDetails.value=[];reconDetailError.value='';reconDetailOpen.value=true;if(!batchNo){reconDetailLoading.value=false;return}reconDetailLoading.value=true;try{const rows=await api(`/api/payment/reconciliation/${encodeURIComponent(batchNo)}/details`);if(version===reconDetailVersion)reconDetails.value=rows}catch(e){if(version===reconDetailVersion)reconDetailError.value=e.message}finally{if(version===reconDetailVersion)reconDetailLoading.value=false} }

function applyPayableQuery () {
  const payableId = String(pageRoute.query.payableId || '')
  if (!payableId || !payableOptions.value.some(item => String(item.id) === payableId)) return
  active.value = 'orders'
  if (String(orderForm.value.payableId) !== payableId) {
    orderForm.value.payableId = payableId
    orderForm.value.amount = ''
    choosePayable()
    currencyHint.value = `已带入财务应付款 ${pageRoute.query.sourceBusinessNo || ''}。创建订单后会出现在下方订单列表；提交订单后进入“待支付”。`
  }
}
function applyRouteQuery () { if (pageRoute.query.tab && tabs.some(tab => tab.key === pageRoute.query.tab)) active.value = pageRoute.query.tab; if (pageRoute.query.payableId) active.value = 'orders'; orderQuery.value = String(pageRoute.query.orderNo || ''); riskQuery.value = String(pageRoute.query.riskOrderNo || ''); if (payables.value.length) applyPayableQuery() }
watch(() => pageRoute.fullPath, applyRouteQuery)
onMounted(async () => { applyRouteQuery(); await loadAll(); applyPayableQuery() })
const openHighRisks = computed(() => risks.value.filter(r => r.status==='OPEN' && r.riskLevel==='HIGH'))
</script>

<template>
  <section class="payment-page module-canvas" :class="{ 'follow-up-page': inFollowUp }">
    <header v-if="!inFollowUp" class="payment-header"><div><h1>支付风控</h1></div><div><button class="secondary" :disabled="loading" @click="loadAll">{{ loading ? '刷新中…' : '刷新数据' }}</button></div></header>
    <p v-if="error && !inFollowUp" class="form-error">{{ error }}</p>
    <nav v-if="!inFollowUp" class="finance-tabs" aria-label="支付风控视图"><button v-reveal-active :aria-pressed="active === tab.key" v-for="tab in tabs" :key="tab.key" :class="{ selected: active === tab.key }" @click="active = tab.key">{{ tab.label }}</button></nav>
<BusinessWorkbench v-if="active!=='overview' && !inFollowUp" module="payment" :tab="active" :data="{ orders, transactions, channels, risks, reconDetails }" />



    <div v-if="active === 'orders'" class="quick-query-panel" role="search"><label>查询支付订单<input type="search" v-model="orderQuery" placeholder="订单号、收款方、用途、渠道、金额或状态"/></label><span>匹配 {{ filteredOrders.length }} 条</span><div v-if="orderQuery" class="query-results"><i v-for="item in filteredOrders.slice(0,8)" :key="item.id">{{ item.orderNo }} · {{ item.payeeName }} · {{ currency(item.amount) }} · {{ orderStatus(item.status) }}</i></div></div>
    <div v-if="active === 'risk' && !followingRisks" class="quick-query-panel" role="search"><label>查询支付风险<input type="search" v-model="riskQuery" placeholder="订单号、规则、原因或状态"/></label><span>匹配 {{ filteredRisks.length }} 条</span><button class="outline" @click="showRiskGuide=true">ⓘ 了解支付风险检测标准</button><div v-if="riskQuery" class="query-results"><i v-for="item in filteredRisks.slice(0,8)" :key="item.id">{{ item.orderNo }} · {{ item.reasonText }} <button class="text-button" @click="goToOrder(item)">定位订单</button></i></div></div>
    <template v-if="active === 'overview'">

      <div class="module-split">
        <section class="module-body">
          <div class="module-line"><div><h2>支付交易额 <small>{{overview.orderCount||0}} 笔订单</small></h2>
          <strong class="module-total">{{currency(overview.totalAmount)}}</strong></div>
          <button class="module-primary" @click="active='orders'">管理支付订单 →</button></div>
          <div class="capital-legend payment-sums">
            <div><span>支付成功金额</span><b>{{currency(overview.successAmount)}}</b></div>
            <div><span>待支付金额</span><b>{{currency(overview.pendingAmount)}}</b></div>
            <div><span>预估渠道服务费</span><b>{{currency(overview.channelCost)}}</b></div>
          </div>
          <div class="rate-line"><span>订单成功率</span><div><i :style="{width:percent(overview.successRate)}"></i></div><b>{{percent(overview.successRate)}}</b></div>
          <div class="module-line module-section"><h2>最近支付交易</h2><button @click="active='reconciliation'">自动对账 →</button></div>
          <div class="record-head trade-line"><span>交易号</span><span>支付渠道</span><span>交易金额</span><span>状态</span></div>
          <div v-for="item in transactions.slice(0,6)" :key="item.id" class="record-line trade-line">
            <span>{{item.transactionNo}}</span><span>{{item.channelName}}</span><b>{{currency(item.amount)}}</b><span>{{item.status==='SUCCESS'?'成功':item.status}}</span>
          </div>
          <p v-if="!transactions.length">{{loading?'正在查询交易…':'暂无支付交易'}}</p>
        </section>
        <section class="module-side">
          <div class="module-line"><h2>风险与核对</h2><button v-if="isAdmin" @click="scanRisks">执行风险扫描</button></div>
          <div class="side-list">
            <button @click="active='risk'">开放风险事件 <b>{{overview.riskCount||0}}</b> ›</button>
            <button @click="active='reconciliation'">未解决对账差异 <b>{{overview.differenceCount||0}}</b> ›</button>
            <button @click="active='orders'">待支付订单 <b>{{orders.filter(x=>x.status==='SUBMITTED').length}}</b> ›</button>
          </div>
          <h3 class="risk-title">高风险付款 <small>{{openHighRisks.length}} 笔待复核</small></h3>
          <RouterLink class="review-entry" v-for="item in openHighRisks.slice(0,3)" :key="item.id" :to="{path:'/payment',query:{tab:'risk',riskOrderNo:item.orderNo}}">
            <b>{{currency(item.amount)}} ↗</b><small>{{item.orderNo}}</small><span>{{item.reasonText}}</span>
          </RouterLink>
          <p v-if="!openHighRisks.length">{{loading?'正在查询风险…':'暂无待复核的高风险付款'}}</p>
        </section>
      </div>
      <BusinessWorkbench v-if="active==='overview' && !inFollowUp" module="payment" :tab="active" :data="{ orders, transactions, channels, risks, reconDetails }" />
<article class="panel embedded-ai-panel payment-ai"><div class="panel-title"><div><span>AI 能力底座 · 支付风控</span><h2>{{ aiInsights.title || 'AI 支付风控助手' }}</h2><p>{{ aiInsights.method }}</p></div><small>{{ aiInsights.scope }}</small></div><div class="ai-action-bar"><button class="primary" :disabled="moduleAiLoading" @click="generatePaymentAi('route')">{{moduleAiLoading?'正在分析…':'生成路由建议'}}</button><button class="outline" :disabled="moduleAiLoading" @click="generatePaymentAi('risk')">生成风险处理清单</button><button class="outline" :disabled="moduleAiLoading" @click="generatePaymentAi('recon')">解读对账差异</button></div><div class="ai-insight-list"><article v-for="item in aiInsights.insights" :key="item.title" :class="item.level.toLowerCase()"><b>{{ item.title }}</b><p>{{ item.summary }}</p><small>{{ item.action }}</small></article></div><AiInsightReport :result="moduleAi" :insights="aiInsights" title="支付路由、风控与对账分析报告" :metrics="[{label:'支付订单',value:orders.length+' 笔'},{label:'待付款核验',value:orders.filter(x=>x.status==='PAYMENT_REVIEW').length+' 笔'},{label:'开放风险',value:risks.filter(x=>x.status==='OPEN').length+' 项'},{label:'渠道数量',value:channels.length+' 个'}]" /></article>
</template>

    <template v-else-if="active === 'orders'">
      <div class="section-heading"><div><h2>支付订单管理</h2><p>创建订单后按推荐渠道提交，再模拟发起支付并接收已验签的回调结果。</p></div></div>
      <article v-if="canWrite && !(pageRoute.query.orderNo && orderQuery === pageRoute.query.orderNo)" class="panel payment-form-panel"><div class="panel-title"><div><h2>创建支付订单</h2><p>选择支付宝、微信、企业网银或跨境结算；提交后会进入独立收银台，由用户确认支付。系统只关联收款方，不采集账户掩码。</p></div><button class="text-button" type="button" @click="recommendRoute">试算智能路由</button></div><div class="method-cards" role="group" aria-label="支付方式"><button v-for="item in methods" :key="item.id" type="button" :aria-pressed="Number(orderForm.paymentMethodId) === item.id" :disabled="!supportsCurrency(item)" :class="{ selected: Number(orderForm.paymentMethodId) === item.id, disabled: !supportsCurrency(item) }" @click="chooseMethod(item)"><strong>{{ item.methodName }}</strong><span>{{ item.displayText }}</span><small>{{ item.channelName }} · 支持 {{ supportedCurrencies(item).join('、') }} · 成功率 {{ percent(item.successRate) }}</small></button></div><form class="payment-form" @submit.prevent="createOrder"><label class="field-caption"><span>收款方</span><select v-model="orderForm.payeePartnerId"><option v-for="p in partnerOptions.filter(x => x.partnerType !== 'CUSTOMER')" :key="p.id" :value="p.id">{{ p.partnerName }}</option></select></label><label class="field-caption"><span>关联应付单</span><select v-model="orderForm.payableId" @change="choosePayable"><option value="">不关联应付款</option><option v-for="item in payableOptions" :key="item.id" :value="item.id">{{ item.businessNo }} · 未结 {{ currency(item.totalAmount-item.settledAmount) }}</option></select></label><label class="field-caption"><span>融资资金来源</span><select v-model="orderForm.fundingApplicationId"><option value="">不占用融资资金</option><option v-for="item in fundingSources" :key="item.id" :value="item.id">{{ item.applicationNo }} · 可用 {{ currency(item.availableAmount) }}</option></select></label><label class="field-caption"><span>支付币种</span><select v-model="orderForm.currency" @change="onCurrencyChange"><option value="CNY">人民币 CNY</option><option value="USD">美元 USD</option><option value="EUR">欧元 EUR</option><option value="HKD">港币 HKD</option></select></label><label class="field-caption"><span>支付金额</span><input v-model="orderForm.amount" type="number" min="0.01" step="0.01" required/></label><label class="field-caption"><span>付款用途</span><input v-model="orderForm.purpose" required/></label><button>创建订单</button></form><p v-if="selectedPayable" class="table-note payment-payable-link">已关联财务应付款：<b>{{ selectedPayable.businessNo }}</b>，未结 {{ currency(selectedPayable.totalAmount - selectedPayable.settledAmount) }}。创建订单后显示为“已创建”；提交订单后进入“待支付”；管理员确认付款后自动回写财务应付款的结清状态。<button class="text-button" type="button" @click="clearPayableLink">取消关联</button></p><p v-if="currencyHint" class="table-note">{{ currencyHint }}</p><p v-if="route" class="route-recommend">推荐：{{ route.channelName }} ｜ 预估费用 {{ currency(route.estimatedFee) }} ｜ {{ route.reason }}<br v-if="route.fxRate"/>跨境结算：汇率 {{ route.fxRate }}，预计结算人民币 {{ currency(route.settlementAmount) }}</p></article>
      <article class="panel"><h2>订单列表</h2><p class="table-note">用户确认付款后订单进入“待管理员确认”；管理员确认入账后才会成为成功交易并参与自动对账。仅未提交草稿可因明确原因关闭。</p><table><thead><tr><th>订单号</th><th>收款方</th><th>用途</th><th>金额 / 结算</th><th>支付方式 / 渠道</th><th>创建人</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="item in filteredOrders" :key="item.id" v-locate-record="item.orderNo === pageRoute.query.orderNo"><td>{{ item.orderNo }}</td><td>{{ item.payeeName }}</td><td>{{ item.purpose }}<small v-if="item.payableNo" class="detail-text">关联应付款：{{ item.payableNo }}</small><small v-if="item.fundingApplicationNo" class="detail-text">资金来源：{{ item.fundingApplicationNo }}</small><small v-if="item.cashTransactionNo" class="detail-text">已同步财务：{{ item.cashTransactionNo }}</small></td><td>{{ item.currency }} {{ Number(item.amount).toFixed(2) }}<small class="detail-text">结算：CNY {{ Number(item.settlementAmount || item.amount).toFixed(2) }} · 汇率 {{ item.fxRate }}</small></td><td>{{ item.methodName || '智能路由' }}<small class="detail-text">{{ item.channelName || '待路由' }}</small></td><td>{{ item.operatorName }}</td><td><span :class="['badge', item.status === 'SUCCESS' ? 'active' : ['FAILED','CLOSED'].includes(item.status) ? 'disabled' : 'warning']">{{ orderStatus(item.status) }}</span></td><td class="action-cell"><button v-if="canWrite && ['CREATED','SUBMITTED'].includes(item.status) && !item.fundingApplicationNo" class="text-button" @click="createPaymentFundingNeed(item.id)">申请资金保障</button><button v-if="canWrite && item.status === 'CREATED'" class="text-button" @click="orderAction(item.id, 'submit')">提交订单</button><button v-if="canWrite && item.status === 'SUBMITTED'" class="pay-now" @click="openCheckout(item.id)">去收银台</button><template v-if="isAdmin && item.status === 'PAYMENT_REVIEW'"><button class="text-button" @click="reviewPayment(item.id, 'approve')">确认入账</button><button class="danger-link" @click="reviewPayment(item.id, 'reject')">驳回付款</button></template><button v-if="isAdmin && item.status === 'CREATED'" class="danger-link" @click="closeDraft(item.id)">关闭草稿</button></td></tr></tbody></table></article>
      <article class="panel"><h2>交易回调与支付流水</h2><p class="table-note">用户确认付款后先进入管理员核验；仅核验通过的交易会被自动对账纳入渠道账单。</p><table><thead><tr><th>平台交易号</th><th>渠道交易号</th><th>关联订单</th><th>渠道</th><th>金额</th><th>处理状态</th><th>返回信息</th><th>验签</th></tr></thead><tbody><tr v-for="item in transactions" :key="item.id"><td>{{ item.transactionNo }}</td><td>{{ item.channelTransactionNo }}</td><td>{{ item.orderNo }}</td><td>{{ item.channelName }}</td><td>{{ currency(item.amount) }}</td><td>{{ item.status === 'PENDING_REVIEW' ? '待管理员确认' : item.status === 'SUCCESS' ? '已入账' : item.status === 'FAILED' ? '已驳回' : item.status }}</td><td>{{ item.responseMessage }}</td><td>{{ item.callbackVerified ? '已验签' : '待验证' }}</td></tr></tbody></table></article>
    </template>

    <template v-else-if="active === 'channels'">
      <div class="section-heading"><div><h2>支付渠道与智能路由</h2><p>此处只负责渠道能力查看和费用、限额、时效试算；支付订单在“支付订单”页单独创建。</p></div></div>
      <article class="panel route-trial-panel"><div><h2>独立路由试算</h2><p>选定渠道后录入模拟金额和币种，完成可行性、费用、时效、风险及候选比较；不会创建订单或收银台会话。</p></div><div class="route-trial-form"><label class="field-caption"><span>试算币种</span><select v-model="routeTrial.currency"><option value="CNY">人民币 CNY</option><option value="USD">美元 USD</option><option value="EUR">欧元 EUR</option><option value="HKD">港币 HKD</option></select></label><label class="field-caption"><span>试算金额</span><input v-model="routeTrial.amount" type="number" min="0.01"/></label><button :disabled="!selectedRouteChannel" @click="runRouteTrial">开始完整试算</button><button class="secondary" type="button" @click="resetRouteTrial">重置</button></div><p class="route-feedback">{{ routeTrialMessage }}</p><p v-if="selectedRouteChannel" class="table-note">当前试算渠道：{{ selectedRouteChannel.channelName }}，不会影响支付订单表单。</p><div v-if="routeTrialResult" :class="['route-simulation-result',{failed:!routeTrialResult.eligible}]"><template v-if="routeTrialResult.eligible"><div class="route-result-metrics"><span>预估渠道费<b>{{ currency(routeTrialResult.estimatedFee) }}</b></span><span>预计扣款<b>{{ routeTrialResult.currency }} {{ Number(routeTrialResult.expectedSettlement).toFixed(2) }}</b></span><span>路由风险分<b>{{ routeTrialResult.riskScore }} / 100</b></span><span>预期到账<b>{{ routeTrialResult.avgResponseMs }} ms</b></span></div><p>当前渠道：<b>{{ routeTrialResult.channelName }}</b>；最优候选：<b>{{ routeTrialResult.bestChannel }}</b>；预期成功率 {{ percent(routeTrialResult.successRate) }}。</p><ol><li v-for="step in routeTrialResult.steps" :key="step">{{ step }}</li></ol><button class="outline" @click="simulateRouteCallback">{{ routeTrialResult.callbackSimulated ? '渠道回调已模拟' : '模拟渠道回调与验签' }}</button></template><template v-else><strong>当前渠道不可用</strong><p>{{ routeTrialResult.reason }}</p></template><table><thead><tr><th>候选渠道</th><th>可用性</th><th>预估费用</th><th>成功率</th><th>响应</th><th>路由评分</th></tr></thead><tbody><tr v-for="item in routeTrialResult.candidates" :key="item.id"><td>{{ item.channelName }}</td><td><span :class="['badge',item.eligible?'active':'disabled']">{{ item.eligible?'可承载':'不可用' }}</span></td><td>{{ item.eligible?currency(item.fee):'—' }}</td><td>{{ percent(item.successRate) }}</td><td>{{ item.avgResponseMs }} ms</td><td>{{ item.eligible?item.score.toFixed(1):'—' }}</td></tr></tbody></table></div></article>
      <div class="channel-grid"><article v-for="channel in channels" :key="channel.id" :class="['channel-card',{selected:Number(selectedRouteChannel?.id)===Number(channel.id)}]"><div><span>渠道优先级 {{ channel.priorityNo }}</span><h2>{{ channel.channelName }}</h2><p>{{ channel.channelCode }} · 支持 {{ supportedCurrencies(channel).join('、') }}</p></div><span :class="['badge', channel.riskLevel === 'LOW' ? 'active' : 'warning']">{{ riskLevel(channel.riskLevel) }}</span><dl><dt>单笔限额</dt><dd>{{ currency(channel.singleLimit) }}</dd><dt>费率</dt><dd>{{ percent(channel.feeRate) }} + {{ currency(channel.fixedFee) }}</dd><dt>预期成功率</dt><dd>{{ percent(channel.successRate) }}</dd><dt>平均响应</dt><dd>{{ channel.avgResponseMs }} ms</dd></dl><div class="channel-progress"><i :style="{ width: percent(channel.successRate) }"></i></div><button v-if="canWrite" class="channel-enter" @click="inspectChannel(channel)">{{ Number(selectedRouteChannel?.id)===Number(channel.id) ? '已选作试算渠道' : '选择并试算此渠道' }}</button></article></div>
      <article class="panel route-explain"><h2>路由决策说明</h2><ol><li>过滤停用、超过单笔限额或不支持币种的渠道。</li><li>按企业路由规则和渠道优先级选择候选渠道。</li><li>比较手续费、成功率和响应时间，选择最适合的模拟渠道。</li><li>大额支付在支付成功后进入风控规则扫描与人工复核。</li></ol></article>
    </template>

    <FollowUpList
      v-else-if="followingDifferences"
      v-model:search="differenceSearch" v-model:page="differencePage"
      title="待处理对账差异" search-label="搜索对账差异" placeholder="订单号、批次号或差异原因"
      empty="暂无待处理的对账差异。" :loading="loading || pendingDifferenceLoading"
      :error="error || pendingDifferenceError" v-model:page-size="differencePageSize" :total="differenceTotal" :total-pages="differencePages"
      @refresh="loadAll"
    >
      <table class="follow-up-grid">
        <colgroup><col style="width:24%"><col style="width:13%"><col><col style="width:14%"><col style="width:14%"><col class="follow-up-action-col"></colgroup>
        <thead><tr><th>订单号</th><th>差异类型</th><th>判定依据</th><th class="follow-up-number">平台金额</th><th class="follow-up-number">渠道金额</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="item in shownDifferences" :key="item.id">
            <td :title="item.orderNo || item.channelOrderNo">{{ item.orderNo || item.channelOrderNo || '—' }}</td>
            <td>{{ differenceType(item.differenceType) }}</td>
            <td :title="item.differenceReason">{{ item.differenceReason }}</td>
            <td class="follow-up-number">{{ amountOrDash(item.platformAmount) }}</td>
            <td class="follow-up-number">{{ amountOrDash(item.channelAmount) }}</td>
            <td><button class="secondary follow-up-detail-button" @click="openDifferenceDetail(item)">查看详情</button></td>
          </tr>
        </tbody>
      </table>
    </FollowUpList>
    <template v-else-if="active === 'reconciliation'">
      <div class="section-heading"><div><h2>自动对账与差异处理</h2><p>管理员确认入账时系统立即创建增量对账批次；页面刷新后自动显示最新结果，无需人工发起对账。</p></div><span class="role-tag">实时增量对账已启用</span></div>
      <p v-if="reconResult" class="scan-result">对账批次 {{ reconResult.batchNo }} 已完成：匹配 {{ reconResult.matchedCount }} 笔，发现差异 {{ reconResult.differenceCount }} 笔。</p>
      <article class="panel reconciliation-table"><h2>对账批次</h2><p class="table-note">每次执行后会弹窗展示本批次的逐笔平台流水和渠道账单；也可从任意历史批次进入明细。</p><table><thead><tr><th>批次号</th><th>渠道</th><th>账单日期</th><th>平台交易数</th><th>渠道账单数</th><th>匹配成功</th><th>差异数</th><th>完成时间</th><th>操作</th></tr></thead><tbody><tr v-for="item in reconciliation" :key="item.batchNo"><td>{{ item.batchNo }}</td><td>{{ item.channelName }}</td><td>{{ item.statementDate }}</td><td>{{ item.platformCount }}</td><td>{{ item.channelCount }}</td><td>{{ item.matchedCount }}</td><td><span :class="['badge', item.differenceCount ? 'danger' : 'active']">{{ item.differenceCount }}</span></td><td>{{ item.finishedAt || reconStatus(item.status) }}</td><td><button class="text-button" @click="showReconDetails(item.batchNo)">查看逐笔明细</button></td></tr></tbody></table></article>
      <article class="panel reconciliation-guide"><h2>差异识别范围</h2><div><span>平台未达</span><p>平台存在成功交易，渠道账单中未找到对应交易号。</p></div><div><span>渠道未达</span><p>渠道账单存在记录，平台中未找到对应交易号。</p></div><div><span>金额不一致</span><p>交易号相同但平台金额与渠道账单金额不同。</p></div></article>
    </template>


    <FollowUpList
      v-else-if="followingRisks"
      v-model:search="riskQuery" v-model:page="riskPage"
      title="未关闭支付风险" search-label="查询支付风险" placeholder="订单号、规则或风险原因"
      empty="暂无未关闭的支付风险。" :loading="loading" :error="error"
      v-model:page-size="riskPageSize" :total="riskTotal" :total-pages="riskPages" @refresh="loadAll"
    >
      <table class="follow-up-grid">
        <colgroup><col style="width:24%"><col style="width:12%"><col style="width:9%"><col style="width:10%"><col><col class="follow-up-action-col"></colgroup>
        <thead><tr><th>关联订单</th><th>规则</th><th class="follow-up-number">得分</th><th>等级</th><th>风险原因</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="item in shownRisks" :key="item.id">
            <td :title="item.orderNo">{{ item.orderNo }}</td>
            <td>{{ riskRule(item.ruleCode) }}</td>
            <td class="follow-up-number">{{ item.riskScore }}</td>
            <td><span :class="['badge', item.riskLevel === 'HIGH' ? 'danger' : item.riskLevel === 'MEDIUM' ? 'warning' : 'active']">{{ riskLevel(item.riskLevel) }}</span></td>
            <td :title="item.reasonText">{{ item.reasonText }}</td>
            <td><button class="secondary follow-up-detail-button" @click="openRiskDetail(item)">查看详情</button></td>
          </tr>
        </tbody>
      </table>
    </FollowUpList>
    <template v-else-if="active === 'risk'">
      <div class="section-heading"><div><h2>支付风险控制</h2><p>面向大额支付、风险等级和人工处置建立可审计的风控闭环。</p></div><button v-if="isAdmin" @click="scanRisks">执行风险扫描</button></div>
      <details class="rule-details"><summary>查看六项风险检测规则</summary><div class="risk-rule-grid"><article><strong>大额支付</strong><span>单笔金额达到 200,000 元，进入人工复核。</span></article><article><strong>高频支付</strong><span>同一收款方 24 小时内出现三笔及以上申请。</span></article><article><strong>夜间支付</strong><span>凌晨 0 点至 5 点创建的订单触发夜间预警。</span></article><article><strong>异常渠道</strong><span>渠道成功率低于阈值或渠道风险等级异常。</span></article><article><strong>重复付款</strong><span>同收款方、同金额、同用途的相似订单重复出现。</span></article><article><strong>黑名单</strong><span>收款方命中企业黑名单，必须由人工放行或拒绝。</span></article></div></details>
      <p v-if="riskScan" class="scan-result">{{ riskScan.message }}。</p>
      <article class="panel"><h2>支付风险事件</h2><table><thead><tr><th>关联订单</th><th>规则</th><th>风险得分</th><th>风险等级</th><th>原因</th><th>状态</th><th>处置</th></tr></thead><tbody><tr v-for="(item, riskIndex) in filteredRisks" :key="item.id" v-locate-record="riskIndex === 0 && item.orderNo === pageRoute.query.riskOrderNo"><td>{{ item.orderNo }} <button class="text-button" @click="goToOrder(item)">定位</button></td><td>{{ ({LARGE_PAYMENT:'大额支付',HIGH_FREQUENCY:'高频支付',NIGHT_PAYMENT:'夜间支付',ABNORMAL_CHANNEL:'异常渠道',DUPLICATE_PAYMENT:'重复付款',BLACKLIST:'黑名单命中'})[item.ruleCode] || item.ruleCode }}</td><td>{{ item.riskScore }}</td><td><span :class="['badge', item.riskLevel === 'HIGH' ? 'danger' : item.riskLevel === 'MEDIUM' ? 'warning' : 'active']">{{ riskLevel(item.riskLevel) }}</span></td><td>{{ item.reasonText }}</td><td>{{ isPendingRisk(item) ? '待处理' : '已处理' }}</td><td class="action-cell"><template v-if="isAdmin && isPendingRisk(item)"><button class="text-button" @click="handleRisk(item.id, 'release')">放行</button><button class="text-button" @click="handleRisk(item.id, 'freeze')">冻结</button><button class="danger-link" @click="handleRisk(item.id, 'reject')">拒绝</button></template><span v-else>{{ item.disposition || '—' }}</span></td></tr></tbody></table></article>
    </template>
    <FollowUpDetail :open="!!chosenRisk" title="支付风险详情" :sections="riskSections" :busy="detailBusy" @close="chosenRisk = null">
      <p v-if="detailError" class="form-error" role="alert">{{ detailError }}</p>
      <template v-if="isAdmin && chosenRisk" #actions>
        <button class="secondary follow-up-danger" :disabled="detailBusy" @click="submitRisk('reject')">拒绝</button>
        <button class="secondary" :disabled="detailBusy" @click="submitRisk('freeze')">冻结</button>
        <button class="primary" :disabled="detailBusy" @click="submitRisk('release')">放行</button>
      </template>
    </FollowUpDetail>
    <FollowUpDetail :open="!!chosenDifference" title="对账差异详情" :sections="differenceSections" :busy="detailBusy" @close="chosenDifference = null">
      <div v-if="isAdmin && differenceOrder" class="follow-up-resolution">
        <label>核验依据编号<input v-model.trim="differenceEvidence" maxlength="100" :disabled="detailBusy" /></label>
        <label>处理说明<textarea v-model.trim="differenceComment" maxlength="350" rows="2" :disabled="detailBusy" /></label>
      </div>
      <p v-if="detailError" class="form-error" role="alert">{{ detailError }}</p>
      <template v-if="isAdmin && differenceOrder" #actions>
        <button class="primary" :disabled="detailBusy || !differenceEvidence || !differenceComment" @click="submitDifference">记录人工核验</button>
      </template>
    </FollowUpDetail>
    <DetailDialog :open="reconDetailOpen" title="逐笔对账明细" :subtitle="selectedBatch" @close="reconDetailOpen=false"><div class="panel-title"><div><h2>逐笔对账明细</h2><p>展示平台交易、渠道账单交易号、账单导入批次、金额、交易时间及每条差异的判定依据。</p></div><select aria-label="对账批次" v-model="selectedBatch" @change="showReconDetails(selectedBatch)"><option value="">选择对账批次</option><option v-for="batch in reconciliation" :key="batch.batchNo" :value="batch.batchNo">{{ batch.batchNo }} · {{ batch.channelName }}</option></select></div><p v-if="reconDetailLoading" role="status">正在读取逐笔对账明细…</p><p v-else-if="reconDetailError" role="alert" class="form-error">{{reconDetailError}}</p><p v-else-if="selectedBatch && !reconDetails.length">本批次暂无逐笔记录。</p><table v-else-if="selectedBatch"><thead><tr><th>判定结果 / 原因</th><th>平台订单 / 交易号</th><th>渠道账单交易</th><th>账单来源</th><th>平台时间</th><th>渠道时间 / 分钟差</th><th>平台金额</th><th>渠道金额</th><th>状态</th></tr></thead><tbody><tr v-for="item in reconDetails" :key="item.id"><td><b>{{ ({MATCHED:'已匹配',PLATFORM_ONLY:'平台未达',CHANNEL_ONLY:'渠道未达',AMOUNT_MISMATCH:'金额不一致',TIME_MISMATCH:'时间不一致'})[item.differenceType] || item.differenceType }}</b><small>{{ item.differenceReason }}</small></td><td>{{ item.orderNo || '—' }}<small>{{ item.transactionNo || '无平台交易' }}</small></td><td>{{ item.channelOrderNo || '—' }}<small>{{ item.channelTransactionNo || '无渠道交易号' }}</small></td><td>{{ item.channelName || '—' }}<small>{{ item.importBatchNo || '无渠道账单记录' }}</small></td><td>{{ item.platformCallbackAt || item.platformRequestAt || '—' }}</td><td>{{ item.channelTransactionTime || '—' }}<small v-if="item.minuteDifference !== null">相差 {{ Math.abs(item.minuteDifference) }} 分钟</small></td><td>{{ currency(item.platformAmount) }}</td><td>{{ currency(item.channelAmount) }}</td><td>{{ item.status==='OPEN'?'待处理':'已解决' }}</td></tr></tbody></table><p v-else class="table-note">选择批次或点击“查看逐笔明细”，即可追溯每笔交易与渠道账单。</p></DetailDialog>
    <dialog v-if="showRiskGuide" v-modal class="checkout-mask" aria-label="风险检测标准" @cancel.prevent="showRiskGuide=false" @click.self="showRiskGuide=false"><article class="checkout-dialog financing-guide"><button class="checkout-close" aria-label="关闭" @click="showRiskGuide=false">×</button><h2>支付风险检测标准</h2><p><b>大额支付（高）：</b>单笔订单金额≥200,000 元，创建时立即预警；用于强制管理员复核付款必要性与审批依据。</p><p><b>高频支付（高）：</b>同一收款方在滚动 24 小时内出现≥3 笔订单；扫描会取该组最新订单，排查拆单或集中付款。</p><p><b>夜间支付（中）：</b>订单创建时间落在 00:00–05:59；用于识别非通常业务时段操作，要求核验操作人和用途。</p><p><b>重复付款（高）：</b>收款方、金额、用途三项相同且订单未关闭时触发；系统保留所有关联订单，避免同款重复支付。</p><p><b>黑名单（高）：</b>收款方命中当前企业启用的黑名单即禁止自动放行；需管理员冻结或拒绝并记录处置。</p><p><b>异常渠道（中）：</b>所选渠道成功率低于 97% 或风险等级不是低风险；用于提示改选更稳定渠道。</p><p><b>自动对账：</b>按平台账户、渠道账户、渠道交易号、金额和分钟级交易时间比对；时间差≤5 分钟且金额相同为已匹配，超窗、金额不一致、平台未达和渠道未达均生成可展开明细。</p><button class="primary" @click="showRiskGuide=false">我知道了</button></article></dialog>
    <dialog v-if="checkout" v-modal class="checkout-mask" aria-label="模拟支付收银台" @cancel.prevent="!confirming && (checkout=null)">
      <article class="checkout-dialog">
        <button class="checkout-close" aria-label="关闭" :disabled="confirming" @click="checkout=null;confirmError=''">×</button>
        <template v-if="checkoutResult">
          <div class="checkout-success"><b>✓</b><h2>{{ checkoutResult.status === 'PAYMENT_REVIEW' ? '付款确认已提交' : '支付已确认' }}</h2><p>{{ checkoutResult.message }}</p><strong>{{ checkoutResult.transactionNo }}</strong><button class="primary" @click="checkout=null;checkoutResult=null;active='orders'">返回订单列表</button></div>
        </template>
        <template v-else>
          <p class="eyebrow">安全支付收银台</p><h2>{{ checkout.methodName }}</h2><p class="checkout-order">订单号：{{ checkout.orderNo }}</p>
          <div class="checkout-amount"><span>应付金额</span><strong>{{ checkout.currency }} {{ Number(checkout.amount).toFixed(2) }}</strong><small v-if="checkout.currency !== 'CNY'">预计结算：{{ checkout.settlementCurrency }} {{ Number(checkout.settlementAmount).toFixed(2) }}</small></div>
          <div class="qr-sim"><div class="qr-grid">▦</div><p>模拟收银台，无需扫码</p><small>收银台有效期 {{ checkout.expiresMinutes }} 分钟 · 模拟二维码：{{ checkout.qrPayload }}</small></div>
          <p class="checkout-note">本地模拟支付环境：点击确认后会模拟渠道异步回调、验签并写入支付流水；接入真实商户通道后会跳转至对应官方收银台。</p>
          <p v-if="confirmError" role="alert" class="form-error">{{ confirmError }}</p>
          <button class="primary checkout-confirm" :disabled="confirming" @click="confirmCheckout">{{ confirming ? '正在确认…' : '确认模拟付款' }}</button>
        </template>
      </article></dialog>
  </section>
</template>




