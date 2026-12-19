<script setup>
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

const metrics = [
  { key: "cashBalance", label: "账面资金", tab: "overview" },
  { key: "netCash", label: "累计净流入", tab: "report" },
  { key: "receivable", label: "未结应收", tab: "data" },
  { key: "payable", label: "未结应付", tab: "data" },
];

const actions = [
  { key: "payment", detail: "选择应付款并办理支付", mark: "付" },
  { key: "cashflow", detail: "识别资金缺口并申请融资", mark: "融" },
  { key: "receivable", detail: "以未结应收账款申请融资", mark: "收" },
  { key: "equity", detail: "核对融资轮次并模拟认购", mark: "股" },
];

const followUps = [
  { resource: "payment", field: "riskCount", label: "未关闭支付风险", path: "/payment", tab: "risk" },
  { resource: "payment", field: "differenceCount", label: "待处理对账差异", path: "/payment", tab: "reconciliation" },
  { resource: "financing", field: "reviewingCount", label: "处理中融资申请", path: "/financing", tab: "applications" },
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
const matchingTransactions = computed(() =>
  ledgerSource.value
    ? searchedTransactions.value.filter((entry) => ledgerSourceFor(entry.sourceType) === ledgerSource.value)
    : searchedTransactions.value,
);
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

function metricAmount(key) {
  const finance = snapshot.finance;
  if (!finance) return "—";
  return amount(key === "netCash" ? Number(finance.income) - Number(finance.expense) : finance[key]);
}

function followUpCount(item) {
  return snapshot[item.resource]?.[item.field];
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
watch([searchTerm, ledgerSource], () => { page.value = 1; }, { flush: "sync" });
watch(pageCount, (count) => { page.value = Math.min(page.value, count); }, { flush: "sync" });
watch(ledgerViewport, (element, _, onCleanup) => {
  if (!element) return;
  function measurePage() {
    const style = getComputedStyle(element);
    const rowHeight = Number.parseFloat(style.getPropertyValue("--ledger-row-height"));
    const headerHeight = Number.parseFloat(style.getPropertyValue("--ledger-header-height"));
    const fallback = Number(style.getPropertyValue("--ledger-fallback-size"));
    const nextSize = style.getPropertyValue("--ledger-fits-window").trim() === "1"
      ? Math.max(1, Math.floor((element.clientHeight - headerHeight) / rowHeight))
      : fallback;
    if (nextSize === pageSize.value) return;
    const firstRow = pageStart.value;
    pageSize.value = nextSize;
    page.value = Math.min(pageCount.value, Math.floor(firstRow / nextSize) + 1);
  }
  const observer = new ResizeObserver(measurePage);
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
    <div class="desk-heading">
      <h1>{{ showData ? "数据与来源" : "工作台" }}</h1>
      <div class="desk-tools">
        <button v-if="!showData" type="button" class="desk-button" :disabled="loading" @click="refresh">
          {{ loading ? "更新中…" : "刷新数据" }}
        </button>
        <RouterLink
          :to="showData ? { path: '/' } : { path: '/', query: { view: 'sources' } }"
          class="desk-button"
        >{{ showData ? "返回工作台" : "数据与来源" }}</RouterLink>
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
      <section v-if="canViewFinance" class="desk-metrics" aria-label="企业资金指标">
        <div v-if="errors.finance" class="desk-state" role="status">资金指标暂时无法加载，请刷新数据。</div>
        <RouterLink
          v-for="metric in metrics"
          :key="metric.key"
          :to="{ path: '/finance', query: { tab: metric.tab } }"
          class="desk-metric"
        >
          <span>{{ metric.label }}</span>
          <strong>{{ metricAmount(metric.key) }}</strong>
        </RouterLink>
      </section>

      <div class="desk-grid" :class="{ 'desk-grid--single': !canViewFinance || (!visibleFollowUps.length && !visibleActions.length) }">
        <section v-if="canViewFinance" class="desk-surface ledger" aria-labelledby="ledger-title">
          <div class="surface-heading">
            <h2 id="ledger-title">最近入账流水</h2>
            <div class="ledger-heading-actions">
              <input
                v-model="ledgerSearch"
                type="search"
                class="ledger-search"
                aria-label="搜索入账流水"
                placeholder="搜索流水号、往来方或来源"
              />
              <RouterLink :to="ledgerDestination">查看流水台账</RouterLink>
            </div>
          </div>
          <div class="ledger-toolbar">
            <div class="ledger-links" role="group" aria-label="筛选最近入账流水">
              <button
                v-for="item in ledgerLinks"
                :key="item.source"
                type="button"
                :aria-pressed="ledgerSource === item.source"
                @click="ledgerSource = item.source"
              >
                {{ item.label }}
                <span v-if="snapshot.transactions" class="ledger-filter-count">{{ ledgerCounts[item.source] ?? 0 }}</span>
              </button>
            </div>
          </div>

          <div ref="ledgerViewport" class="desk-table-wrap">
            <p v-if="errors.transactions" class="desk-state" role="status">流水暂时无法加载，请刷新数据。</p>
            <p v-else-if="!snapshot.transactions" class="desk-state" role="status">正在查询流水…</p>
            <p v-else-if="!pageTransactions.length" class="desk-state" role="status">
              {{ searchTerm || ledgerSource ? "没有符合当前条件的入账流水" : "暂无已入账流水" }}
            </p>
            <table v-else class="desk-table" :class="{ 'desk-table--full': pageTransactions.length === pageSize }">
              <thead>
                <tr><th scope="col">流水</th><th scope="col">业务来源</th><th scope="col">日期</th><th scope="col">金额</th></tr>
              </thead>
              <tbody>
                <tr v-for="entry in pageTransactions" :key="entry.id">
                  <td>
                    <RouterLink
                      :to="{ path: '/finance', query: { tab: 'data', transaction: entry.transactionNo } }"
                      :title="entry.partnerName || entry.accountName || entry.transactionNo"
                    >
                      {{ entry.partnerName || entry.accountName || entry.transactionNo }}
                    </RouterLink>
                    <span v-if="entry.partnerName || entry.accountName" class="entry-number" :title="entry.transactionNo">{{ entry.transactionNo }}</span>
                  </td>
                  <td>{{ entry.sourceLabel }}</td>
                  <td>
                    {{ entry.transactionDate }}
                    <span class="entry-source">{{ entry.sourceLabel }}</span>
                  </td>
                  <td class="entry-amount" :class="{ 'entry-income': entry.direction === 'IN' }">
                    {{ entry.direction === "OUT" ? "−" : "+" }}{{ amount(entry.amount) }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <div v-if="snapshot.transactions" class="ledger-pagination">
            <span class="ledger-count" aria-live="polite">
              <template v-if="matchingTransactions.length">
                {{ pageStart + 1 }}–{{ pageStart + pageTransactions.length }} / 共 {{ matchingTransactions.length }} 笔
              </template>
              <template v-else>共 0 笔</template>
            </span>
            <div v-if="pageCount > 1" class="ledger-page-controls" role="group" aria-label="流水分页">
              <button type="button" :disabled="page === 1" @click="page--">上一页</button>
              <span aria-live="polite">第 {{ page }} / {{ pageCount }} 页</span>
              <button type="button" :disabled="page === pageCount" @click="page++">下一页</button>
            </div>
          </div>
        </section>

        <div v-if="visibleFollowUps.length || visibleActions.length" class="desk-queue">
          <section v-if="visibleFollowUps.length" class="desk-surface" aria-labelledby="follow-up-title">
            <div class="surface-heading"><h2 id="follow-up-title">待跟进</h2></div>
            <ul class="follow-up-list">
              <li v-for="item in visibleFollowUps" :key="item.field">
                <RouterLink :to="{ path: item.path, query: { tab: item.tab, followUp: item.field } }">
                  <span>{{ item.label }}</span>
                  <strong :class="{ 'has-items': followUpCount(item) > 0 }">
                    {{ errors[item.resource] ? "读取失败" : (followUpCount(item) ?? "—") }}
                  </strong>
                </RouterLink>
              </li>
            </ul>
          </section>

          <section v-if="visibleActions.length" class="desk-surface" aria-labelledby="desk-actions-title">
            <div class="surface-heading"><h2 id="desk-actions-title">业务办理</h2></div>
            <ul class="desk-actions">
              <li v-for="action in visibleActions" :key="action.key">
                <RouterLink v-if="!checkingDrafts" :to="processLink(action.key)">
                  <span class="action-mark" :class="'action-mark--' + action.key" aria-hidden="true">{{ action.mark }}</span>
                  <span class="action-label">
                    <strong>{{ processDefinitions[action.key].title }}</strong>
                    <span>{{ action.detail }}</span>
                  </span>
                  <span class="action-verb">{{ savedSteps[action.key] ? "继续办理" : "开始办理" }}</span>
                </RouterLink>
                <div v-else class="desk-action-loading" aria-busy="true">{{ processDefinitions[action.key].title }}</div>
              </li>
            </ul>
          </section>
        </div>
      </div>
      <p v-if="!canViewFinance && !visibleFollowUps.length && !visibleActions.length" class="desk-state">
        当前账号没有可用的财务办理入口。
      </p>
    </template>
  </section>
</template>

<style scoped>
.operations-desk {
  --ink: #142c48;
  --label: #516781;
  --line: #dce5f0;
  --blue: #225ba6;
  --pale: #f4f7fb;
  --green: #17664f;
  --amber: #895009;
  padding: 22px clamp(16px, 2.2vw, 36px) 34px;
  color: var(--ink);
}

.desk-heading,
.desk-tools,
.surface-heading,
.ledger-heading-actions,
.ledger-links,
.ledger-toolbar,
.ledger-pagination,
.ledger-page-controls {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.desk-heading {
  justify-content: space-between;
  margin-bottom: 18px;
}

.desk-heading h1 {
  margin: 0;
  color: var(--ink);
  font-size: clamp(30px, 3vw, 42px);
  line-height: 1.15;
  letter-spacing: -.02em;
}

.desk-button,
.ledger-links button,
.ledger-page-controls button {
  display: inline-flex;
  align-items: center;
  min-height: 38px;
  padding: 7px 12px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: white;
  color: var(--blue);
  font: inherit;
  font-size: 14px;
  font-weight: 650;
  text-decoration: none;
}

.desk-button:not(:disabled) { cursor: pointer; }
.desk-button:disabled, .ledger-page-controls button:disabled { opacity: .55; cursor: default; }
.desk-button:hover:not(:disabled),
.ledger-links button:hover,
.ledger-page-controls button:hover:not(:disabled) { border-color: #91b5e1; background: #eaf2ff; }

.desk-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  margin-bottom: 16px;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: white;
}

.desk-metric {
  display: grid;
  gap: 8px;
  padding: 15px 17px 16px;
  color: var(--ink);
  text-decoration: none;
}

.desk-metric + .desk-metric { border-left: 1px solid var(--line); }
.desk-metric:first-of-type { color: white; background: #173657; }
.desk-metric:hover { background: var(--pale); }
.desk-metric:first-of-type:hover { background: #214870; }
.desk-metric span { color: var(--label); font-size: 13px; font-weight: 650; }
.desk-metric:first-of-type span { color: #e0ebf7; }

.desk-metric strong {
  font-size: clamp(19px, 2vw, 29px);
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
  letter-spacing: -.035em;
  overflow-wrap: anywhere;
}

.desk-metrics .desk-state { grid-column: 1 / -1; }

.desk-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(290px, 340px);
  gap: 16px;
  align-items: stretch;
}

.desk-grid--single { grid-template-columns: minmax(0, 1fr); }
.desk-queue { display: grid; gap: 14px; min-width: 0; }

.desk-surface {
  min-width: 0;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fff;
  overflow: hidden;
}

.surface-heading {
  justify-content: space-between;
  padding: 14px 16px 12px;
}

.surface-heading h2,
.source-notes h2 {
  margin: 0;
  font-size: 19px;
  line-height: 1.4;
  color: var(--ink);
}

.surface-heading a, .source-notes a {
  color: var(--blue);
  font-size: 14px;
  font-weight: 650;
}

.ledger-toolbar {
  justify-content: space-between;
  flex: none;
  padding: 0 16px 12px;
}

.ledger-links { gap: 7px; }

.ledger-links button {
  min-height: 35px;
  cursor: pointer;
  gap: 5px;
}

.ledger-filter-count { font-size: 12px; font-variant-numeric: tabular-nums; }

.ledger-links button[aria-pressed="true"] {
  border-color: var(--blue);
  background: var(--blue);
  color: white;
}

.ledger-search {
  box-sizing: border-box;
  width: min(100%, 238px);
  min-height: 36px;
  padding: 6px 10px;
  border: 1px solid #cbd9e9;
  border-radius: 7px;
  background: white;
  color: var(--ink);
  font: inherit;
  font-size: 13px;
}

.ledger-heading-actions { justify-content: flex-end; }

.ledger-pagination {
  justify-content: space-between;
  flex: none;
  min-height: 52px;
  padding: 8px 16px;
  border-top: 1px solid var(--line);
  color: var(--label);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.ledger-page-controls button {
  min-height: 31px;
  padding: 4px 9px;
  cursor: pointer;
  font-size: 13px;
}

.desk-table-wrap {
  --ledger-fallback-size: 8;
  --ledger-header-height: 36px;
  --ledger-row-height: 56px;
  overflow: auto;
  min-height: 0;
}

.desk-table-wrap .desk-table {
  min-width: 440px;
  margin: 0;
  table-layout: fixed;
}
.desk-table-wrap .desk-table th,
.desk-table-wrap .desk-table td { padding: 7px 12px; }
.desk-table th:nth-child(1) { width: 35%; }
.desk-table th:nth-child(2) { width: 22%; }
.desk-table th:nth-child(3) { width: 19%; }
.desk-table th:nth-child(4) { width: 24%; }

.desk-table-wrap .desk-table th {
  height: var(--ledger-header-height);
  background: var(--pale);
  color: var(--label);
  font-size: 12px;
}

.desk-table tbody tr { height: var(--ledger-row-height); }
.desk-table td { font-size: 14px; line-height: 1.25; }
.desk-table tr:last-child td { border-bottom: 0; }
.desk-table td:first-child a,
.entry-number {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.desk-table td:first-child a { color: var(--ink); font-weight: 650; }
.desk-table td:first-child a:hover { color: var(--blue); text-decoration: underline; }
.desk-table td:nth-child(3) { white-space: nowrap; font-variant-numeric: tabular-nums; }
.desk-table-wrap .desk-table :is(th, td):last-child { text-align: right; }

.entry-number {
  margin-top: 2px;
  color: var(--label);
  font-size: 12px;
}

.entry-amount { color: var(--ink); font-variant-numeric: tabular-nums; font-weight: 700; white-space: nowrap; }
.entry-income { color: var(--green); }
.entry-source { display: none; }

.follow-up-list, .desk-actions {
  margin: 0;
  padding: 0;
  list-style: none;
}

.follow-up-list li, .desk-actions li { border-top: 1px solid #ebeff5; }

.follow-up-list a, .desk-actions a {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 16px;
  color: var(--ink);
  font-size: 14px;
  text-decoration: none;
}

.follow-up-list a:hover, .desk-actions a:hover { background: var(--pale); }
.follow-up-list strong { min-width: 28px; padding: 2px 7px; text-align: center; color: var(--label); }
.follow-up-list strong.has-items { border-radius: 5px; color: var(--amber); background: #fff2db; }

.desk-actions a { padding-block: 9px; }
.desk-action-loading { padding: 12px 16px; color: var(--label); }
.action-label { flex: 1; min-width: 0; }
.action-label strong, .action-label > span { display: block; }
.action-label > span { margin-top: 2px; color: var(--label); font-size: 12px; }
.action-verb { color: var(--blue); font-weight: 650; white-space: nowrap; }

.action-mark {
  display: grid;
  flex: 0 0 30px;
  height: 30px;
  place-items: center;
  border-radius: 6px;
  background: #eaf2ff;
  color: var(--blue);
  font-weight: 750;
}
.action-mark--cashflow { background: #f0edf9; color: #65479b; }
.action-mark--receivable { background: #e5f4ed; color: var(--green); }
.action-mark--equity { background: #fff1db; color: var(--amber); }

.desk-state { margin: 0; padding: 13px 16px; color: var(--label); }
.source-notes { margin-top: 16px; padding: 16px; }
.source-notes dl { display: grid; gap: 14px; margin: 14px 0 0; }
.source-notes dl div { display: grid; grid-template-columns: 130px minmax(0, 1fr); gap: 6px 12px; }
.source-notes dt { font-weight: 650; }
.source-notes dd { margin: 0; color: var(--label); }

.operations-desk :is(a, button, input):focus-visible {
  outline: 2px solid #3778ce;
  outline-offset: -2px;
}

@media (min-width: 1101px) and (min-height: 730px) {
  .operations-desk--home {
    box-sizing: border-box;
    display: flex;
    height: calc(100dvh - 74px);
    flex-direction: column;
    padding-bottom: 20px;
  }
  .desk-heading, .desk-metrics, .surface-heading { flex: none; }
  .desk-grid { flex: 1; min-height: 0; }
  .ledger, .desk-queue > section { display: flex; flex-direction: column; min-height: 0; }
  .desk-table-wrap { --ledger-fits-window: 1; flex: 1 1 0; }
  .desk-table-wrap .desk-table--full { height: 100%; }
  .desk-queue { min-height: 0; }
  .desk-queue:has(> section + section) { grid-template-rows: minmax(134px, 2fr) minmax(208px, 3fr); }
  .follow-up-list, .desk-actions {
    flex: 1 1 auto;
    display: grid;
    grid-auto-rows: minmax(38px, 1fr);
    overflow-y: auto;
  }
  .follow-up-list a, .desk-actions a { box-sizing: border-box; height: 100%; }
  .desk-actions { grid-auto-rows: minmax(48px, 1fr); }
}

@media (max-width: 1100px) {
  .desk-grid { grid-template-columns: minmax(0, 1fr); }
  .desk-queue { grid-row: 1; grid-template-columns: repeat(auto-fit, minmax(min(100%, 275px), 1fr)); align-items: start; }
}

@media (max-width: 750px) {
  .operations-desk { padding: 16px 14px 28px; }
  .desk-queue { grid-row: auto; }
  .desk-table-wrap { --ledger-fallback-size: 5; }
  .desk-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .desk-metric:nth-of-type(3) { border-left: 0; }
  .desk-metric:nth-of-type(n+3) { border-top: 1px solid var(--line); }
  .source-notes dl div { grid-template-columns: 1fr; }
}

@media (max-width: 540px) {
  .ledger-heading-actions { width: 100%; justify-content: space-between; }
  .ledger-search { width: auto; flex: 1; min-width: 0; }
  .ledger-links { gap: 5px; }
  .ledger-links button { padding-inline: 7px; font-size: 13px; }
  .desk-table-wrap .desk-table { min-width: 0; }
  .desk-table-wrap .desk-table :is(th, td) { padding: 8px; }
  .desk-table :is(th, td):nth-child(2) { display: none; }
  .desk-table th:nth-child(1) { width: 38%; }
  .desk-table th:nth-child(3) { width: 28%; }
  .desk-table th:nth-child(4) { width: 34%; }
  .desk-table td { font-size: 12px; }
  .desk-table .entry-amount { white-space: normal; overflow-wrap: anywhere; }
  .entry-source { display: block; margin-top: 2px; color: var(--label); }
}
</style>
