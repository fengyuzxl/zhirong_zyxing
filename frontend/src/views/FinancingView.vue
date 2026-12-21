<script setup>
import { vLocateRecord } from '../locateRecord'
import { financingReturn } from '../processFlow'
import AiInsightReport from '../components/AiInsightReport.vue'
import BusinessWorkbench from '../components/BusinessWorkbench.vue'
import FollowUpDetail from '../components/FollowUpDetail.vue'
import FollowUpList from '../components/FollowUpList.vue'
import { useFollowUpPage } from '../useFollowUpPage'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, session } from '../session'
const tabs=[['overview','融资驾驶舱'],['needs','融资需求'],['products','融资产品库'],['match','评估与匹配'],['loan','用户借贷'],['equity','股权融资'],['applications','申请与进度']]
const route=useRoute(), router=useRouter()
const active=ref('overview'),overview=ref({}),needs=ref([]),products=ref([]),apps=ref([]),participants=ref([]),peerLoans=ref([]),equityEvents=ref([]),holdings=ref([]),evaluation=ref(null),selectedNeed=ref(null),productExplain=ref(null),cashflowRecommendation=ref({}),aiInsights=ref({insights:[],dataSources:[]}),moduleAi=ref(null),moduleAiLoading=ref(false),error=ref(''),loading=ref(false),productQuery=ref(''),applicationQuery=ref('')
const canAdmin=computed(()=>session.user?.roles?.includes('企业管理员'))
const filteredProducts=computed(()=>{const q=productQuery.value.toLowerCase();return q?products.value.filter(x=>Object.values(x).join(' ').toLowerCase().includes(q)):products.value})
const followingApplications = computed(() => active.value === 'applications' && route.query.followUp === 'reviewingCount')
const filteredApps = computed(() => {
  const rows = followingApplications.value ? apps.value.filter(x => ['SUBMITTED', 'SUPPLEMENT', 'REVIEWING'].includes(x.status)) : apps.value
  const query = applicationQuery.value.trim().toLowerCase()
  return query ? rows.filter(x => [x.applicationNo, x.needNo, x.productName, x.institutionName, x.status, x.cashTransactionNo].join(' ').toLowerCase().includes(query)) : rows
})
const { page: applicationPage, pageSize, rows: shownApps, total: applicationTotal, totalPages: applicationPages } =
  useFollowUpPage(filteredApps, applicationQuery)
const chosenApplication = ref(null)
const applicationSections = computed(() => {
  const application = chosenApplication.value
  if (!application) return []
  const need = needs.value.find(row => row.id === application.needId)
  return [
    { fields: [
      ['申请编号', application.applicationNo], ['状态', status(application.status)],
      ['申请金额', currency(application.applyAmount)], ['资金用途', application.purpose],
      ['处理意见', application.reviewComment || null],
    ] },
    { title: '关联融资需求', fields: [
      ['需求编号', application.needNo], ['期限', need?.termMonths ? need.termMonths + ' 个月' : null],
      ['还款来源', need?.repaymentSource], ['担保方式', need?.guaranteeType],
    ] },
    { title: '融资产品', fields: [['产品', application.productName], ['机构', application.institutionName]] },
  ]
})
function reviewFollowUp(action) {
  if (!chosenApplication.value || !canAdmin.value) return
  const id = chosenApplication.value.id
  chosenApplication.value = null
  advance(id, action)
}
const financingDistribution=computed(()=>{const colors=['#1945ee','#5485ff','#87d6ff'];const rows=overview.value.distribution||[];const total=rows.reduce((sum,x)=>sum+Number(x.amount||0),0);return rows.map((x,index)=>({...x,color:colors[index%colors.length],percent:total?Number(x.amount||0)/total*100:0}))})
const evaluatedNeeds = computed(()=>needs.value.filter(x=>['MATCHED','APPLIED','NO_MATCH'].includes(x.status)))
const reviewQueue = computed(() => apps.value.filter(x => ['SUBMITTED','REVIEWING','SUPPLEMENT'].includes(x.status)))
const distributionTotal=computed(()=>financingDistribution.value.reduce((sum,x)=>sum+Number(x.amount||0),0))
const blankProduct=()=>({id:null,productName:'',institutionName:'',productType:'LOAN',minAmount:'',maxAmount:'',minTermMonths:'',maxTermMonths:'',annualRate:'0.05',feeRate:'0',guaranteeFeeRate:'0',repaymentMethod:'等额本息',requiredMaterials:'营业执照、近三个月流水'})
const productForm=ref(blankProduct()), form=ref({amount:'',termMonths:12,purpose:'经营周转资金',repaymentSource:'项目回款与经营现金流',guaranteeType:'信用担保',maxAnnualCost:'0.08',urgencyLevel:'NORMAL',expectedDate:'2026-11-30'}), loanForm=ref({lenderUserId:'',amount:'',annualRate:'0.06',termMonths:12,purpose:'经营周转借款',repaymentSource:'经营回款',guaranteeType:'信用担保'}), equityForm=ref({eventName:'',targetAmount:'',equityPercent:'10',preMoneyValuation:'',minInvestment:'50000',startDate:'2026-10-10',endDate:'2026-12-31',useOfFunds:'产品研发与市场拓展'}), investmentAmounts=ref({})
const currency=v=>new Intl.NumberFormat('zh-CN',{style:'currency',currency:'CNY',minimumFractionDigits:2}).format(Number(v||0));const percent=v=>`${(Number(v||0)*100).toFixed(1)}%`;const type=v=>({LOAN:'贷款融资',EQUITY:'股权融资',SUPPLY_CHAIN:'供应链融资'}[v]||v);const status=v=>({REQUESTED:'待确认',REPAID:'已还款',DRAFT:'草稿',SUBMITTED:'已提交',MATCHED:'已匹配',NO_MATCH:'暂无可申请方案',APPLIED:'已申请',REVIEWING:'审核中',SUPPLEMENT:'待补件',APPROVED:'已批准',REJECTED:'已拒绝',DISBURSED:'已放款',CLOSED:'已关闭'}[v]||v);const materials=v=>Array.isArray(v)?v.join('、'):String(v||'营业执照、近三个月流水').replace(/[\[\]\"]/g,'')
const sourceText=v=>({CASHFLOW_FORECAST:'财务现金流缺口',RECEIVABLE_FINANCING:'财务应收账款',PAYMENT_GAP:'支付资金保障'}[v]||'手工创建')
async function load(){loading.value=true;error.value='';try{[overview.value,needs.value,products.value,apps.value,participants.value,peerLoans.value,equityEvents.value,holdings.value,cashflowRecommendation.value,aiInsights.value]=await Promise.all([api('/api/financing/overview'),api('/api/financing/needs'),api('/api/financing/products'),api('/api/financing/applications'),api('/api/financing/participants'),api('/api/financing/peer-loans'),api('/api/financing/equity/events'),api('/api/financing/equity/holdings'),api('/api/financing/cashflow-recommendation'),api('/api/financing/ai-insights')])}catch(e){error.value=e.message}finally{loading.value=false}}
async function generateFinancingAi(type){const questions={match:'请结合当前融资需求、现金流缺口、产品准入范围和申请状态，生成可行融资方案排序与不可申请原因说明。',material:'请根据当前待推进融资申请，生成材料准备清单、审核关注点和下一步操作建议。',summary:'请汇总融资需求来源、申请进度、融资成本与风险，形成面向管理者的融资决策简报。'};moduleAiLoading.value=true;moduleAi.value=null;error.value='';try{moduleAi.value=await api('/api/ai/ask',{method:'POST',body:JSON.stringify({sceneCode:'FINANCING_EXPLAIN',question:questions[type]+' 请按以下报告结构详细输出：一、结论摘要；二、关键指标与数据依据；三、问题成因与待核验假设；四、按紧急程度列出的行动清单（每项说明责任角色、操作步骤、完成标准和建议时限）；五、风险与数据限制。不得虚构缺失数值、材料或已完成操作，必须区分系统流程、导入、手工、演示和模拟数据；不充足的数据明确写无法判断。'})})}catch(e){error.value=e.message}finally{moduleAiLoading.value=false}}
async function createCashflowNeed(){try{const result=await api('/api/financing/needs/from-cashflow',{method:'POST'});await load();active.value='needs';if(canAdmin.value&&result.status==='DRAFT')await needAction(result.id,'evaluate');else if(result.status!=='DRAFT')await openEvaluation(result.id)}catch(e){error.value=e.message}}
async function createNeed(){try{await api('/api/financing/needs',{method:'POST',body:JSON.stringify({...form.value,amount:+form.value.amount,termMonths:+form.value.termMonths,maxAnnualCost:+form.value.maxAnnualCost})});form.value.amount='';await load()}catch(e){error.value=e.message}}
async function needAction(id,action){try{await api(`/api/financing/needs/${id}/${action}`,{method:'POST'});await load();if(action==='evaluate')openEvaluation(id)}catch(e){error.value=e.message}}
async function openEvaluation(id){try{selectedNeed.value=needs.value.find(x=>x.id===id)||selectedNeed.value;evaluation.value=await api(`/api/financing/needs/${id}/evaluation`);active.value='match'}catch(e){error.value=e.message}}
async function createApplication(item){try{await api('/api/financing/applications',{method:'POST',body:JSON.stringify({needId:selectedNeed.value.id,productId:item.productId})});await load();active.value='applications'}catch(e){error.value=e.message}}
async function explainProduct(id){try{productExplain.value=await api(`/api/financing/products/${id}/explain`)}catch(e){error.value=e.message}}
function editProduct(x){productForm.value={...x,requiredMaterials:'营业执照、近三个月流水'};window.scrollTo({top:document.body.scrollHeight,behavior:'smooth'})}
async function saveProduct(){try{const id=productForm.value.id,body={...productForm.value,minAmount:+productForm.value.minAmount,maxAmount:+productForm.value.maxAmount,minTermMonths:+productForm.value.minTermMonths||null,maxTermMonths:+productForm.value.maxTermMonths||null,annualRate:+productForm.value.annualRate||0,feeRate:+productForm.value.feeRate||0,guaranteeFeeRate:+productForm.value.guaranteeFeeRate||0};await api(id?`/api/financing/products/${id}`:'/api/financing/products',{method:id?'PUT':'POST',body:JSON.stringify(body)});productForm.value=blankProduct();await load()}catch(e){error.value=e.message}}
async function toggleProduct(x){try{await api(`/api/financing/products/${x.id}/toggle`,{method:'POST'});await load()}catch(e){error.value=e.message}}
const adminReview=ref(null),adminNote=ref(''),adminBusy=ref(false),adminFeedback=ref('')
function advance(id,action){if(!canAdmin.value)return;adminReview.value={id,action,label:({approve:'批准申请',reject:'拒绝申请',disburse:'确认放款'})[action]};adminNote.value='';adminFeedback.value=''}
async function submitAdminReview() {
  if (!canAdmin.value || adminBusy.value || !adminReview.value) return;
  if (!adminNote.value.trim()) {
    adminFeedback.value = '请填写核验依据和处理意见。';
    return;
  }

  adminBusy.value = true;
  adminFeedback.value = '正在提交处理结果…';
  try {
    const { id, action, label } = adminReview.value;
    const target = apps.value.find(item => String(item.id) === String(id));
    const destination = String(id) === route.query.returnApplicationId && target?.applicationNo === route.query.applicationNo
      ? financingReturn(route.query, action)
      : null;
    await api(`/api/financing/applications/${id}/advance?action=${action}&comment=${encodeURIComponent(adminNote.value.trim())}`, { method: 'POST' });
    adminReview.value = null;
    if (destination) {
      await router.push(destination);
    } else {
      adminFeedback.value = label + '已完成，申请状态与时间线已更新。';
      await load();
    }
  } catch (error) {
    adminFeedback.value = error.message;
  } finally {
    adminBusy.value = false;
  }
}

async function createLoan(){try{await api('/api/financing/peer-loans',{method:'POST',body:JSON.stringify({...loanForm.value,lenderUserId:+loanForm.value.lenderUserId,amount:+loanForm.value.amount,annualRate:+loanForm.value.annualRate,termMonths:+loanForm.value.termMonths})});await load()}catch(e){error.value=e.message}}
async function reviewLoan(id,decision){try{await api(`/api/financing/peer-loans/${id}/review?decision=${decision}`,{method:'POST'});await load()}catch(e){error.value=e.message}}
async function disburseLoan(id){try{await api(`/api/financing/peer-loans/${id}/disburse`,{method:'POST'});await load()}catch(e){error.value=e.message}}
async function createEquity(){try{await api('/api/financing/equity/events',{method:'POST',body:JSON.stringify({...equityForm.value,targetAmount:+equityForm.value.targetAmount,equityPercent:+equityForm.value.equityPercent,preMoneyValuation:+equityForm.value.preMoneyValuation,minInvestment:+equityForm.value.minInvestment})});await load()}catch(e){error.value=e.message}}
async function closeEquity(id){try{await api(`/api/financing/equity/events/${id}/close`,{method:'POST'});await load()}catch(e){error.value=e.message}}
async function invest(e){try{await api(`/api/financing/equity/events/${e.id}/invest`,{method:'POST',body:JSON.stringify({amount:+investmentAmounts.value[e.id]})});await load()}catch(x){error.value=x.message}}
function reuseNeedDraft(n){ form.value={...form.value,amount:n.amount,termMonths:n.termMonths,purpose:n.purpose||form.value.purpose,repaymentSource:n.repaymentSource||form.value.repaymentSource,guaranteeType:n.guaranteeType||form.value.guaranteeType};active.value='needs' }
function applyRouteQuery(){if(route.query.tab&&tabs.some(([key])=>key===route.query.tab))active.value=route.query.tab;if(route.query.from==='cashflow')active.value='needs';applicationQuery.value=String(route.query.applicationNo||'')}
watch(()=>route.fullPath,applyRouteQuery)
onMounted(async()=>{applyRouteQuery();await load()})
</script>
<template><section class="financing-page module-canvas" :class="{ 'follow-up-page': followingApplications }"><header v-if="!followingApplications" class="financing-header"><div><h1>融资管理</h1></div><div><button class="secondary" :disabled="loading" @click="load">{{loading?'刷新中…':'刷新数据'}}</button></div></header><p v-if="error && !followingApplications" class="form-error">{{error}}</p><nav v-if="!followingApplications" class="finance-tabs" aria-label="融资管理视图"><button v-reveal-active :aria-pressed="active === key" v-for="[key,label] in tabs" :key="key" :class="{selected:active===key}" @click="active=key">{{label}}</button></nav>
<BusinessWorkbench v-if="active!=='overview' && !followingApplications" module="financing" :tab="active" :data="{ needs, products, apps, peerLoans, equityEvents }" @reuse-need="reuseNeedDraft" />


<template v-if="active==='overview'">

  <div class="module-split">
    <section class="module-body">
      <div class="module-line">
        <div><h2>已落地融资</h2><strong class="module-total">{{currency(distributionTotal)}}</strong></div>
        <button class="module-primary" @click="active='needs'">＋ 发起融资需求</button>
      </div>
      <div class="capital-band" aria-hidden="true">
        <i v-for="row in financingDistribution" :key="row.name" :style="{width:row.percent+'%',background:row.color}"></i>
      </div>
      <div class="capital-legend">
        <div v-for="row in financingDistribution" :key="row.name">
          <span><i :style="{background:row.color}"></i>{{row.name}} · {{row.percent.toFixed(1)}}%</span>
          <b>{{currency(row.amount)}}</b>
        </div>
      </div>
      <p class="module-note">仅统计已放款、已发放或已到账的融资。</p>
      <div class="module-line module-section"><h2>待审核申请 <small>{{reviewQueue.length}}</small></h2>
        <button @click="active='applications'">全部申请（{{overview.applicationCount||0}}） →</button>
      </div>
      <div class="record-head loan-line"><span>融资用途 / 申请编号</span><span>融资产品</span><span>申请金额</span><span>进度</span></div>
      <RouterLink class="record-line loan-line" v-for="item in reviewQueue.slice(0,5)" :key="item.id" :to="{path:'/financing',query:{tab:'applications',applicationNo:item.applicationNo}}">
        <span>{{item.purpose||'未填写用途'}}<small>{{item.applicationNo}}</small></span>
        <span>{{item.productName}}</span><b>{{currency(item.applyAmount)}}</b><span>{{status(item.status)}} ↗</span>
      </RouterLink>
      <p v-if="!reviewQueue.length">{{loading?'正在查询申请…':'暂无待审核申请'}}</p>
    </section>
    <section class="module-side">
      <h2>融资需求总额</h2><strong class="side-total">{{currency(overview.needAmount)}}</strong>
      <p>{{overview.lowRiskCount?'存在可行方案':'待完成需求评估'}}</p>
      <div class="side-list">
        <button @click="active='needs'">融资需求 <b>{{overview.needCount||0}}</b> ›</button>
        <button @click="active='match'">已推荐方案 <b>{{overview.matchedCount||0}}</b> ›</button>
        <button @click="active='loan'">用户借贷 <b>{{overview.peerLoanCount||0}}</b> ›</button>
        <button @click="active='equity'">开放股权项目 <b>{{overview.equityOpenCount||0}}</b> ›</button>
      </div>
      <div class="side-feature">
        <h3>资金缺口预测</h3>
        <strong>{{cashflowRecommendation.hasFundingGap?currency(cashflowRecommendation.recommendedAmount):'暂无资金缺口'}}</strong>
        <p>保守情景最低余额 {{currency(cashflowRecommendation.lowestProjectedBalance)}}</p>
        <button @click="active='needs'">查看融资建议 →</button>
      </div>
    </section>
  </div>
  <BusinessWorkbench v-if="active==='overview' && !followingApplications" module="financing" :tab="active" :data="{ needs, products, apps, peerLoans, equityEvents }" @reuse-need="reuseNeedDraft" />
<article class="panel embedded-ai-panel financing-ai"><div class="panel-title"><div><span>AI 能力底座 · 融资</span><h2>{{ aiInsights.title || 'AI 融资顾问' }}</h2><p>{{ aiInsights.method }}</p></div><small>{{ aiInsights.scope }}</small></div><div class="ai-action-bar"><button class="primary" :disabled="moduleAiLoading" @click="generateFinancingAi('match')">{{ moduleAiLoading?'正在分析…':'生成融资方案' }}</button><button class="outline" :disabled="moduleAiLoading" @click="generateFinancingAi('material')">生成材料清单</button><button class="outline" :disabled="moduleAiLoading" @click="generateFinancingAi('summary')">生成融资简报</button></div><div class="ai-insight-list"><article v-for="item in aiInsights.insights" :key="item.title" :class="item.level.toLowerCase()"><b>{{ item.title }}</b><p>{{ item.summary }}</p><small>{{ item.action }}</small></article></div><AiInsightReport :result="moduleAi" :insights="aiInsights" title="融资方案、材料与决策建议报告" :metrics="[{label:'融资需求',value:needs.length+' 项'},{label:'融资申请',value:apps.length+' 笔'},{label:'待推进申请',value:apps.filter(x=>['SUBMITTED','SUPPLEMENT','REVIEWING'].includes(x.status)).length+' 笔'},{label:'产品库',value:products.length+' 项'}]" /></article>
</template><template v-else-if="active==='needs'"><div class="section-heading"><div><h2>融资需求管理</h2><p>提交需求后执行评估，再从推荐方案中提交正式融资申请。</p></div></div><article class="panel cashflow-financing-panel" :class="{warning:cashflowRecommendation.hasFundingGap}"><div><span>来自财务预测</span><h2>{{cashflowRecommendation.hasFundingGap?'检测到待覆盖现金缺口':'当前无需新增融资'}}</h2><p>{{cashflowRecommendation.message}}</p><small>保守情景最低余额 {{currency(cashflowRecommendation.lowestProjectedBalance)}} · 安全垫 {{currency(cashflowRecommendation.safetyReserve)}} · 在途融资 {{currency(cashflowRecommendation.inProcessAmount)}}</small></div><div><b>{{cashflowRecommendation.hasFundingGap?currency(cashflowRecommendation.recommendedAmount):'—'}}</b><small>建议融资额度</small><button v-if="cashflowRecommendation.hasFundingGap" @click="createCashflowNeed">{{cashflowRecommendation.relatedNeed?'查看并继续关联需求':'按建议创建并评估'}}</button></div></article><article class="panel financing-form-panel"><h2>创建融资需求</h2><form class="financing-form" @submit.prevent="createNeed"><label class="field-caption"><span>融资金额</span><input v-model="form.amount" type="number" required/></label><label class="field-caption"><span>融资期限（月）</span><input v-model="form.termMonths" type="number" required/></label><label class="field-caption"><span>融资用途</span><select v-model="form.purpose"><option>经营周转资金</option><option>采购原材料</option><option>设备购置与技术改造</option><option>研发与产品升级</option></select></label><label class="field-caption"><span>还款来源</span><select v-model="form.repaymentSource"><option>项目回款与经营现金流</option><option>销售回款</option><option>应收账款回款</option></select></label><label class="field-caption"><span>担保方式</span><select v-model="form.guaranteeType"><option>信用担保</option><option>保证担保</option><option>抵押担保</option><option>无担保</option></select></label><label class="field-caption"><span>年化成本上限（0.08 即 8%）</span><input v-model="form.maxAnnualCost" type="number" step="0.001" placeholder="可接受年化成本"/></label><label class="field-caption"><span>紧急程度</span><select v-model="form.urgencyLevel"><option value="LOW">低</option><option value="NORMAL">正常</option><option value="HIGH">紧急</option></select></label><label class="field-caption"><span>期望到账日期</span><input v-model="form.expectedDate" type="date"/></label><button>保存草稿</button></form></article><article class="panel"><h2>需求解决路径</h2><table><thead><tr><th>需求编号</th><th>金额</th><th>期限</th><th>用途</th><th>状态</th><th>下一步</th></tr></thead><tbody><tr v-for="x in needs" :key="x.id" v-locate-record="x.needNo === route.query.needNo"><td>{{x.needNo}}<small v-if="x.recommendationSource" class="detail-text">来源：{{ sourceText(x.recommendationSource) }}<template v-if="x.sourceBusinessNo"> · {{ x.sourceBusinessNo }}</template></small></td><td>{{currency(x.amount)}}</td><td>{{x.termMonths}} 月</td><td>{{x.purpose}}</td><td><span class="badge active">{{status(x.status)}}</span></td><td class="action-cell"><button v-if="x.status==='DRAFT'" class="text-button" @click="needAction(x.id,'submit')">提交评估</button><button v-if="canAdmin&&['DRAFT','SUBMITTED','MATCHED','NO_MATCH'].includes(x.status)" class="text-button" @click="needAction(x.id,'evaluate')">{{x.status==='MATCHED'?'重新评估':'生成推荐方案'}}</button><button v-if="['MATCHED','APPLIED'].includes(x.status)" class="text-button" @click="openEvaluation(x.id)">选择方案并申请</button><button v-if="x.status==='NO_MATCH'" class="text-button" @click="openEvaluation(x.id)">查看评估结果</button></td></tr></tbody></table></article></template>
<template v-else-if="active==='products'"><div class="section-heading"><div><h2>融资产品库</h2><p>按额度、期限和费率比较产品，查看完整条款。</p></div></div><div class="quick-query-panel" role="search"><label>查询融资产品<input type="search" v-model="productQuery" placeholder="产品、机构、类型、额度或还款方式"/></label><span>匹配 {{filteredProducts.length}} 项</span></div>
<div class="product-compare" tabindex="0" role="region" aria-label="融资产品比较">
  <table>
    <thead><tr><th>产品 / 机构</th><th>额度范围（元）</th><th>期限（月）</th><th>年利率</th><th>综合费用</th><th>还款方式</th><th>操作</th></tr></thead>
    <tbody>
      <tr v-for="x in filteredProducts" :key="x.id">
        <td><b>{{x.productName}}</b><small>{{type(x.productType)}} · {{x.institutionName}}</small></td>
        <td>{{currency(x.minAmount)}}<small>至 {{currency(x.maxAmount)}}</small></td>
        <td>{{x.minTermMonths||'—'}} – {{x.maxTermMonths||'—'}}</td>
        <td>{{percent(x.annualRate)}}</td><td>{{percent(Number(x.feeRate)+Number(x.guaranteeFeeRate))}}</td>
        <td>{{({EQUAL_PRINCIPAL_INTEREST:'等额本息',EQUAL_PRINCIPAL:'等额本金',INTEREST_FIRST:'先息后本',BULLET:'到期一次还本付息'})[x.repaymentMethod] || x.repaymentMethod || '—'}}</td>
        <td><div class="action-cell"><button class="text-button" @click="explainProduct(x.id)">查看完整条款</button><button class="text-button" @click="active='needs'">前往融资需求</button><template v-if="canAdmin&&x.enterpriseId"><button class="text-button" @click="editProduct(x)">编辑</button><button class="danger-link" @click="toggleProduct(x)">停用</button></template></div></td>
      </tr>
      <tr v-if="!filteredProducts.length"><td colspan="7">{{loading?'正在加载产品…':'没有匹配的产品'}}</td></tr>
    </tbody>
  </table>
</div><article v-if="canAdmin" class="panel financing-form-panel"><h2>{{productForm.id?'编辑企业融资产品':'新增企业融资产品'}}</h2><form class="financing-form" @submit.prevent="saveProduct"><label class="field-caption"><span>产品名称</span><input v-model="productForm.productName" required/></label><label class="field-caption"><span>机构名称</span><input v-model="productForm.institutionName" required/></label><label class="field-caption"><span>产品类型</span><select v-model="productForm.productType"><option value="LOAN">贷款融资</option><option value="SUPPLY_CHAIN">供应链融资</option><option value="EQUITY">股权融资</option></select></label><label class="field-caption"><span>最低额度</span><input v-model="productForm.minAmount" type="number" required/></label><label class="field-caption"><span>最高额度</span><input v-model="productForm.maxAmount" type="number" required/></label><label class="field-caption"><span>最短期限（月）</span><input v-model="productForm.minTermMonths" type="number" placeholder="最短期限"/></label><label class="field-caption"><span>最长期限（月）</span><input v-model="productForm.maxTermMonths" type="number" placeholder="最长期限"/></label><label class="field-caption"><span>年利率（0.01 即 1%）</span><input v-model="productForm.annualRate" type="number" step="0.001" placeholder="年利率"/></label><label class="field-caption"><span>服务费率（0.01 即 1%）</span><input v-model="productForm.feeRate" type="number" step="0.001" placeholder="服务费率"/></label><label class="field-caption"><span>担保费率（0.01 即 1%）</span><input v-model="productForm.guaranteeFeeRate" type="number" step="0.001" placeholder="担保费率"/></label><label class="field-caption"><span>还款方式</span><input v-model="productForm.repaymentMethod"/></label><label class="field-caption"><span>准入材料说明</span><input v-model="productForm.requiredMaterials"/></label><button>{{productForm.id?'保存修改':'新增融资产品'}}</button><button v-if="productForm.id" class="secondary" type="button" @click="productForm=blankProduct()">取消编辑</button></form></article></template>
<template v-else-if="active==='match'"><div class="section-heading"><div><h2>评估、推荐与申请</h2><p>通过准入规则的产品可直接提交融资申请。</p></div></div><p v-if="evaluation && !evaluation.matches.some(x=>x.eligible)" class="form-error">当前没有满足额度、期限和成本条件的产品。可调整融资金额或期限后重新评估。</p><section v-if="!evaluation" class="module-body match-picker">
  <div class="module-line"><h2>选择已评估的融资需求</h2><button @click="active='needs'">全部需求 →</button></div>
  <div class="record-head loan-line"><span>融资用途 / 需求编号</span><span>状态</span><span>需求金额</span><span>操作</span></div>
  <button class="record-line loan-line" v-for="item in evaluatedNeeds" :key="item.id" @click="openEvaluation(item.id)">
    <span>{{item.purpose}}<small>{{item.needNo}}</small></span><span>{{status(item.status)}}</span><b>{{currency(item.amount)}}</b><span>查看评估 →</span>
  </button>
  <p v-if="!evaluatedNeeds.length">暂无已评估的需求，请先在融资需求页生成推荐方案。</p>
</section><template v-else><article class="panel"><h2>推荐方案：{{selectedNeed?.needNo}}</h2><table><thead><tr><th>排名</th><th>产品 / 机构</th><th>评分</th><th>年化成本</th><th>结果</th><th>操作</th></tr></thead><tbody><tr v-for="x in evaluation.matches" :key="x.id"><td>{{x.rankNo||'—'}}</td><td>{{x.productName}}<small class="detail-text">{{x.institutionName}} · {{type(x.productType)}}</small></td><td>{{x.matchScore||'—'}}</td><td>{{x.estimatedAnnualCost?percent(x.estimatedAnnualCost):'—'}}</td><td><span :class="['badge',x.eligible?'active':'disabled']">{{x.eligible?'可申请':x.rejectedReason}}</span></td><td><button v-if="x.eligible" class="text-button" @click="createApplication(x)">提交融资申请</button></td></tr></tbody></table></article><article class="panel"><h2>风险画像</h2><div v-for="x in evaluation.risks" :key="x.riskScore" class="risk-profile"><strong>{{x.riskLevel}} · 综合风险 {{x.riskScore}}</strong><p>{{x.attentionText}}</p></div></article></template></template>
<template v-else-if="active==='loan'"><article class="panel financing-form-panel"><h2>用户间虚拟借贷</h2><form class="financing-form" @submit.prevent="createLoan"><label class="field-caption"><span>出借人</span><select v-model="loanForm.lenderUserId" required><option disabled value="">选择出借人</option><option v-for="x in participants.filter(y=>y.identityType==='LENDER')" :key="x.userId" :value="x.userId">{{x.realName}} · 可用 {{currency(x.virtualFund)}}</option></select></label><label class="field-caption"><span>借款金额</span><input v-model="loanForm.amount" type="number" required/></label><label class="field-caption"><span>期限（月）</span><input v-model="loanForm.termMonths" type="number" required/></label><label class="field-caption"><span>年化利率（0.01 即 1%）</span><input v-model="loanForm.annualRate" type="number" step="0.001" placeholder="年化利率" required/></label><label class="field-caption"><span>用途</span><input v-model="loanForm.purpose" required/></label><button>提交贷款申请</button></form></article><article class="panel"><table><thead><tr><th>编号</th><th>借款人</th><th>出借人</th><th>金额</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="x in peerLoans" :key="x.id"><td>{{x.loanNo}}</td><td>{{x.borrowerName}}</td><td>{{x.lenderName}}</td><td>{{currency(x.principal)}}</td><td>{{status(x.status)}}</td><td><template v-if="x.lenderUsername===session.user?.username||canAdmin"><button v-if="x.status==='REQUESTED'" class="text-button" @click="reviewLoan(x.id,'approve')">同意</button><button v-if="x.status==='REQUESTED'" class="danger-link" @click="reviewLoan(x.id,'reject')">拒绝</button><button v-if="x.status==='APPROVED'" class="text-button" @click="disburseLoan(x.id)">发放资金</button></template></td></tr></tbody></table></article></template>
<template v-else-if="active==='equity'"><article v-if="canAdmin" class="panel financing-form-panel"><h2>创建股权融资事件</h2><form class="financing-form" @submit.prevent="createEquity"><label class="field-caption"><span>融资事件名称</span><input v-model="equityForm.eventName" required/></label><label class="field-caption"><span>目标募资金额</span><input v-model="equityForm.targetAmount" type="number" required/></label><label class="field-caption"><span>出让股权(%)</span><input v-model="equityForm.equityPercent" type="number" step="0.01" required/></label><label class="field-caption"><span>投前估值</span><input v-model="equityForm.preMoneyValuation" type="number" required/></label><label class="field-caption"><span>最低投资额</span><input v-model="equityForm.minInvestment" type="number" required/></label><label class="field-caption"><span>募集开始日期</span><input v-model="equityForm.startDate" type="date" required/></label><label class="field-caption"><span>募集结束日期</span><input v-model="equityForm.endDate" type="date" required/></label><label class="field-caption"><span>资金用途</span><input v-model="equityForm.useOfFunds" required/></label><button>创建并开放投资</button></form></article><div class="equity-layout"><article class="panel"><h2>融资事件</h2><div v-for="x in equityEvents" :key="x.id" class="equity-event" v-locate-record="x.eventNo === route.query.eventNo"><div><span :class="['badge',x.status==='OPEN'?'active':'disabled']">{{x.status==='OPEN'?'开放中':'已关闭'}}</span><h3>{{x.eventName}}</h3><p>{{x.eventNo}} · {{x.useOfFunds}}</p></div><div class="equity-stats"><span>已募 {{currency(x.raisedAmount)}} / {{currency(x.targetAmount)}}</span><small>出让 {{x.equityPercent}}% · 最低 {{currency(x.minInvestment)}}</small></div><form v-if="x.status==='OPEN'" @submit.prevent="invest(x)"><input aria-label="投资金额" v-model="investmentAmounts[x.id]" type="number" :min="x.minInvestment" placeholder="投资金额" required/><button>确认投资</button><button v-if="canAdmin" class="danger-link" type="button" @click="closeEquity(x.id)">关闭投资</button></form></div></article><article class="panel"><h2>股权结构表</h2><table><thead><tr><th>股东</th><th>账号</th><th>累计投资</th><th>持股比例</th></tr></thead><tbody><tr v-for="x in holdings" :key="x.username"><td>{{x.shareholderName}}</td><td>{{x.username}}</td><td>{{currency(x.investedAmount)}}</td><td>{{Number(x.holdingPercent).toFixed(2)}}%</td></tr></tbody></table></article></div></template>
<FollowUpList
  v-else-if="followingApplications"
  v-model:search="applicationQuery" v-model:page="applicationPage"
  title="处理中融资申请" search-label="搜索融资申请" placeholder="申请编号、用途、产品或机构"
  empty="暂无处理中的融资申请。" :loading="loading" :error="error"
  v-model:page-size="pageSize" :total="applicationTotal" :total-pages="applicationPages" @refresh="load"
>
  <table class="follow-up-grid">
    <colgroup><col style="width:23%"><col><col style="width:19%"><col style="width:15%"><col style="width:11%"><col class="follow-up-action-col"></colgroup>
    <thead><tr><th>申请编号</th><th>用途</th><th>产品</th><th class="follow-up-number">申请金额</th><th>状态</th><th>操作</th></tr></thead>
    <tbody>
      <tr v-for="item in shownApps" :key="item.id">
        <td :title="item.applicationNo">{{ item.applicationNo }}</td>
        <td :title="item.purpose">{{ item.purpose || '—' }}</td>
        <td :title="item.productName">{{ item.productName }}</td>
        <td class="follow-up-number">{{ currency(item.applyAmount) }}</td>
        <td><span class="badge warning">{{ status(item.status) }}</span></td>
        <td><button class="secondary follow-up-detail-button" @click="chosenApplication = item">查看详情</button></td>
      </tr>
    </tbody>
  </table>
</FollowUpList>
<template v-else-if="active==='applications'"><div class="section-heading"><div><h2>融资申请与进度</h2><p>每笔申请均可跳转回关联需求、财务入账和放款后的支付资金使用；将鼠标停在单号上可查看跨模块位置。</p></div></div><div class="quick-query-panel" role="search"><label>定位融资申请<input type="search" v-model="applicationQuery" placeholder="申请编号、需求、产品、机构或财务流水号"/></label><span>匹配 {{ filteredApps.length }} 笔</span></div><article class="panel"><table><thead><tr><th>申请编号</th><th>关联需求</th><th>产品 / 机构</th><th>申请金额</th><th>状态</th><th>流程与跳转</th></tr></thead><tbody><tr v-for="x in filteredApps" :key="x.id" v-locate-record="x.applicationNo === route.query.applicationNo"><td><b class="trace-number" title="融资管理 ＞ 申请与进度：本申请\n财务管理 ＞ 收支与往来：放款自动生成收入流水\n支付风控 ＞ 支付订单：可将已放款融资作为付款资金来源\n支付风控 ＞ 自动对账与支付风控：付款后产生对账与风险记录">{{x.applicationNo}}</b></td><td>{{x.needNo}}<small class="detail-text">{{x.purpose}}</small></td><td>{{x.productName}}<small class="detail-text">{{x.institutionName}}</small></td><td>{{currency(x.applyAmount)}}</td><td><span class="badge warning">{{status(x.status)}}</span><small v-if="x.cashTransactionNo" class="detail-text"><b class="trace-number" title="财务管理 ＞ 收支与往来：本笔放款收入\n财务管理 ＞ 报表与预测：计入现金流和预测\n融资管理 ＞ 申请与进度：对应本融资申请">已自动入账：{{x.cashTransactionNo}}</b></small></td><td class="action-cell"><button class="text-button" @click="openEvaluation(x.needId)">查看需求与评估</button><button class="text-button" @click="active='products';productQuery=x.productName">查看产品条款</button><button v-if="x.cashTransactionNo" class="text-button" @click="openFinanceFlow(x)">查看财务入账</button><button v-if="x.status==='DISBURSED'" class="text-button" @click="router.push({path:'/business-process/cashflow',query:{applicationId:x.id,step:'payment'}})">查看资金使用与付款</button><template v-if="canAdmin"><button v-if="['SUBMITTED','SUPPLEMENT','REVIEWING'].includes(x.status)" class="text-button" @click="advance(x.id,'approve')">批准申请</button><button v-if="['SUBMITTED','SUPPLEMENT','REVIEWING'].includes(x.status)" class="danger-link" @click="advance(x.id,'reject')">拒绝申请</button><button v-if="x.status==='APPROVED'" class="text-button" @click="advance(x.id,'disburse')">确认放款</button></template></td></tr></tbody></table></article></template>
<FollowUpDetail :open="!!chosenApplication" title="融资申请详情" :sections="applicationSections" @close="chosenApplication = null">
  <template v-if="canAdmin && chosenApplication" #actions>
    <button class="secondary follow-up-danger" @click="reviewFollowUp('reject')">拒绝申请</button>
    <button class="primary" @click="reviewFollowUp('approve')">批准申请</button>
  </template>
</FollowUpDetail>
<dialog v-if="productExplain" v-modal class="checkout-mask" aria-label="融资产品说明" @cancel.prevent="productExplain=null" @click.self="productExplain=null"><article class="checkout-dialog financing-guide"><button class="checkout-close" aria-label="关闭" @click="productExplain=null">×</button><h2>{{productExplain.product.productName}}：完整融资说明</h2><p><b>机构与类型：</b>{{productExplain.product.institutionName}} · {{type(productExplain.product.productType)}}</p><p><b>额度与期限：</b>{{currency(productExplain.product.minAmount)}} 至 {{currency(productExplain.product.maxAmount)}}；{{productExplain.product.minTermMonths||'—'}}–{{productExplain.product.maxTermMonths||'—'}} 月。</p><p><b>定价与还款：</b>年利率 {{percent(productExplain.product.annualRate)}}，服务费 {{percent(productExplain.product.feeRate)}}，担保费 {{percent(productExplain.product.guaranteeFeeRate)}}；{{productExplain.product.repaymentMethod||'以合同约定为准'}}。</p><p><b>申请材料：</b>{{materials(productExplain.product.requiredMaterials)}}</p><p><b>评估逻辑：</b>{{productExplain.logic}}</p><h3>准入与评分规则</h3><ul><li v-for="x in productExplain.rules" :key="x.ruleCode"><b>{{x.ruleName}}</b>：{{x.fieldCode}} {{x.operatorCode}} {{x.compareValue}}；{{x.rejectReason||'不满足时不进入推荐方案'}}。</li><li v-if="!productExplain.rules.length">本产品使用额度、期限、综合成本和企业风险画像的基础校验。</li></ul><button class="primary" @click="productExplain=null">我知道了</button></article></dialog>
</section><p v-if="adminFeedback && !adminReview" role="status" class="form-hint">{{adminFeedback}}</p>
<dialog v-if="adminReview && canAdmin" v-modal class="checkout-mask" aria-label="管理员申请处理" @cancel.prevent="!adminBusy && (adminReview=null)" @click.self="!adminBusy && (adminReview=null)"><article class="checkout-dialog financing-guide"><h2>{{adminReview.label}}</h2><p>请核对本申请材料、用途、金额和处理依据。审批决定会写入操作时间线；批准不代表已经放款。</p><label>处理意见与核验依据<textarea v-model="adminNote" rows="4" maxlength="500" placeholder="填写核对的资料、处理理由及必要的后续要求" :disabled="adminBusy"></textarea></label><p v-if="adminReview.action==='disburse'">确认前应核对到账凭证和收款账户；此操作会记录放款并同步财务流水。</p><p role="status">{{adminFeedback}}</p><div class="report-actions"><button class="secondary" :disabled="adminBusy" @click="adminReview=null">取消</button><button class="primary" :disabled="adminBusy || !adminNote.trim()" @click="submitAdminReview">{{adminBusy?'提交中…':'确认'+adminReview.label}}</button></div></article></dialog>
</template>








