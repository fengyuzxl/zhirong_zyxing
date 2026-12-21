<script setup>
import { ArrowUpRight, ArrowRight, Eye, EyeOff, RefreshCw, ChevronRight, ChevronLeft, Plus, Upload, Download, Search, ListFilter, ShieldAlert, Layers, CreditCard, ChartSpline, Receipt, ChartPie } from 'lucide-vue-next'
import TaskWheel from '../components/TaskWheel.vue'
import { downloadCsv } from '../components/workbench'
const actionIcons = { payment: CreditCard, cashflow: ChartSpline, receivable: Receipt, equity: ChartPie }
import { computed, onMounted, onUnmounted, reactive, ref, watch } from "vue";
import { useRoute } from "vue-router";
import DataInventory from "../components/DataInventory.vue";
import { clearProcessDraft, hasProcessDraft, processDefinitions, processTerminal } from "../processFlow";
import { api, session } from "../session";
import { ledgerSourceFor, ledgerSources, matchesLedgerQuery } from "../ledgerSearch";

const route = useRoute();
const showData = computed(() => route.query.view === "sources");
const canViewFinance = computed(() => hasMenu("finance:view"));
const canViewPayment = computed(() => hasMenu("payment:view"));
const canViewFinancing = computed(() => hasMenu("financing:view"));

const snapshot = reactive({ finance: null, payment: null, financing: null, transactions: null });
const errors = reactive({});
const loading = ref(false);
const savedSteps = ref({});
const checkingDrafts = ref(true);
const ledgerSource = ref("");
const ledgerSearch = ref("");
const ledgerViewport = ref(null);
const pageSize = ref(8);
const page = ref(1);

const hidden = ref(false)
const filters = ref(false)
const order = ref('new')
const canWrite = computed(()=>session.user?.roles?.some(r=>['企业管理员','普通用户'].includes(r)))
const metrics = [
  { key:'income', label:'累计收入' }, {key:'expense',label:'累计支出'},
  { key:'receivable',label:'未结应收' }, {key:'payable',label:'未结应付' }
]
const actions = [
  { key: "payment", detail: "选择应付款并办理支付", mark: "付" },
  { key: "cashflow", detail: "识别资金缺口并申请融资", mark: "融" },
  { key: "receivable", detail: "以未结应收账款申请融资", mark: "收" },
  { key: "equity", detail: "核对融资轮次并模拟认购", mark: "股" },
];

const followUps = [
  { resource: "payment", field: "riskCount", label: "支付风险", path: "/payment", tab: "risk" },
  { resource: "payment", field: "differenceCount", label: "对账差异", path: "/payment", tab: "reconciliation" },
  { resource: "financing", field: "reviewingCount", label: "融资申请", path: "/financing", tab: "applications" },
];

const dataSources = [
  { title: "模拟经营情景", text: "示例业务按收款、付款、放款、到账和对账规则生成，用于课程演示。" },
  { title: "公开统计参考", text: "公开统计仅用于宏观背景和模型参数，不计入企业账本。", url: "https://www.stats.gov.cn/zwfwck/sjfb/202601/t20260127_1962382.html" },
  { title: "导入的授权数据", text: "导入流水保留来源信息，可凭原始文件和单据进一步核对。" },
];

const currency = new Intl.NumberFormat("zh-CN", { style: "currency", currency: "CNY" });
const searchTerm = computed(() => ledgerSearch.value.trim().toLowerCase());
const bookedTransactions = computed(() =>
  snapshot.transactions?.filter((entry) => entry.status === "CONFIRMED") ?? [],
);
const ledgerLinks = computed(() => [
  { source: "", label: "全部" },
  ...ledgerSources.filter(({ source }) => source !== "OTHER" || ledgerSource.value === "OTHER"
    || bookedTransactions.value.some((entry) => ledgerSourceFor(entry.sourceType) === "OTHER")),
]);
const searchedTransactions = computed(() =>
  bookedTransactions.value.filter((entry) => matchesLedgerQuery(entry, searchTerm.value)),
);
const ledgerCounts = computed(() => {
  const counts = {};
  for (const entry of searchedTransactions.value) {
    const group = ledgerSourceFor(entry.sourceType);
    counts[group] = (counts[group] ?? 0) + 1;
  }
  return { ...counts, "": searchedTransactions.value.length };
});
const selectedRows = computed(() =>
  ledgerSource.value
    ? searchedTransactions.value.filter((entry) => ledgerSourceFor(entry.sourceType) === ledgerSource.value)
    : searchedTransactions.value,
);
const matchingTransactions = computed(()=>order.value==='new' ? selectedRows.value : [...selectedRows.value].reverse())
const ledgerDestination = computed(() => ({
  path: "/finance",
  query: {
    tab: "data",
    status: "CONFIRMED",
    source: ledgerSource.value || undefined,
    transaction: ledgerSearch.value.trim() || undefined,
  },
}));
const pageCount = computed(() => Math.max(1, Math.ceil(matchingTransactions.value.length / pageSize.value)));
const pageStart = computed(() => (page.value - 1) * pageSize.value);
const pageTransactions = computed(() => matchingTransactions.value.slice(pageStart.value, pageStart.value + pageSize.value));
const visibleActions = computed(() =>
  actions.filter(({ key }) => canViewFinance.value && (
    key === "payment" ? canViewPayment.value : canViewFinancing.value
  )),
);
const visibleFollowUps = computed(() =>
  followUps.filter(({ resource }) => resource === "payment" ? canViewPayment.value : canViewFinancing.value),
);

function hasMenu(code) {
  return session.menus.some((menu) => menu.code === code);
}

function amount(value) {
  return value == null ? "—" : currency.format(value);
}

const grouped = computed(()=>visibleFollowUps.value.map(item=>({
  ...item,index:followUps.indexOf(item),count:snapshot[item.resource]?.[item.field]
})))
const highRisk = computed(()=>snapshot.risks?.filter(x=>x.status==='OPEN' && x.riskLevel==='HIGH') ?? [])
const net = computed(()=>snapshot.finance ? snapshot.finance.income-snapshot.finance.expense : null)
const display = value=>hidden.value ? '••••••' : amount(value)?.replace(/\.00$/, '')
function exportLedger(){
  downloadCsv('已确认入账流水.csv',[
    {key:'transactionDate',label:'日期'}, {key:'transactionNo',label:'流水号'},
    {key:'accountName',label:'账户'}, {key:'partnerName',label:'往来方'},
    {key:'sourceLabel',label:'来源'}, {key:'direction',label:'方向'}, {key:'amount',label:'金额'}
  ],matchingTransactions.value)
}
function processLink(key) {
  const step = savedSteps.value[key] || processDefinitions[key].steps[0].key;
  return { path: "/business-process/" + key, query: { step } };
}

async function restoreProcess() {
  const user = session.user;
  const enterprise = user?.enterpriseId || user?.enterpriseName;
  const userId = user?.userId || user?.id || user?.username;
  const base = `zhirong-process:${enterprise}:${userId}`;
  try {
    const legacy = JSON.parse(sessionStorage.getItem(base + ":active") || "null");
    await Promise.all(visibleActions.value.map(async ({ key }) => {
      const storageKey = base + ":" + key;
      const storedDraft = sessionStorage.getItem(storageKey);
      const draft = JSON.parse(storedDraft || "null");
      if (!hasProcessDraft(draft)) return;
      const tracePath = key === "payment" && draft.orderId
        ? "/api/flow/payment/" + draft.orderId
        : key === "equity" && draft.eventId && draft.investmentId
          ? "/api/flow/equity/" + draft.eventId
          : key !== "payment" && key !== "equity" && draft.applicationId
            ? "/api/flow/financing/" + draft.applicationId
            : null;
      if (tracePath) {
        const trace = await api(tracePath).catch(() => null);
        if (sessionStorage.getItem(storageKey) !== storedDraft) return;
        if (processTerminal(key, draft, trace)) {
          clearProcessDraft(base, key);
          return;
        }
      }
      const flow = processDefinitions[key];
      const stored = sessionStorage.getItem(storageKey + ":step") || (legacy?.kind === key ? legacy.step : null);
      const step = key === "cashflow" && stored === "payment" ? "receipt"
        : key === "equity" && stored === "invest" ? "terms" : stored;
      savedSteps.value[key] = flow.steps.find((item) => item.key === step)?.key || flow.steps[0].key;
    }));
  } catch {
    savedSteps.value = {};
  } finally {
    checkingDrafts.value = false;
  }
}

async function loadResource(key, url) {
  delete errors[key];
  try {
    snapshot[key] = await api(url);
  } catch {
    errors[key] = true;
    snapshot[key] = null;
  }
}

let pendingLedger;
function refreshLedger() {
  if (!canViewFinance.value || showData.value) return;
  if (!pendingLedger) {
    pendingLedger = loadResource("transactions", "/api/finance/transactions")
      .finally(() => { pendingLedger = null; });
  }
  return pendingLedger;
}

async function refresh() {
  if (loading.value) return;
  loading.value = true;
  await Promise.all([
    refreshLedger(),
    canViewFinance.value && loadResource("finance", "/api/finance/overview"),
    canViewPayment.value && loadResource("risks", "/api/payment/risks"),
    canViewPayment.value && loadResource("payment", "/api/payment/overview"),
    canViewFinancing.value && loadResource("financing", "/api/financing/overview"),
  ]);
  loading.value = false;
}

function refreshVisibleLedger() {
  if (document.visibilityState === "visible") refreshLedger();
}

onMounted(() => {
  restoreProcess();
  document.addEventListener("visibilitychange", refreshVisibleLedger);
});
onUnmounted(() => document.removeEventListener("visibilitychange", refreshVisibleLedger));
watch(ledgerSource, refreshLedger);
watch([searchTerm, ledgerSource, order], () => { page.value = 1; }, { flush: "sync" });
watch(pageCount, (count) => { page.value = Math.min(page.value, count); }, { flush: "sync" });
watch(ledgerViewport, (element, _, onCleanup) => {
  if (!element) return;
  function measurePage() {
    const top = element.getBoundingClientRect().top + window.scrollY
    const nextSize = Math.max(4, Math.min(16, Math.floor((window.innerHeight - top - 115) / 49)))
    if (nextSize === pageSize.value) return;
    const firstRow = pageStart.value;
    pageSize.value = nextSize;
    page.value = Math.min(pageCount.value, Math.floor(firstRow / nextSize) + 1);
  }
  const observer = new ResizeObserver(measurePage);
  observer.observe(element.closest(".book"));
  observer.observe(element);
  window.addEventListener("resize", measurePage);
  measurePage();
  onCleanup(() => {
    observer.disconnect();
    window.removeEventListener("resize", measurePage);
  });
}, { flush: "post" });
watch(showData, (dataPage) => {
  if (!dataPage) refresh();
}, { immediate: true });
</script>

<template>
  <section class="operations-desk" :class="{ 'operations-desk--home': !showData }">
    <div v-if="showData" class="desk-heading book-line">
      <h1>{{ showData ? "数据与来源" : "工作台" }}</h1>
      <div class="desk-tools">

        <RouterLink
          :to="showData ? { path: '/' } : { path: '/', query: { view: 'sources' } }"
          class="desk-button"
        > {{ showData ? "返回工作台" : "数据与来源" }}</RouterLink>
      </div>
    </div>

    <template v-if="showData">
      <DataInventory v-if="canViewFinance" />
      <section class="desk-surface source-notes" aria-labelledby="source-notes-title">
        <h2 id="source-notes-title">数据使用说明</h2>
        <dl>
          <div v-for="source in dataSources" :key="source.title">
            <dt>{{ source.title }}</dt>
            <dd>
              {{ source.text }}
              <a v-if="source.url" :href="source.url" target="_blank" rel="noreferrer">查看发布来源</a>
            </dd>
          </div>
        </dl>
      </section>
    </template>


    <template v-else>
      <h1 v-if="!canViewFinance" class="visually-hidden">工作台</h1>
      <div class="book" v-if="canViewFinance">
        <div class="book-summary">
          <div class="book-line">
            <h1>账面资金 <small>CNY</small>
              <button :aria-label="hidden?'显示金额':'隐藏金额'" @click="hidden=!hidden"><component :is="hidden?EyeOff:Eye" :size="17"/></button>
            </h1>
            <button :disabled="loading" @click="refresh"><RefreshCw :size="16" :class="{spinning:loading}"/>{{loading?'刷新中…':'刷新数据'}}</button>
          </div>
          <div v-if="errors.finance" role="alert">资金指标暂时无法加载，请刷新数据。</div>
          <div class="book-line balance-line">
            <div class="balance"><small>¥</small>{{hidden?'••••••':snapshot.finance ? currency.formatToParts(snapshot.finance.cashBalance).filter(p=>['minusSign','integer','group'].includes(p.type)).map(p=>p.value).join('') : '—'}}<em v-if="snapshot.finance && !hidden">.{{currency.formatToParts(snapshot.finance.cashBalance).find(p=>p.type==='fraction').value}}</em></div>
            <div v-if="canWrite" class="book-actions">
              <RouterLink class="new-entry" to="/finance?tab=data&entry=add"><Plus :size="18"/>登记收支</RouterLink>
              <RouterLink to="/finance?tab=data&entry=import"><Upload :size="16"/>批量导入</RouterLink>
            </div>
          </div>
          <RouterLink class="net" to="/finance?tab=report">累计净流入 <b>{{!hidden && net>0?'+':''}}{{hidden?'••••••':amount(net)}}</b></RouterLink>
          <div class="book-metrics">
            <RouterLink v-for="metric in metrics" :key="metric.key" :to="['income','expense'].includes(metric.key)?'/finance?tab=overview#flow':'/finance?tab=data'">
              {{metric.label}} <ArrowUpRight :size="13"/><strong>{{display(snapshot.finance?.[metric.key])}}</strong>
            </RouterLink>
          </div>
        </div>
        <div class="book-line ledger-top">
          <h2>入账流水 <small>{{matchingTransactions.length}}</small></h2>
          <div class="ledger-controls">
            <label><Search :size="17"/><input class="ledger-search" type="search" aria-label="搜索入账流水" placeholder="搜索流水号、往来方" v-model="ledgerSearch"></label>
            <button :aria-expanded="filters" :class="{chosen:ledgerSource}" @click="filters=!filters"><ListFilter :size="17"/>筛选{{ledgerSource?' · 1':''}}</button>
            <button title="导出筛选后的流水" aria-label="导出筛选后的流水" :disabled="!matchingTransactions.length" @click="exportLedger"><Download :size="18"/></button>
          </div>
        </div>
        <div class="ledger-links" v-if="filters">
          <button v-for="item in ledgerLinks" :key="item.source" :aria-pressed="ledgerSource===item.source" @click="ledgerSource=item.source">{{item.label}} {{ledgerCounts[item.source]??0}}</button>
        </div>
        <div ref="ledgerViewport" class="book-scroll">
          <p v-if="errors.transactions" role="alert">流水加载失败，请刷新数据。</p>
          <p v-else-if="!snapshot.transactions">正在查询流水…</p>
          <p v-else-if="!pageTransactions.length" role="status">暂无匹配流水 <button @click="ledgerSearch='';ledgerSource=''">清除筛选</button></p>
          <table v-else class="desk-table">
            <thead><tr><th :aria-sort="order==='new'?'descending':'ascending'"><button @click="order=order==='new'?'old':'new'">入账日期 {{order==='new'?'↓':'↑'}}</button></th><th>流水号</th><th>账户 / 往来方</th><th>业务来源</th><th>金额（元）</th></tr></thead>
            <tbody>
              <tr v-for="entry in pageTransactions" :key="entry.id">
                <td>{{entry.transactionDate}}</td>
                <td><RouterLink :to="{path:'/finance',query:{tab:'data',transaction:entry.transactionNo}}">{{entry.transactionNo}}</RouterLink></td>
                <td>{{entry.partnerName || entry.accountName}}</td><td>{{entry.sourceLabel}}</td>
                <td :class="{positive:entry.direction==='IN'}">{{hidden?'••••••':(entry.direction==='IN'?'+':'−')+Number(entry.amount).toLocaleString('en-US',{minimumFractionDigits:2,maximumFractionDigits:2})}} <ArrowUpRight :size="14"/></td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="book-line book-page">
          <RouterLink :to="ledgerDestination">全部台账 <ArrowUpRight :size="15"/></RouterLink>
          <span aria-live="polite">共 {{matchingTransactions.length}} 笔</span>
          <button aria-label="上一页" :disabled="page<=1" @click="page--"><ChevronLeft :size="18"/></button>
          <b>{{page}} / {{pageCount}}</b>
          <button aria-label="下一页" :disabled="page>=pageCount" @click="page++"><ChevronRight :size="18"/></button>
        </div>
        <RouterLink to="/?view=sources">数据与来源 <ArrowUpRight :size="14"/></RouterLink>
      </div>
      <div id="pending" class="queue" v-if="visibleFollowUps.length||visibleActions.length">
        <template v-if="grouped.length">
          <div class="book-line"><h2>待跟进</h2><button v-if="visibleActions.length" @click="$refs.business.scrollIntoView({block:'center'})">业务办理 <ArrowUpRight :size="16"/></button></div>
          <TaskWheel :items="grouped"/>
          <button v-if="grouped.some(x=>x.count==null)&&!loading" @click="refresh">加载失败，点击重试</button>
          <RouterLink class="risk-focus" v-if="highRisk.length" :to="{path:'/payment',query:{tab:'risk',riskOrderNo:highRisk[0].orderNo}}">
            <div class="book-line"><span><ShieldAlert :size="18"/> 高风险付款复核</span><span>{{highRisk.length}} 笔待复核</span></div>
            <h3>{{highRisk[0].orderNo}}</h3>
            <strong>{{hidden?'••••••':amount(highRisk[0].amount)}}</strong>
            <p>{{hidden?'金额已隐藏，进入详情查看风险原因':highRisk[0].reasonText}}</p>
            <div class="book-line">查看风险详情 <ArrowRight :size="18"/></div>
          </RouterLink>
        </template>
        <div ref="business"><section v-if="visibleActions.length" class="desk-surface" aria-labelledby="desk-actions-title">
            <div class="surface-heading"><h2 id="desk-actions-title"><Layers :size="19"/>业务办理</h2></div>
            <ul class="desk-actions">
              <li v-for="action in visibleActions" :key="action.key">
                <RouterLink v-if="!checkingDrafts" :to="processLink(action.key)">
                  <span class="action-mark" :class="'action-mark--' + action.key" aria-hidden="true"><component :is="actionIcons[action.key]" :size="18" /></span>
                  <span class="action-label">
                    <strong>{{ processDefinitions[action.key].title }}</strong>
                    <span>{{ action.detail }}</span>
                  </span>
                  <span class="action-verb">{{ savedSteps[action.key] ? "继续办理" : "开始办理" }}</span>
                </RouterLink>
                <div v-else class="desk-action-loading" aria-busy="true">{{ processDefinitions[action.key].title }}</div>
              </li>
            </ul>
          </section></div>
        <RouterLink v-if="!canViewFinance" to="/?view=sources">数据与来源</RouterLink>
      </div>
      <p v-else-if="!canViewFinance">当前账号没有可用的业务入口。<RouterLink to="/?view=sources">数据与来源</RouterLink></p>
    </template>
  </section>
</template>
<style scoped>
.source-notes { margin-top: 16px; padding: 16px; }
.source-notes dl { display: grid; gap: 14px; margin: 14px 0 0; }
.source-notes dl div { display: grid; grid-template-columns: 130px minmax(0, 1fr); gap: 6px 12px; }
.source-notes dt { font-weight: 650; }
.source-notes dd { margin: 0; color: var(--label); }


</style>
