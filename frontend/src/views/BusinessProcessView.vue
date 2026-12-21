<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from "vue";
import {
  useRoute,
  useRouter,
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
} from "vue-router";
import { api, clearSession, session } from "../session";
import ProcessDialog from "../components/ProcessDialog.vue";
import ProcessHelp from "../components/ProcessHelp.vue";
import {
  processDefinitions,
  statusLabel,
  outstanding,
  activeReceivable,
  caseReconciled,
  financeComplete,
  validEquity,
  validEquityTerms,
  unresolvedRisk,
  processStepGate,
  hasProcessDraft,
  clearProcessDraft,
  processFinished,
  processTerminal,
} from "../processFlow";
import { money } from "../components/workbench";
const route = useRoute(),
  router = useRouter();
const kind = computed(() =>
  Object.hasOwn(processDefinitions, route.params.kind)
    ? route.params.kind
    : "payment",
);
const definition = computed(() => {
  const source=processDefinitions[kind.value];
  return {...source,steps:source.steps.map(s=>s.key==='approval'?{...s,title:'等待管理员批准',purpose:'企业管理员会在融资管理的“申请与进度”中核验材料并直接批准或拒绝申请；本页只跟踪结果，未通过不能继续。',role:'业务经办人跟踪；企业管理员在融资管理处理',materials:['本笔融资申请编号','合同、发票或回款依据','管理员处理意见'],done:'本笔申请已批准；拒绝或关闭不能继续'}:s)};
});
const finance = computed(() => ["cashflow", "receivable"].includes(kind.value));
const isAdmin = computed(() => session.user?.roles?.includes("企业管理员"));
const canOperate = computed(() =>
  session.user?.roles?.some((x) => ["企业管理员", "普通用户"].includes(x)),
);
const busy = ref(false),
  loading = ref(false),
  error = ref(""),
  notice = ref(""),
  loaded = ref(false),
  trace = ref({}),
  evaluation = ref(null),
  productTerms = ref(null),
  confirmAction = ref(false);
const data = reactive({
  payables: [],
  needs: [],
  apps: [],
  sources: [],
  methods: [],
  events: [],
  recommendation: {},
});
function dateOffset(days = 0) {
  const date = new Date();
  date.setDate(date.getDate() + days);
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}
const blankCustomReceivable = () => ({
  partnerName: "",
  amount: "",
  occurrenceDate: dateOffset(0),
  dueDate: dateOffset(30),
  currency: "CNY",
  remark: "",
});
const showCustomReceivable = ref(false);
const showNewCase = ref(false);
const showPaymentConfirmation = ref(false);
const showEquityConfirmation = ref(false);
const customReceivable = reactive(blankCustomReceivable());
const blank = () => ({
  sourceId: "",
  needId: "",
  applicationId: "",
  productId: "",
  orderId: "",
  eventId: "",
  investmentId: "",
  amount: "",
  methodId: "",
  operatorName: "",
  operatorPhone: "",
  operatorDepartment: "",
  funding: "own",
  fundingId: "",
  purpose: "",
  sourceReviewed: false,
  termsReviewed: false,
  reviewNote: "",
  disbursementNote: "",
  manual: false,
  termMonths: 12,
  repaymentSource: "经营现金流与应收回款",
  guaranteeType: "信用担保",
  maxAnnualCost: 0.08,
  expectedDate: dateOffset(30),
});
const record = reactive(blank()),
  resolution = reactive({ evidence: "", comment: "" });
const storageBase = computed(
  () =>
    `zhirong-process:${session.user?.enterpriseId || session.user?.enterpriseName}:${session.user?.userId || session.user?.id || session.user?.username}`,
);
const storageKey = computed(() => `${storageBase.value}:${kind.value}`);
const index = computed(() => {
  if (kind.value === "cashflow" && route.query.step === "payment") return definition.value.steps.length - 1;
  const step = kind.value === "equity" && route.query.step === "invest" ? "terms" : route.query.step;
  const i = definition.value.steps.findIndex((x) => x.key === step);
  return i < 0 ? 0 : i;
});
const current = computed(() => definition.value.steps[index.value]);
const payable = computed(() =>
  data.payables.find((x) => String(x.id) === String(record.sourceId)),
);
const need = computed(() =>
  data.needs.find((x) => String(x.id) === String(record.needId)),
);
const application = computed(
  () =>
    trace.value.application ||
    data.apps.find((x) => String(x.id) === String(record.applicationId)),
);
const order = computed(() => trace.value.order);
const blockedPayment = computed(() => (trace.value.risks || []).some(unresolvedRisk));
const exceedsPayableBalance = computed(() => order.value && payable.value &&
  order.value.status !== "SUCCESS" && Number(order.value.amount) > outstanding(payable.value));
const event = computed(() =>
  data.events.find((x) => String(x.id) === String(record.eventId)),
);
const fundingSource = computed(() =>
  data.sources.find((x) => String(x.id) === String(record.fundingId)),
);
const investmentRecord = computed(() =>
  (trace.value.investments || []).find(
    (x) => String(x.id) === String(record.investmentId),
  ),
);
const equityInvestor = ref(null);
const existingInvestment = computed(() => trace.value.investments?.[0]);
const equityAvailable = computed(() => Number(equityInvestor.value?.virtualFund ?? 0));
const equityMax = computed(() => Math.min(
  equityAvailable.value,
  Math.max(0, Number(event.value?.targetAmount ?? 0) - Number(event.value?.raisedAmount ?? 0)),
));
const investmentCash = computed(() =>
  (trace.value.cash || []).filter(
    (x) => String(x.investmentId) === String(record.investmentId),
  ),
);
const receivableApplicationBySourceId = computed(() => {
  const applications = new Map();
  data.apps.forEach((app) => {
    if (["REJECTED", "CLOSED"].includes(app.status)) return;
    const relatedNeed = data.needs.find(
      (item) => String(item.id) === String(app.needId),
    );
    if (
      relatedNeed?.sourceBusinessType === "RECEIVABLE" &&
      relatedNeed.sourceBusinessId
    )
      applications.set(String(relatedNeed.sourceBusinessId), app);
  });
  return applications;
});
const unavailableReceivableIds = computed(
  () => new Set(receivableApplicationBySourceId.value.keys()),
);
const unavailableReceivableCount = computed(
  () => unavailableReceivableIds.value.size,
);
const sourceOptions = computed(() =>
  data.payables.filter((x) => {
    if (!activeReceivable(x, kind.value === "payment" ? "PAYABLE" : "RECEIVABLE"))
      return false;
    return kind.value !== "receivable" || !unavailableReceivableIds.value.has(String(x.id));
  }),
);
const receivableSourceOptions = computed(() => {
  const options = sourceOptions.value;
  if (!need.value || !payable.value || options.includes(payable.value)) return options;
  return [payable.value, ...options];
});
const sourceCurrency = computed(() => payable.value?.currency || "");
const amount = (value, currency) =>
  `${currency || "币种待核实"} ${Number(value || 0).toLocaleString("zh-CN", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
const matchedApps = computed(() =>
  data.apps.filter((x) => String(x.needId) === String(record.needId)),
);
const resumableApps = computed(() =>
  matchedApps.value.filter(
    (x) => !["REJECTED", "DISBURSED", "CLOSED"].includes(x.status),
  ),
);
const historicalApps = computed(() =>
  matchedApps.value.filter((x) =>
    ["REJECTED", "DISBURSED", "CLOSED"].includes(x.status),
  ),
);
const matchedOrders = ref([]);
const hasRights = computed(() => canOperate.value);
const receiptCash = computed(() =>
  kind.value === "equity" ? investmentCash.value : trace.value.cash || [],
);
const gate = (key) =>
  processStepGate(kind.value, key, {
    record,
    loaded: loaded.value,
    payable: payable.value,
    order: order.value,
    need: need.value,
    evaluation: evaluation.value,
    application: application.value,
    event: event.value,
    investmentRecord: investmentRecord.value,
    investmentCash: investmentCash.value,
    trace: trace.value,
  });
const maxIndex = computed(() => {
  const i = definition.value.steps.findIndex((x) => !gate(x.key));
  // 放行“当前待办理环节”本身，不能只放行已经完成的步骤；否则当前待处理操作
  // 会因为尚未完成而无法进入对应页面。
  return i < 0 ? definition.value.steps.length - 1 : i;
});
const nextReady = computed(() => gate(current.value.key));
const canAct = computed(() => hasRights.value && !busy.value && !loading.value);
const finished = computed(() => loaded.value && processFinished(kind.value, record, trace.value));
const stepContent = ref(null);
const creatingPayment = computed(() => kind.value === "payment" && current.value.key === "source" && !order.value);
const canCreatePayment = computed(() => canAct.value && payable.value && sourceCurrency.value &&
  record.sourceReviewed && !record.orderId && Number(record.amount) > 0 &&
  Number(record.amount) <= outstanding(payable.value) && record.operatorName.trim() &&
  record.operatorPhone.trim() && record.operatorDepartment.trim() && record.purpose.trim() &&
  (record.funding !== "financing" || (sourceCurrency.value === "CNY" &&
    fundingSource.value && Number(record.amount) <= Number(fundingSource.value.availableAmount))),
);
const needsPaymentReview = computed(() => current.value.key === "admin" && order.value?.status === "PAYMENT_REVIEW");
const simulatingPayment = computed(() => current.value.key === "pay" &&
  ["CREATED", "SUBMITTED", "PAYING"].includes(order.value?.status));
const needsFinancingReview = computed(() => current.value.key === "approval" && application.value &&
  ["SUBMITTED", "SUPPLEMENT", "REVIEWING"].includes(application.value.status));
const creatingCashflowNeed = computed(() => kind.value === "cashflow" && current.value.key === "need" && !need.value);
const verifyingReceivable = computed(() => kind.value === "receivable" && current.value.key === "source" && !need.value);
const canCreateReceivableNeed = computed(() => canAct.value && record.sourceReviewed &&
  sourceOptions.value.some((item) => String(item.id) === String(record.sourceId)));
const eligiblePlans = computed(() => (evaluation.value?.matches || []).filter((plan) => plan.eligible));
const excludedPlans = computed(() => (evaluation.value?.matches || []).filter((plan) => !plan.eligible));
const selectedPlan = computed(() => eligiblePlans.value.find((plan) => String(plan.productId) === String(record.productId)));
const receivableEvaluationAction = computed(() => {
  if (kind.value !== "receivable" || current.value.key !== "evaluate" || application.value || eligiblePlans.value.length) return "";
  if (need.value?.status === "DRAFT") return isAdmin.value ? "提交需求并评估" : "提交需求待评估";
  if (isAdmin.value && ["SUBMITTED", "MATCHED", "NO_MATCH"].includes(need.value?.status))
    return evaluation.value?.matches?.length ? "重新评估" : "执行准入评估";
  return "";
});
const submittingApplication = computed(() => !application.value && current.value.key === "apply");
const canSubmitApplication = computed(() => canAct.value && need.value && confirmAction.value &&
  selectedPlan.value && (kind.value !== "receivable" || gate("source")));
const recordingDisbursement = computed(() => current.value.key === "disburse" && application.value?.status === "APPROVED");
const confirmingEquity = computed(() => kind.value === "equity" && current.value.key === "terms" && !investmentRecord.value);
const canConfirmEquity = computed(() => canAct.value && !!equityInvestor.value && !existingInvestment.value &&
  Number(record.amount) <= equityMax.value && validEquity(event.value) && validEquityTerms(record, event.value));
watch([busy, notice], ([working, message], _, onCleanup) => {
  if (working || !message) return;
  const timer = setTimeout(() => { notice.value = ""; }, 5000);
  onCleanup(() => clearTimeout(timer));
});
function incompleteReason() {
  if (!loaded.value) return "正在读取业务状态，请稍候再继续。";
  if (recordingDisbursement.value)
    return isAdmin.value ? "核对到账依据并填写说明后入账。" : "等待管理员核验到账。";
  if (confirmingEquity.value) {
    if (existingInvestment.value) return "本账号在该项目已有认购，可查看本笔记录。";
    if (!equityInvestor.value) return "当前账号没有模拟投资人资格，请使用已开通的账号。";
    if (!validEquity(event.value)) return "该项目当前未开放认购。";
    if (equityMax.value < Number(event.value.minInvestment)) return "当前可认购额度低于项目起投金额。";
    if (Number(record.amount) > equityMax.value) return `本次最多可认购 ${money(equityMax.value)}。`;
    return "填写金额并勾选条款核对后，可提交模拟认购。";
  }
  if (simulatingPayment.value) {
    if (blockedPayment.value) return "请先处理本单风险。";
    if (exceedsPayableBalance.value) return "订单金额超过未结余额。";
    return "提交后交管理员复核，暂不入账。";
  }
  if (kind.value === "receivable") {
    if (current.value.key === "evaluate") {
      if (eligiblePlans.value.length) return "请选择一项可申请方案。";
      if (receivableEvaluationAction.value) return "准入评估将检查额度、期限和成本。";
      return "等待管理员完成准入评估，可刷新状态查看结果。";
    }
    if (submittingApplication.value) return "请确认已核对申请资料。";
  }
  if (current.value.key === "source") {
    if (kind.value === "payment") {
      if (!payable.value) return "请先在“选择应付款”中选择一笔未结清单据。";
      if (!order.value && !(+record.amount > 0)) return "请输入付款金额。";
      if (!order.value && +record.amount > outstanding(payable.value))
        return "本次付款金额不能超过该应付款的未结余额。";
      if (!order.value && (!record.operatorName.trim() || !record.operatorPhone.trim() || !record.operatorDepartment.trim()))
        return "请补全付款经办人的姓名、联系电话和所属部门。";
      if (!record.sourceReviewed) return "请勾选付款核对项。";
      if (!order.value && !record.purpose.trim()) return "请输入付款用途。";
      if (!order.value && record.orderId) return "请先载入已选订单。";
      if (!order.value && record.funding === "financing" && (sourceCurrency.value !== "CNY" ||
        !fundingSource.value || +record.amount > Number(fundingSource.value.availableAmount)))
        return "请选择余额充足的人民币放款资金。";
      if (!order.value) return "保存后进入模拟付款。";
    }
    if (kind.value === "receivable" && !payable.value)
      return "请先选择一笔未结清应收款，再核对合同、发票和回款安排。";
    if (verifyingReceivable.value && record.sourceReviewed)
      return "将按本笔应收款的未结余额生成融资需求。";
    if (kind.value === "cashflow" && !record.needId && !record.sourceReviewed)
      return "请确认现金缺口依据；也可以选择一笔已有融资需求继续办理。";
    if (kind.value !== "equity" && !record.sourceReviewed)
      return "请勾选“已核对办理依据”，再进入下一步。";
  }
  return "尚未完成：" + current.value.done;
}
function nextStep() {
  if (!nextReady.value) {
    notice.value = incompleteReason();
    return;
  }
  if (index.value + 1 < definition.value.steps.length) changeStep(index.value + 1);
}
function finishFlow() {
  if (!nextReady.value) {
    notice.value = incompleteReason();
    return;
  }
  exportReceipt();
}
function save() {
  try {
    if (!hasProcessDraft(record) || (loaded.value && processTerminal(kind.value, record, trace.value))) {
      clearProcessDraft(storageBase.value, kind.value);
      return;
    }
    sessionStorage.setItem(storageKey.value, JSON.stringify(record));
    sessionStorage.setItem(storageKey.value + ":step", current.value.key);
    sessionStorage.setItem(
      storageBase.value + ":active",
      JSON.stringify({ kind: kind.value, step: current.value.key }),
    );
  } catch {
    notice.value = "浏览器无法保存临时办理位置；业务单据仍保存在系统中。";
  }
}
function restore() {
  Object.assign(record, blank());
  try {
    const saved = JSON.parse(
      sessionStorage.getItem(storageKey.value) || "null",
    );
    if (saved && typeof saved === "object")
      for (const key of Object.keys(blank()))
        if (["string", "number", "boolean"].includes(typeof saved[key]))
          record[key] = saved[key];
  } catch {}
  trace.value = {};
  evaluation.value = null;
  productTerms.value = null;
  confirmAction.value = false;
}
function changeStep(i) {
  if (i === index.value || busy.value || loading.value) return;
  if (i > maxIndex.value) {
    notice.value = "请先完成前面的办理条件";
    return;
  }
  const query = { ...route.query, step: definition.value.steps[i].key };
  if (kind.value === "receivable") delete query.sourceId;
  router.push({
    path: route.path,
    query,
  });
}
async function run(label, action) {
  if (!canAct.value) return false;
  busy.value = true;
  error.value = "";
  notice.value = label + "…";
  try {
    const pendingNotice = notice.value;
    await action();
    save();
    const refreshed = await load();
    if (notice.value === pendingNotice) notice.value = refreshed ? label + "完成" : "";
    return refreshed;
  } catch (e) {
    error.value = e.message;
    notice.value = "";
    return false;
  } finally {
    busy.value = false;
    confirmAction.value = false;
  }
}
async function refreshTrace(version = loadVersion) {
  const activeKind = kind.value;
  if (activeKind === "payment" && record.orderId) {
    const result = await api(`/api/flow/payment/${record.orderId}`);
    if (version !== loadVersion) return;
    const o = result.order;
    if (record.sourceId && String(record.sourceId) !== String(o.payableId))
      throw new Error("所选订单与应付款不匹配，请重新开始或选择正确订单");
    trace.value = result;
    record.sourceId = String(o.payableId || "");
    record.amount = o.amount;
    record.purpose = o.purpose;
    record.funding = o.fundingApplicationId ? "financing" : "own";
    record.fundingId = String(o.fundingApplicationId || "");
  } else if (
    ["cashflow", "receivable"].includes(activeKind) &&
    record.applicationId
  ) {
    const result = await api(`/api/flow/financing/${record.applicationId}`);
    if (version !== loadVersion) return;
    if (
      record.needId &&
      String(record.needId) !== String(result.application.needId)
    )
      throw new Error("申请与需求不匹配，请重新选择");
    const needId = String(result.application.needId);
    const selected = data.needs.find((n) => String(n.id) === needId);
    if (activeKind === "receivable") {
      if (selected?.sourceBusinessType !== "RECEIVABLE" ||
        (record.sourceId && String(selected.sourceBusinessId) !== String(record.sourceId)))
        throw new Error("所选申请与本笔应收债权不匹配");
      record.sourceId = String(selected.sourceBusinessId);
      record.sourceReviewed = true;
    }
    record.needId = needId;
    trace.value = result;
  } else if (activeKind === "equity" && record.eventId) {
    const result = await api(`/api/flow/equity/${record.eventId}`);
    if (version !== loadVersion) return;
    trace.value = result;
  } else trace.value = {};
}
let loadVersion = 0;
async function load() {
  const version = ++loadVersion;
  loading.value = true;
  error.value = "";
  try {
    if (kind.value === "payment") {
      const [payables, sources, methods, orders] = await Promise.all([
        api("/api/finance/receivable-payable"),
        api("/api/payment/funding-sources"),
        api("/api/payment/methods"),
        api("/api/payment/orders"),
      ]);
      if (version !== loadVersion) return;
      Object.assign(data, { payables, sources, methods });
      matchedOrders.value = orders;
    } else if (finance.value) {
      const [needs, apps, recommendation, payables] = await Promise.all([
        api("/api/financing/needs"),
        api("/api/financing/applications"),
        api("/api/financing/cashflow-recommendation"),
        api("/api/finance/receivable-payable"),
      ]);
      if (version !== loadVersion) return;
      Object.assign(data, { needs, apps, recommendation, payables });
    } else {
      const [events, participants] = await Promise.all([
        api("/api/financing/equity/events"),
        api("/api/financing/participants"),
      ]);
      if (version !== loadVersion) return;
      data.events = events;
      equityInvestor.value = participants.find((participant) =>
        participant.identityType === "INVESTOR" && participant.username === session.user?.username,
      ) || null;
    }
    await refreshTrace(version);
    if (version !== loadVersion) return;
    const result = finance.value && record.needId
      ? await api(`/api/financing/needs/${record.needId}/evaluation`)
      : null;
    if (version !== loadVersion) return false;
    evaluation.value = result;
    loaded.value = true;
    if (kind.value === "receivable" && route.query.step === "intake") {
      const resumeIndex = application.value || selectedPlan.value
        ? maxIndex.value
        : Math.min(maxIndex.value, 1);
      await router.replace({
        path: route.path,
        query: { ...route.query, step: definition.value.steps[resumeIndex].key },
      });
    }
    save();
    if (index.value > maxIndex.value)
      await router.replace({
        path: route.path,
        query: {
          ...route.query,
          step: definition.value.steps[maxIndex.value].key,
        },
      });
    return true;
  } catch (e) {
    if (version !== loadVersion) return false;
    error.value = e.message;
    loaded.value = false;
    trace.value = {};
    return false;
  } finally {
    if (version === loadVersion) loading.value = false;
  }
}
async function initialize() {
  loaded.value = false;
  restore();
  if (route.query.orderId && kind.value === "payment") {
    if (String(record.orderId) !== String(route.query.orderId))
      Object.assign(record, blank());
    record.orderId = String(route.query.orderId);
  }
  if (route.query.fundingApplicationId && kind.value === "payment") {
    if (record.orderId && String(record.fundingId) !== String(route.query.fundingApplicationId))
      Object.assign(record, blank());
    record.funding = "financing";
    record.fundingId = String(route.query.fundingApplicationId);
  }
  if (route.query.applicationId && finance.value) {
    if (String(record.applicationId) !== String(route.query.applicationId))
      Object.assign(record, blank());
    record.applicationId = String(route.query.applicationId);
    if (kind.value === "cashflow") record.sourceReviewed = true;
  }
  if (route.query.sourceId && kind.value === "receivable" && !route.query.applicationId) {
    if (String(record.sourceId) !== String(route.query.sourceId)) Object.assign(record, blank());
    record.sourceId = String(route.query.sourceId);
  }
  if (kind.value === "equity" && route.query.eventId) {
    if (String(record.eventId) !== String(route.query.eventId)) Object.assign(record, blank());
    record.eventId = String(route.query.eventId);
    if (route.query.investmentId) record.investmentId = String(route.query.investmentId);
  }
  if (!await load()) return;
  if (
    kind.value === "receivable" &&
    record.sourceId &&
    unavailableReceivableIds.value.has(String(record.sourceId)) &&
    !record.applicationId
  ) {
    const occupiedApplication = receivableApplicationBySourceId.value.get(
      String(record.sourceId),
    );
    notice.value = `所选应收款已关联申请 ${occupiedApplication?.applicationNo || ""}，请选择其他应收款或查看原申请。`;
  }
}
function canLeave() {
  if (busy.value) {
    notice.value = "当前操作正在处理，请等待结果后再离开，避免重复办理";
    return false;
  }
  return true;
}
onBeforeRouteLeave(canLeave);
onBeforeRouteUpdate((to, from) =>
  to.params.kind !== from.params.kind ? canLeave() : true,
);
onMounted(initialize);
watch(kind, initialize);
watch(
  () => current.value.key,
  async () => {
    confirmAction.value = false;
    error.value = "";
    notice.value = "";
    if (loaded.value) save();
    await nextTick();
    const currentButton = document.querySelector('.process-rail [aria-current="step"]')
    if (currentButton) {
      const strip = currentButton.closest('ol')
      if (strip && strip.scrollWidth > strip.clientWidth) {
        strip.scrollLeft += currentButton.getBoundingClientRect().left - strip.getBoundingClientRect().left
      }
    }
    stepContent.value?.scrollIntoView({ block: "start" });
    stepContent.value?.focus({ preventScroll: true });
  },
);
watch(record, save, { deep: true });
function sourceChanged() {
  record.sourceReviewed = false;
  record.termsReviewed = false;
  record.amount = outstanding(payable.value);
  record.purpose = payable.value
    ? kind.value === "receivable"
      ? "应收账款融资：" + payable.value.businessNo
      : "结算应付款 " + payable.value.businessNo
    : "";
  save();
}
function closeCustomReceivable() {
  showCustomReceivable.value = false;
  error.value = "";
  Object.assign(customReceivable, blankCustomReceivable());
}
async function createCustomReceivable() {
  await run("新增自定义应收款", async () => {
    if (!customReceivable.partnerName.trim())
      throw new Error("请输入客户名称");
    if (!(Number(customReceivable.amount) > 0))
      throw new Error("应收金额必须大于零");
    if (!customReceivable.occurrenceDate || !customReceivable.dueDate)
      throw new Error("请填写业务发生日期和预计到期日");
    if (customReceivable.dueDate < customReceivable.occurrenceDate)
      throw new Error("预计到期日不能早于业务发生日期");
    const result = await api("/api/finance/receivable-payable/receivables", {
      method: "POST",
      body: JSON.stringify({
        partnerName: customReceivable.partnerName.trim(),
        amount: Number(customReceivable.amount),
        occurrenceDate: customReceivable.occurrenceDate,
        dueDate: customReceivable.dueDate,
        currency: customReceivable.currency,
        remark: customReceivable.remark.trim(),
      }),
    });
    Object.assign(record, blank());
    record.sourceId = String(result.id);
    showCustomReceivable.value = false;
    Object.assign(customReceivable, blankCustomReceivable());
    notice.value = `已新增应收款 ${result.businessNo}，已写入财务应收台账并自动选中；请继续核对债权资料。`;
  });
}
function selectNeed() {
  record.applicationId = "";
  record.productId = "";
  trace.value = {};
  evaluation.value = null;
  productTerms.value = null;
  load();
}
async function adoptOrder() {
  await run("载入已有订单", async () => {
    await refreshTrace();
  });
}
async function createOrder() {
  const saved = await run("保存付款草稿", async () => {
    if (!payable.value || !record.sourceReviewed)
      throw new Error("请先选择应付款并确认已核对付款依据");
    if (!(+record.amount > 0) || +record.amount > outstanding(payable.value))
      throw new Error("本次付款金额必须大于零且不超过应付款未结余额");
    if (!record.operatorName.trim() || !record.operatorPhone.trim() || !record.operatorDepartment.trim())
      throw new Error("请补全经办人姓名、联系电话和所属部门");
    if (record.funding === "financing" &&
        (sourceCurrency.value !== "CNY" || !fundingSource.value || +record.amount > Number(fundingSource.value.availableAmount)))
      throw new Error("请选择余额充足的人民币放款资金");
    const result = await api("/api/payment/orders", {
      method: "POST",
      body: JSON.stringify({
        payeePartnerId: Number(payable.value.partnerId),
        payableId: Number(record.sourceId),
        amount: +record.amount,
        currency: sourceCurrency.value,
        paymentMethodId: record.methodId ? +record.methodId : null,
        fundingApplicationId: record.funding === "financing" ? Number(record.fundingId) : null,
        purpose: record.purpose,
      }),
    });
    record.orderId = String(result.id);
    await router.replace({
      path: route.path,
      query: { ...route.query, orderId: record.orderId },
    });
  });
  if (saved && current.value.key === "source" && nextReady.value) nextStep();
}
async function submitSimulatedPayment() {
  showPaymentConfirmation.value = false;
  const submitted = await run("提交模拟付款", async () => {
    try {
      if (order.value.status === "CREATED")
        await api(`/api/payment/orders/${record.orderId}/submit`, { method: "POST" });
      const currentCheckout = await api(`/api/payment/orders/${record.orderId}/checkout`, { method: "POST" });
      await api(`/api/payment/checkouts/${currentCheckout.id}/confirm`, { method: "POST" });
    } catch (e) {
      await load();
      throw e;
    }
  });
  if (submitted && current.value.key === "pay" && nextReady.value) nextStep();
}
async function createNeed() {
  if (kind.value === "receivable" && !canCreateReceivableNeed.value) return;
  const saved = await run("保存关联融资需求", async () => {
    let result;
    if (kind.value === "receivable")
      result = await api(
        `/api/financing/needs/from-receivable/${record.sourceId}`,
        { method: "POST" },
      );
    else if (!record.manual)
      result = await api("/api/financing/needs/from-cashflow", {
        method: "POST",
      });
    else {
      if (!(
        +record.amount > 0 &&
        +record.termMonths >= 1 &&
        Number.isInteger(+record.termMonths)
      ))
        throw new Error("请输入正数金额与整数融资月数");
      result = await api("/api/financing/needs", {
        method: "POST",
        body: JSON.stringify({
          amount: +record.amount,
          termMonths: +record.termMonths,
          purpose: record.purpose,
          repaymentSource: record.repaymentSource,
          guaranteeType: record.guaranteeType,
          maxAnnualCost: +record.maxAnnualCost,
          urgencyLevel: "NORMAL",
          expectedDate: record.expectedDate,
        }),
      });
    }
    if (result.terminal || result.inProgress) {
      record.needId = "";
      record.applicationId = "";
      record.productId = "";
      evaluation.value = null;
      productTerms.value = null;
      record.sourceReviewed = false;
      notice.value = `${result.message} 请查看原申请或主动选择其他应收款。`;
      return;
    }
    record.needId = String(result.id);
    record.applicationId = "";
    record.productId = "";
  });
  if (saved && ["source", "need"].includes(current.value.key) && nextReady.value) nextStep();
}
async function evaluateReceivable() {
  if (!receivableEvaluationAction.value) return;
  if (need.value.status === "DRAFT") {
    const submitted = await run("提交融资需求", () =>
      api(`/api/financing/needs/${record.needId}/submit`, { method: "POST" }),
    );
    if (!submitted || !isAdmin.value) return;
  }
  await run("执行准入评估", () =>
    api(`/api/financing/needs/${record.needId}/evaluate`, { method: "POST" }),
  );
}
function needAction(action) {
  run(action === "evaluate" ? "执行准入评估" : "提交需求", () =>
    api(`/api/financing/needs/${record.needId}/${action}`, { method: "POST" }),
  );
}
async function chooseProduct() {
  productTerms.value = null;
  confirmAction.value = false;
  if (!record.productId) return;
  try {
    productTerms.value = await api(
      `/api/financing/products/${record.productId}/explain`,
    );
  } catch (e) {
    error.value = e.message;
  }
}
watch(
  () => kind.value === "receivable" && current.value.key === "apply" && selectedPlan.value?.productId,
  async (productId, _, onCleanup) => {
    productTerms.value = null;
    if (!productId) return;
    let currentRequest = true;
    onCleanup(() => { currentRequest = false; });
    try {
      const terms = await api(`/api/financing/products/${productId}/explain`);
      if (currentRequest) productTerms.value = terms;
    } catch (e) {
      if (currentRequest) error.value = e.message;
    }
  },
);
async function apply() {
  if (!canSubmitApplication.value) return;
  const submitted = await run("提交融资申请", async () => {
    const result = await api("/api/financing/applications", {
      method: "POST",
      body: JSON.stringify({
        needId: +record.needId,
        productId: +record.productId,
      }),
    });
    record.applicationId = String(result.id);
    await router.replace({
      path: route.path,
      query: { ...route.query, applicationId: record.applicationId },
    });
    notice.value =
      "申请已提交，当前状态为“已提交”。请等待管理员在融资管理的申请与进度中直接批准或拒绝。";
  });
  if (submitted && current.value.key === "apply" && nextReady.value) nextStep();
}
async function confirmDisbursement() {
  const note = record.disbursementNote.trim();
  if (!isAdmin.value || !confirmAction.value || !note) return;
  const posted = await run("确认放款入账", () =>
    api(`/api/financing/applications/${record.applicationId}/advance?action=disburse&comment=${encodeURIComponent(note)}`,
      { method: "POST" }),
  );
  if (posted && current.value.key === "disburse" && nextReady.value) nextStep();
}
async function invest() {
  if (!canConfirmEquity.value || record.investmentId) return;
  showEquityConfirmation.value = false;
  const subscribed = await run("确认模拟认购", async () => {
    const result = await api(
      `/api/financing/equity/events/${record.eventId}/invest`,
      { method: "POST", body: JSON.stringify({ amount: +record.amount }) },
    );
    record.investmentId = String(result.investmentId);
    await router.replace({
      path: route.path,
      query: { ...route.query, eventId: record.eventId, investmentId: record.investmentId },
    });
  });
  if (subscribed && current.value.key === "terms" && finished.value) nextStep();
}
function switchEquityAccount() {
  save();
  const equityEvent = event.value?.id;
  clearSession();
  router.push({ path: "/login", query: { equityEvent: equityEvent || "" } });
}
function viewExistingInvestment() {
  record.investmentId = String(existingInvestment.value.id);
  if (nextReady.value) nextStep();
}
function resolveDifference(item) {
  run("记录差异核验结果", () =>
    api(`/api/flow/payment/${record.orderId}/differences/${item.id}/resolve`, {
      method: "POST",
      body: JSON.stringify(resolution),
    }),
  );
}
function resolveRisk(item, action) {
  run("记录风险处置", () =>
    api(`/api/payment/risks/${item.id}/handle?action=${action}`, {
      method: "POST",
    }),
  );
}
function newCase() {
  loaded.value = false;
  showNewCase.value = false;
  Object.assign(record, blank());
  save();
  trace.value = {};
  evaluation.value = null;
  productTerms.value = null;
  matchedOrders.value = [];
  error.value = "";
  notice.value =
    "已清除本浏览器中的临时办理位置。请选择新的原始业务开始办理；历史单据保留在对应模块中。";
  router.replace({
    path: route.path,
    query: {
      step: definition.value.steps[0].key,
      case: Date.now(),
    },
  });
  load();
}
function openModule(path, query = {}) {
  save();
  router.push({ path, query });
}
function openLedger(businessNo = payable.value?.businessNo) {
  if (!businessNo) return;
  openModule("/finance", {
    tab: "data",
    [businessNo === payable.value?.businessNo || businessNo === need.value?.sourceBusinessNo ? "businessNo" : "transaction"]: businessNo,
  });
}
function openApplicationPage() {
  if (!application.value) return;
  openModule("/financing", {
    tab: "applications",
    applicationNo: application.value.applicationNo,
    returnKind: kind.value,
    returnApplicationId: String(application.value.id),
    returnStep: current.value.key,
  });
}
function openNeedPage() {
  if (!need.value) return;
  openModule("/financing", { tab: "needs", needNo: need.value.needNo });
}
function openPaymentPage() {
  if (!order.value) return;
  openModule("/payment", {
    tab: "orders",
    orderNo: order.value.orderNo,
    returnOrderId: String(order.value.id),
    returnStep: current.value.key,
  });
}
function openFundingPayment() {
  if (!application.value) return;
  save();
  router.push({
    path: "/business-process/payment",
    query: {
      step: "source",
      fundingApplicationId: application.value.id,
    },
  });
}
function traceHint(item) {
  const routes = [
    "财务管理 ＞ 收支与往来：本财务流水",
    "财务管理 ＞ 报表与预测：现金流、统计和风险扫描",
  ];
  if (finance.value)
    routes.unshift("融资管理 ＞ 申请与进度：关联融资申请与放款记录");
  if (kind.value === "cashflow" || trace.value.fundedPayments?.length)
    routes.push(
      "支付风控 ＞ 支付订单：可使用本笔放款安排付款",
      "支付风控 ＞ 自动对账与支付风控：付款后生成对账和风控记录",
    );
  if (item?.transactionNo)
    routes.push(
      "提示：点击下方按钮可跳转到对应模块，并使用单号 " +
        item.transactionNo +
        " 定位。",
    );
  return routes.join("\n");
}
function exportReceipt() {
  const lines = [
    "智融财脑｜业务办理回执",
    `导出时间：${new Date().toLocaleString("zh-CN")}`,
    `办理类型：${definition.value.title}`,
    `办理完成：${gate(definition.value.steps.at(-1).key) ? "是" : "否（仍有待核验环节）"}`,
    "",
    "【原始业务】",
    `业务单号：${payable.value?.businessNo || need.value?.needNo || event.value?.eventNo || "—"}`,
    application.value
      ? `融资申请：${application.value.applicationNo} · ${statusLabel(application.value.status)}`
      : "",
    order.value
      ? `支付订单：${order.value.orderNo} · ${statusLabel(order.value.status)}`
      : "",
    kind.value === "payment"
      ? `经办信息：${record.operatorName || "—"} · ${record.operatorDepartment || "—"} · ${record.operatorPhone || "—"}`
      : "",
    ...receiptCash.value.map(
      (c) =>
        `财务流水：${c.transactionNo} · ${money(c.amount)} · ${c.sourceReference || "系统关联记录"}`,
    ),
    "",
    "【跨模块流向】",
    ...traceHint().split("\n"),
    ...(trace.value.fundedPayments || []).flatMap((p) => [
      `支付订单：${p.orderNo} · ${statusLabel(p.status)} · ${money(p.amount)}`,
      p.paymentTransactionNo ? `支付交易：${p.paymentTransactionNo}` : "",
      p.cashTransactionNo ? `财务支出流水：${p.cashTransactionNo}` : "",
      `对账待处理：${p.openDifferenceCount || 0} 项；风险待处理：${p.openRiskCount || 0} 项`,
    ]),
    "",
    "【办理时间线】",
    ...(trace.value.progress || []).map(
      (p) =>
        `${p.operatedAt} · ${statusLabel(p.toStatus)} · ${p.commentText || "—"}`,
    ),
    "",
    "说明：本回执用于记录平台内流程和数据关联，外部银行回单、合同、机构审批材料仍应按制度另行留存。",
  ].filter(Boolean);
  const url = URL.createObjectURL(
    new Blob([lines.join("\r\n")], { type: "text/plain;charset=utf-8" }),
  );
  const a = document.createElement("a");
  a.href = url;
  a.download = `${definition.value.title}_${record.orderId || record.applicationId || record.investmentId || "办理回执"}.txt`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  notice.value = "已导出可阅读的办理回执（TXT），其中包含跨模块单号和处理状态";
}
</script>

<template>
  <section class="process-page">
    <div class="process-heading process-toolbar">
      <div>
        <h1>{{ definition.title }}</h1>
      </div>
      <div class="process-actions">
        <button type="button" class="secondary" :disabled="loading || busy" @click="load">
          {{ loading ? "核对中…" : "刷新办理状态" }}
        </button>
        <button type="button" class="secondary" :disabled="busy || loading" @click="showNewCase = true">
          办理另一笔
        </button>
        <button
          type="button"
          class="secondary"
          :disabled="busy"
          @click="router.push({ path: '/', query: { resume: kind } })"
        >
          返回工作台
        </button>
      </div>
    </div>
    <p v-if="error && !showCustomReceivable" class="form-error" role="alert">
      {{ error }}
      <button class="text-button" :disabled="busy || loading" @click="load">
        重新核对
      </button>
    </p>
    <p
      v-if="notice || busy"
      class="interaction-toast process-toast"
      role="status"
      aria-live="polite"
    >
      {{ busy ? "正在办理，请勿重复提交。 " : "" }}{{ notice }}
    </p>
    <p v-if="!hasRights" class="form-error">
      当前角色可查看办理说明；业务操作需要普通用户或企业管理员角色。
    </p>
    <div class="process-layout">
      <aside class="process-rail" aria-label="办理步骤">
        <ol>
          <li v-for="(s, i) in definition.steps" :key="s.key">
            <button
              :class="{ current: i === index, done: loaded && gate(s.key) }"
              :aria-current="i === index ? 'step' : undefined"
              :disabled="!loaded || busy || loading || i > maxIndex"
              @click="changeStep(i)"
            >
              <span>{{ loaded && gate(s.key) ? "✓" : i + 1 }}</span
              ><b>{{ s.title }}</b
              ><small v-if="i === index">{{ i < maxIndex ? "回看" : "当前办理" }}</small>
            </button>
          </li>
        </ol>
      </aside>
      <div class="process-content">
        <div ref="stepContent" tabindex="-1" class="process-step-heading">
          <h2>{{ current.title }}</h2>
          <span>第 {{ index + 1 }} / {{ definition.steps.length }} 步</span>
            <progress aria-label="当前办理步骤" :value="index + 1" :max="definition.steps.length" />
        </div>
        <div v-if="loaded" class="process-footer">
          <button v-if="index > 0" class="secondary" :disabled="busy || loading" @click="changeStep(index - 1)">上一步</button>
          <span v-if="finished" class="process-complete" role="status">本笔业务已完成</span>
          <span v-if="!finished && (!nextReady || confirmingEquity) && !needsPaymentReview && !needsFinancingReview" class="process-pending">{{ incompleteReason() }}</span>
          <button v-if="creatingPayment" class="primary" :disabled="!canCreatePayment" @click="createOrder">保存付款草稿并继续</button>
          <button v-else-if="simulatingPayment" class="primary" :disabled="!canAct || blockedPayment || exceedsPayableBalance" @click="showPaymentConfirmation = true">确认模拟付款</button>
          <button v-else-if="needsPaymentReview" class="primary" :disabled="busy || loading" @click="openPaymentPage">
            {{ isAdmin ? "前往复核入账" : "查看待复核订单" }}
          </button>
          <button v-else-if="needsFinancingReview" class="primary" :disabled="busy || loading" @click="openApplicationPage">
            {{ isAdmin ? "前往审批申请" : "查看审批进度" }}
          </button>
          <button v-else-if="creatingCashflowNeed" type="submit" form="cashflow-need-form" class="primary" :disabled="!canAct || (!record.manual && !data.recommendation.hasFundingGap)">保存融资需求并继续</button>
          <button v-else-if="verifyingReceivable" class="primary" :disabled="!canCreateReceivableNeed" @click="createNeed">生成融资需求并继续</button>
          <button v-else-if="receivableEvaluationAction" class="primary" :disabled="!canAct" @click="evaluateReceivable">{{ receivableEvaluationAction }}</button>
          <button v-else-if="submittingApplication" class="primary" :disabled="!canSubmitApplication" @click="apply">提交融资申请并继续</button>
          <button v-else-if="recordingDisbursement" class="primary" :disabled="!isAdmin || !canAct || !confirmAction || !record.disbursementNote.trim()" @click="confirmDisbursement">确认放款入账并查看回执</button>
          <button v-else-if="confirmingEquity && existingInvestment" class="primary" :disabled="busy || loading" @click="viewExistingInvestment">查看已有认购</button>
          <button v-else-if="confirmingEquity && !equityInvestor" class="primary" :disabled="busy || loading" @click="switchEquityAccount">切换账号</button>
          <button v-else-if="confirmingEquity" class="primary" :disabled="!canConfirmEquity" @click="showEquityConfirmation = true">确认模拟认购</button>
          <button v-else-if="index < definition.steps.length - 1" class="primary" :disabled="!nextReady || busy || loading" @click="nextStep">
            {{ kind === "receivable" && current.key === "evaluate" ? "核对申请信息" : "下一步：" + definition.steps[index + 1].title }}
          </button>
          <button v-else class="primary" :disabled="!nextReady || busy || loading" @click="finishFlow">导出办理回执</button>
        </div>
        <div v-if="!loaded" class="panel">
          {{
            loading
              ? "正在读取本企业业务状态…"
              : "未能读取完整状态，请先重试。未核对前不会开放下一步。"
          }}
        </div>
        <template v-else>
          <article
            v-if="kind === 'receivable' && current.key === 'source'"
            class="panel process-form"
          >
            <div class="process-substage-head">
              <div>
                <h3>应收款资料</h3>
                <p v-if="!need">可选应收款 {{ sourceOptions.length }} 笔</p>
              </div>
              <button
                type="button"
                class="secondary"
                v-if="!record.needId && !record.applicationId"
                :disabled="!canAct"
                @click="error = ''; showCustomReceivable = true"
              >
                新增客户应收款
              </button>
            </div>
            <label
              >选择应收款<select
                v-model="record.sourceId"
                :disabled="!!record.needId || !!record.applicationId || loading || busy"
                @change="sourceChanged"
              >
                <option value="">请选择未结清应收款</option>
                <option
                  v-for="r in receivableSourceOptions"
                  :key="r.id"
                  :value="String(r.id)"
                >
                  {{ r.businessNo }} · {{ r.partnerName }} · 未结
                  {{ amount(outstanding(r), r.currency) }}
                </option>
              </select></label
            >
            <div v-if="unavailableReceivableCount && !need" class="form-hint">
              已关联融资的应收款 {{ unavailableReceivableCount }} 笔
              <button class="text-button trace-jump" @click="openModule('/financing', { tab: 'applications' })">查看融资申请与进度</button>
            </div>
            <div class="process-facts payment-facts">
              <span
                >往来方 <b>{{ payable?.partnerName || "—" }}</b></span
              >
              <span
                >到期日 <b>{{ payable?.dueDate || "—" }}</b></span
              >
              <span
                >未结余额
                <b>{{
                  payable ? amount(outstanding(payable), payable.currency) : "—"
                }}</b></span
              >
              <span
                >原始单据 <b>{{ payable?.businessNo || "—" }}</b></span
              >
            </div>
            <label class="process-check">
              <input type="checkbox" v-model="record.sourceReviewed" :disabled="!payable || !!need || loading || busy" />
              我已核对合同、发票、履约证明、应收余额及回款安排
            </label>
          </article>

          <article
            v-if="current.key === 'source' && kind !== 'receivable'"
            class="panel process-form"
          >
            <template v-if="kind === 'payment'">
              <label
                >选择应付款<select
                  v-model="record.sourceId"
                  :disabled="!!record.orderId || !!record.needId"
                  @change="sourceChanged"
                >
                  <option value="">请选择未结清单据</option>
                  <option
                    v-for="r in sourceOptions"
                    :key="r.id"
                    :value="String(r.id)"
                  >
                    {{ r.businessNo }} · {{ r.partnerName }} · 未结
                    {{ amount(outstanding(r), r.currency) }}
                  </option>
                  <option
                    v-if="
                      payable && !sourceOptions.some((x) => x.id === payable.id)
                    "
                    :value="String(payable.id)"
                  >
                    {{ payable.businessNo }} · {{ statusLabel(payable.status) }}
                  </option>
                </select></label
              >
              <div class="process-facts payment-facts">
                <span
                  >往来方 <b>{{ payable?.partnerName || "—" }}</b></span
                ><span
                  >到期日 <b>{{ payable?.dueDate || "—" }}</b></span
                ><span
                  >未结余额
                  <b>{{
                    payable ? amount(outstanding(payable), payable.currency) : "—"
                  }}</b></span
                >
              </div>
              <template v-if="!order">
                <div class="process-form-grid">
                  <label>本次付款金额{{ sourceCurrency ? '（' + sourceCurrency + '）' : '' }}
                    <input v-model="record.amount" type="number" min="0.01" step="0.01" :max="outstanding(payable)" :disabled="!payable || !!record.orderId" />
                  </label>
                  <label>付款用途<input v-model="record.purpose" maxlength="200" :disabled="!payable" required /></label>
                  <label>经办人姓名<input v-model="record.operatorName" maxlength="50" placeholder="请输入姓名" required /></label>
                  <label>联系电话<input v-model="record.operatorPhone" maxlength="30" placeholder="请输入联系电话" required /></label>
                  <label>所属部门<input v-model="record.operatorDepartment" maxlength="80" placeholder="例如：财务部" required /></label>
                  <label>支付方式<select v-model="record.methodId"><option value="">由系统按币种与限额选择</option><option v-for="m in data.methods" :key="m.id" :value="String(m.id)">{{ m.methodName }} · {{ m.channelName }}</option></select></label>
                  <label>资金方式
                    <select v-model="record.funding" @change="record.fundingId = ''; confirmAction = false">
                      <option value="own">自有资金</option>
                      <option value="financing" :disabled="sourceCurrency !== 'CNY'">已到账融资款</option>
                    </select>
                  </label>
                  <label v-if="record.funding === 'financing'">关联放款
                    <select v-model="record.fundingId" @change="confirmAction = false">
                      <option value="">选择已到账放款</option>
                      <option v-for="fund in data.sources" :key="fund.id" :value="String(fund.id)">
                        {{ fund.applicationNo }} · 可用 {{ money(fund.availableAmount) }}
                      </option>
                    </select>
                  </label>
                </div>
                <details v-if="payable && matchedOrders.some(x => x.payableNo === payable.businessNo && !['CLOSED', 'FAILED', 'SUCCESS'].includes(x.status))">
                  <summary>载入已有订单</summary>
                  <label>同一应付款的未完成订单<select v-model="record.orderId"><option value="">请选择</option><option v-for="o in matchedOrders.filter((x) => x.payableNo === payable?.businessNo && !['CLOSED', 'FAILED', 'SUCCESS'].includes(x.status))" :key="o.id" :value="String(o.id)">{{ o.orderNo }} · {{ statusLabel(o.status) }} · {{ o.amount }}</option></select></label>
                  <button class="secondary" :disabled="!record.orderId || !canAct" @click="adoptOrder">载入已有订单</button>
                </details>
              </template>
              <p v-else-if="order"><b>{{ order.orderNo }}</b> · {{ statusLabel(order.status) }} · {{ amount(order.amount, order.currency) }}</p>
              <label v-if="!order || !record.sourceReviewed" class="process-check">
                <input type="checkbox" v-model="record.sourceReviewed" :disabled="!payable" />已核对付款依据、收款方和金额
              </label>
            </template>
            <template v-else-if="kind === 'cashflow'"
              ><h3>融资依据核对</h3>
              <p>{{ data.recommendation.message }}</p>
              <div class="process-facts">
                <span
                  >建议新增融资
                  <b>{{
                    money(data.recommendation.recommendedAmount)
                  }}</b></span
                ><span
                  >保守余额
                  <b>{{
                    money(data.recommendation.lowestProjectedBalance)
                  }}</b></span
                ><span
                  >在途融资
                  <b>{{ money(data.recommendation.inProcessAmount) }}</b></span
                >
              </div>
              <p>
                预测结果包含的演示、手工和导入数据需逐项核验；没有预测缺口时，不会强制生成缺口融资。
              </p></template
            >
            <template v-else
              ><h3>选择融资轮次</h3>
              <label
                >股权融资项目<select
                  v-model="record.eventId"
                  :disabled="!!record.investmentId"
                  @change="
                    trace = {};
                    record.amount = '';
                    record.termsReviewed = false;
                    record.investmentId = '';
                    load();
                  "
                >
                  <option value="">请选择</option>
                  <option
                    v-for="e in data.events"
                    :key="e.id"
                    :value="String(e.id)"
                  >
                    {{ e.eventName }} · {{ e.eventNo }} ·
                    {{ validEquity(e) ? "可认购" : "仅核对已有认购" }}
                  </option>
                </select></label
              >
              <p v-if="!equityInvestor" class="form-hint">
                当前账号可查看项目。模拟认购需使用已开通资格的账号。
                <button type="button" class="secondary" :disabled="busy || loading" @click="switchEquityAccount">切换账号</button>
              </p>
              <div v-if="event" class="process-facts">
                <span
                  >募集用途 <b>{{ event.useOfFunds }}</b></span
                ><span
                  >剩余募集
                  <b>{{
                    money(
                      Number(event.targetAmount) - Number(event.raisedAmount),
                    )
                  }}</b></span
                ><span
                  >起投金额 <b>{{ money(event.minInvestment) }}</b></span
                ><span
                  >截止日 <b>{{ event.endDate }}</b></span
                >
              </div>
              <label v-if="trace.investments?.length"
                >查看本账号已有认购<select v-model="record.investmentId">
                  <option value="">请选择已有认购</option>
                  <option
                    v-for="i in trace.investments"
                    :key="i.id"
                    :value="String(i.id)"
                  >
                    认购 #{{ i.id }} · {{ money(i.amount) }} ·
                    {{ statusLabel(i.status) }}
                  </option>
                </select></label
              >
              <p
                v-if="event && !validEquity(event) && !investmentRecord"
                class="form-error"
              >
                本项目当前不接受新认购。若本账号已有认购，请选择原记录核对回执；不能继续提交新的认购。
              </p></template
            >
            <label v-if="kind === 'cashflow'" class="process-check"
              ><input
                type="checkbox"
                v-model="record.sourceReviewed"
              />我已按业务原始资料核对本次办理依据（个人声明，不等于系统认证）</label
            >
          </article>

          <template v-if="kind === 'payment'">
            <article v-if="current.key === 'pay'" class="panel process-form">
              <h3>{{ order?.orderNo }} · {{ statusLabel(order?.status) }}</h3>
              <div class="process-facts payment-facts">
                <span>收款方 <b>{{ payable?.partnerName || "—" }}</b></span>
                <span>付款金额 <b>{{ amount(order?.amount, order?.currency) }}</b></span>
                <span>付款用途 <b>{{ order?.purpose || "—" }}</b></span>
              </div>
              <div v-if="blockedPayment" class="process-link-row" role="status">
                <span>本订单有待处理的支付风险。</span>
                <button class="secondary" @click="openModule('/payment', { tab: 'risk', riskOrderNo: order?.orderNo })">查看本单风险</button>
              </div>
              <p v-if="exceedsPayableBalance" class="form-error">订单金额超过当前未结余额，请核查原订单。</p>
              <p v-if="nextReady">已收到付款确认，可进入复核入账。</p>
            </article>
            <article v-if="current.key === 'admin'" class="panel process-form">
              <p>
                订单：{{ order?.orderNo }} · {{ statusLabel(order?.status) }} ·
                {{ order?.currency }} {{ order?.amount }}
              </p>
              <ul>
                <li v-for="t in trace.transactions || []" :key="t.id">
                  {{ t.transactionNo }} · {{ statusLabel(t.status) }} ·
                  {{
                    t.callbackVerified
                      ? "系统标记已验签（本地模拟）"
                      : "尚未验签"
                  }}
                </li>
              </ul>
              <p v-if="order?.status === 'PAYMENT_REVIEW'">等待管理员确认入账。</p>
              <p v-else-if="order?.status === 'SUCCESS'">管理员已确认入账，财务应付款和支出流水已同步更新。</p>
              <p
                v-if="['FAILED', 'CLOSED'].includes(order?.status)"
                class="form-error"
              >
                该订单已驳回或关闭，不能跳过继续。核实原因后从“办理另一笔”重新安排，原订单保留。
              </p>
            </article>
            <article v-if="current.key === 'close'" class="panel process-form">
              <h3>
                {{
                  caseReconciled(trace)
                    ? "本笔系统结算已完成"
                    : "已入账，仍有收尾事项待核实"
                }}
              </h3>
              <div
                v-for="p in trace.payable || []"
                :key="p.id"
                class="process-facts"
              >
                <span
                  >应付单号 <b>{{ p.businessNo }}</b></span
                ><span
                  >已结算 <b>{{ amount(p.settledAmount, p.currency) }}</b></span
                ><span
                  >剩余应付
                  <b>{{ amount(outstanding(p), p.currency) }}</b></span
                ><span
                  >台账状态 <b>{{ statusLabel(p.status) }}</b></span
                >
              </div>
              <h4>本订单逐笔对账</h4>
              <p v-if="!trace.reconciliation?.length">
                尚未查询到对账明细，请刷新核对；不能仅凭支付成功就标记流程完成。
              </p>
              <div
                v-for="d in trace.reconciliation || []"
                :key="d.id"
                class="process-item"
              >
                <b
                  >{{ d.batchNo }} · {{ d.differenceType }} ·
                  {{ statusLabel(d.status) }}</b
                >
                <p>
                  平台 {{ money(d.platformAmount) }} / 渠道
                  {{ money(d.channelAmount) }}
                </p>
                <p v-if="d.handleComment">核验记录：{{ d.handleComment }}</p>
                <template
                  v-if="d.status === 'OPEN' && d.differenceType !== 'MATCHED'"
                  ><p>
                    请先查明银行回单、渠道账单或时间差依据。人工标记已解决会保留原差异类型和金额，不会伪造“自动匹配”。
                  </p>
                  <label
                    >核验依据编号<input
                      v-model="resolution.evidence"
                      maxlength="100"
                      placeholder="回单号、账单批次或核验文档编号" /></label
                  ><label
                    >处理说明<textarea
                      v-model="resolution.comment"
                      maxlength="350"
                    /></label
                  ><button
                    class="secondary"
                    :disabled="
                      !isAdmin ||
                      !canAct ||
                      !resolution.evidence.trim() ||
                      !resolution.comment.trim()
                    "
                    @click="resolveDifference(d)"
                  >
                    依据已核实，记录人工解决
                  </button></template
                >
              </div>
              <h4>本订单风控核验</h4>
              <p v-if="!trace.risks?.length">
                当前没有本订单风险记录；这不等于已做外部反欺诈核验。
              </p>
              <div
                v-for="r in trace.risks || []"
                :key="r.id"
                class="process-item"
              >
                <b
                  >{{ r.ruleCode }} · {{ r.riskLevel }} ·
                  {{ r.disposition || statusLabel(r.status) }}</b
                >
                <p>{{ r.reasonText }}</p>
                <template v-if="r.status === 'OPEN'"
                  ><label class="process-check"
                    ><input
                      type="checkbox"
                      v-model="confirmAction"
                    />我已核实该风险所涉及的单据和交易依据</label
                  ><button
                    class="secondary"
                    :disabled="!isAdmin || !canAct || !confirmAction"
                    @click="resolveRisk(r, 'release')"
                  >
                    记录核验放行</button
                  ><button
                    class="secondary"
                    :disabled="!isAdmin || !canAct || !confirmAction"
                    @click="resolveRisk(r, 'freeze')"
                  >
                    记录冻结并转异常处理
                  </button></template
                >
                <p
                  v-if="['FREEZE', 'REJECT'].includes(r.disposition)"
                  class="form-error"
                >
                  本笔存在冻结或拒绝记录，不标记办理完成。请由管理员在支付风控中核查并按制度处理；风险标记不等于银行冻结或退款。
                </p>
              </div>
            </article>
          </template>

          <template v-if="finance">
            <article
              v-if="kind !== 'receivable' && current.key === 'need'"
              class="panel process-form"
            >
              <h3>继续已有需求或形成新需求</h3>
              <label
                >选择需求<select
                  v-model="record.needId"
                  :disabled="!!record.applicationId"
                  @change="selectNeed"
                >
                  <option value="">新建本次需求</option>
                  <option
                    v-for="n in data.needs.filter(x => x.sourceBusinessType !== 'RECEIVABLE' && !['CLOSED', 'WITHDRAWN', 'REJECTED'].includes(x.status))"
                    :key="n.id"
                    :value="String(n.id)"
                  >
                    {{ n.needNo }} · {{ money(n.amount) }} ·
                    {{ statusLabel(n.status) }}
                  </option>
                </select></label
              >
              <div v-if="need" class="process-facts">
                <span
                  >需求编号 <b>{{ need.needNo }}</b></span
                ><span
                  >金额 <b>{{ money(need.amount) }}</b></span
                ><span
                  >用途 <b>{{ need.purpose }}</b></span
                ><span
                  >业务来源
                  <b>{{
                    need.sourceBusinessNo ||
                    need.recommendationSource ||
                    "手工需求"
                  }}</b></span
                >
              </div>
              <template v-else
                ><label v-if="kind === 'cashflow'"
                  >需求方式<select v-model="record.manual">
                    <option :value="false">
                      按当前预测缺口生成（服务端复算）
                    </option>
                    <option :value="true">有明确用途的手工需求</option>
                  </select></label
                >
                <form id="cashflow-need-form" @submit.prevent="createNeed">
                  <template v-if="record.manual && kind === 'cashflow'"
                    ><label
                      >融资金额<input
                        v-model="record.amount"
                        required
                        type="number"
                        min="0.01"
                        step="0.01" /></label
                    ><label
                      >期限（月）<input
                        v-model="record.termMonths"
                        required
                        type="number"
                        min="1"
                        max="360" /></label
                    ><label
                      >资金用途<input
                        v-model="record.purpose"
                        required
                        maxlength="200" /></label
                    ><label
                      >还款来源<input
                        v-model="record.repaymentSource"
                        required /></label
                    ><label
                      >预计用款日<input
                        v-model="record.expectedDate"
                        type="date"
                        required /></label
                    ><label
                      >可接受年化成本（小数）<input
                        v-model="record.maxAnnualCost"
                        type="number"
                        min="0"
                        max="1"
                        step="0.001" /></label
                  ></template>
                  <p v-else>
                    {{
                      kind === "receivable"
                        ? "按选中应收账款的未结余额和原单号建立融资关联，债权资料仍需人工核实。"
                        : "服务端将重新核算缺口，并优先复用未关闭的关联需求，避免重复创建。"
                    }}
                  </p>
                </form></template
              >
            </article>
            <article v-if="kind === 'receivable' && current.key === 'evaluate'" class="panel process-form">
              <div class="process-facts payment-facts">
                <span>融资需求 <b>{{ need?.needNo }}</b></span>
                <span>预计融资金额 <b>{{ money(need?.amount) }}</b></span>
                <span>评估状态 <b>{{ statusLabel(need?.status) }}</b></span>
              </div>
              <fieldset v-if="eligiblePlans.length" class="receivable-plans" :disabled="!!application || loading || busy">
                <legend>可申请方案</legend>
                <label v-for="plan in eligiblePlans" :key="plan.productId" class="receivable-plan" :class="{ selected: String(plan.productId) === String(record.productId) }">
                  <input v-model="record.productId" type="radio" name="receivable-plan" :value="String(plan.productId)" />
                  <span><strong>{{ plan.productName }}</strong><small>{{ plan.institutionName }}</small></span>
                  <span class="receivable-plan-rate">参考年化 <strong>{{ (Number(plan.estimatedAnnualCost) * 100).toFixed(2) }}%</strong></span>
                </label>
              </fieldset>
              <p v-else-if="need?.status === 'NO_MATCH'" class="form-error">当前需求没有通过准入的方案。</p>
              <details v-if="excludedPlans.length" class="excluded-plans">
                <summary>未通过准入的方案（{{ excludedPlans.length }}）</summary>
                <ul>
                  <li v-for="plan in excludedPlans" :key="plan.productId">{{ plan.productName }} · {{ plan.rejectedReason || "未通过准入" }}</li>
                </ul>
              </details>
              <p v-if="application" class="table-note">已关联申请 {{ application.applicationNo }} · {{ application.productName }}</p>
            </article>
            <article
              v-else-if="current.key === 'evaluate'"
              class="panel process-form"
            >
              <h3>{{ need?.needNo }} · {{ statusLabel(need?.status) }}</h3>
              <div class="process-actions">
                <button
                  v-if="need?.status === 'DRAFT'"
                  :disabled="!canAct"
                  @click="needAction('submit')"
                >
                  提交需求待评估</button
                ><button
                  :disabled="
                    !isAdmin ||
                    !canAct ||
                    !!application ||
                    !['DRAFT', 'SUBMITTED', 'MATCHED', 'NO_MATCH'].includes(
                      need?.status,
                    )
                  "
                  @click="needAction('evaluate')"
                >
                  管理员执行准入评估
                </button>
              </div>
              <p v-if="!isAdmin">
                准入评估需企业管理员操作。经办人可等待管理员在融资模块完成后刷新，或继续已有评估结果。
              </p>
              <p
                v-if="
                  evaluation && !evaluation.matches?.some((x) => x.eligible)
                "
                class="form-error"
              >
                没有满足当前额度、期限和成本条件的产品。请核对需求，修改后重新评估；不可跳过准入直接申请。
              </p>
              <div
                v-for="m in evaluation?.matches || []"
                :key="m.id"
                class="process-item"
              >
                <b>{{ m.productName }}</b>
                <p>
                  {{ m.institutionName }} ·
                  {{ m.eligible ? "可申请" : "未通过：" + m.rejectedReason }} ·
                  参考年化
                  {{ (Number(m.estimatedAnnualCost || 0) * 100).toFixed(2) }}%
                </p>
              </div>
              <label
                >选择符合准入的方案<select
                  v-model="record.productId"
                  :disabled="!!application"
                  @change="chooseProduct"
                >
                  <option value="">请选择</option>
                  <option
                    v-for="m in (evaluation?.matches || []).filter(
                      (x) => x.eligible,
                    )"
                    :key="m.id"
                    :value="String(m.productId)"
                  >
                    {{ m.productName }} · 参考评分 {{ m.matchScore }}
                  </option>
                </select></label
              >
              <div v-if="productTerms">
                <h4>产品材料要求</h4>
                <p>{{ productTerms.product?.requiredMaterials }}</p>
                <p>{{ productTerms.logic }}</p>
              </div>
              <p v-if="application">
                本次已有关联申请，将按
                {{ application.applicationNo }}
                继续，不能通过更换方案改写原申请。
              </p>
            </article>
            <article v-if="kind === 'receivable' && current.key === 'apply'" class="panel process-form">
              <div class="process-facts">
                <span>应收款 <b>{{ payable?.businessNo || need?.sourceBusinessNo || "—" }}</b></span>
                <span>融资需求 <b>{{ need?.needNo }}</b></span>
                <span>融资金额与期限 <b>{{ money(need?.amount) }} · {{ need?.termMonths }} 个月</b></span>
                <span>所选方案 <b>{{ application?.productName || selectedPlan?.productName }}</b></span>
              </div>
              <template v-if="!application">
                <p v-if="productTerms?.product?.requiredMaterials">所需材料 · {{ productTerms.product.requiredMaterials }}</p>
                <label class="process-check">
                  <input v-model="confirmAction" type="checkbox" :disabled="busy || loading" />
                  已核对产品材料、融资用途和还款来源
                </label>
              </template>
              <template v-else>
                <p>申请 {{ application.applicationNo }} · {{ statusLabel(application.status) }}</p>
                <p v-if="application.reviewComment">{{ application.reviewComment }}</p>
                <p v-if="['REJECTED', 'CLOSED'].includes(application.status)" class="form-error">本次申请已终止。如需重新申请，请办理另一笔。</p>
              </template>
            </article>
            <article
              v-else-if="current.key === 'apply'"
              class="panel process-form"
            >
              <h3>提交与本次需求关联的申请</h3>
              <p>
                需求 {{ need?.needNo }} · {{ money(need?.amount) }} ·
                {{ need?.termMonths }} 个月
              </p>
              <label
                >继续已有申请<select
                  v-model="record.applicationId"
                  @change="load"
                >
                  <option value="">新建申请</option>
                  <option
                    v-for="a in resumableApps"
                    :key="a.id"
                    :value="String(a.id)"
                  >
                    {{ a.applicationNo }} · {{ a.productName }} ·
                    {{ statusLabel(a.status) }}
                  </option>
                </select></label
              >
              <p
                v-if="historicalApps.length && !application"
                class="table-note"
              >
                已完成或已拒绝的历史申请不会作为“继续办理”候选，避免误把旧申请当成新申请。可在融资管理中查看：
                <button
                  v-for="a in historicalApps"
                  :key="a.id"
                  class="text-button trace-jump"
                  :title="'融资管理 ＞ 申请与进度：历史申请 ' + a.applicationNo"
                  @click="
                    openModule('/financing', {
                      tab: 'applications',
                      applicationNo: a.applicationNo,
                    })
                  "
                >
                  {{ a.applicationNo }}
                </button>
              </p>
              <template v-if="!application"
                ><label class="process-check"
                  ><input
                    type="checkbox"
                    v-model="confirmAction"
                  />已按所选产品清单核对申请材料、用途、还款来源及条款（材料尚未通过本页面上传）</label
                ></template
              >
              <p v-else>
                申请 {{ application.applicationNo }} ·
                {{ statusLabel(application.status) }}。{{
                  application.reviewComment
                }}
              </p>
              <p v-if="application?.status === 'REJECTED'" class="form-error">
                该申请被拒绝，不能进入放款。可选择其他方案重新申请，或继续其他申请；旧记录不会删除。
              </p>
            </article>
            <article v-if="current.key === 'approval'" class="panel process-form">
              <h3>等待管理员处理 · {{ application?.applicationNo || '尚未提交申请' }}</h3>
              <p v-if="application" role="status">当前申请状态：<b>{{ statusLabel(application.status) }}</b></p>
              <p v-if="application?.reviewComment">最近处理意见：{{application.reviewComment}}</p>
              <p v-if="application?.status === 'SUPPLEMENT'" class="form-hint">请根据补件意见补充资料后，由管理员再次批准或拒绝。</p>
              <p v-if="['REJECTED','CLOSED'].includes(application?.status)" class="form-error">本申请已拒绝或关闭，不能继续放款。请核对原因后另行办理。</p>
            </article>
            <article
              v-if="current.key === 'disburse'"
              class="panel process-form"
            >
              <h3>放款前最后核验</h3>
              <p>
                {{ application?.applicationNo }} ·
                {{ money(application?.applyAmount) }} ·
                {{ statusLabel(application?.status) }}
              </p>
              <p>
                批准并不代表已到账。核对放款通知、账户和到账依据后，再确认系统放款。确认后系统自动生成财务收入，不会通过此按钮发起真实银行放款。
              </p>
              <template v-if="application?.status === 'APPROVED'"
                ><label class="process-check"
                  ><input
                    type="checkbox"
                    v-model="confirmAction"
                  />我已核对放款与到账依据，确认记录系统放款并同步财务</label
                ><label
                  >到账核验说明（将写入申请操作时间线）<textarea
                    v-model="record.disbursementNote"
                    rows="3"
                    maxlength="300"
                    placeholder="例如：已核对放款通知、到账账户和金额，确认本次系统入账。"
                  ></textarea></label
                ></template
              >
              <p v-if="application?.status === 'DISBURSED'">
                系统已记录放款。关联财务流水
                {{
                  trace.cash?.map((x) => x.transactionNo).join("、") ||
                  "尚未查到，请刷新核查"
                }}。
              </p>
            </article>
          </template>

          <template v-if="kind === 'equity'">
            <article v-if="current.key === 'terms'" class="panel process-form">
              <h3>{{ event?.eventName }} · 本轮条款核对</h3>
              <div class="process-facts">
                <span
                  >出让股权 <b>{{ event?.equityPercent }}%</b></span
                ><span
                  >投前估值 <b>{{ money(event?.preMoneyValuation) }}</b></span
                ><span
                  >募集目标 <b>{{ money(event?.targetAmount) }}</b></span
                ><span
                  >最低认购 <b>{{ money(event?.minInvestment) }}</b></span
                >
              </div>
              <p v-if="investmentRecord">认购 #{{ investmentRecord.id }} · {{ money(investmentRecord.amount) }} · {{ statusLabel(investmentRecord.status) }}</p>
              <template v-else-if="!existingInvestment && equityInvestor">
              <div class="process-facts payment-facts">
                <span>我的虚拟余额 <b>{{ money(equityAvailable) }}</b></span>
                <span>本次认购上限 <b>{{ money(equityMax) }}</b></span>
              </div>
              <label
                >本次认购金额<input
                  v-model="record.amount"
                  type="number"
                  :min="event?.minInvestment"
                  :max="equityMax"
                  step="0.01"
                  :disabled="!!record.investmentId"
              /></label>
              <p>
                参考股权
                {{
                  (
                    (Number(event?.equityPercent || 0) *
                      Number(record.amount || 0)) /
                    Math.max(1, Number(event?.targetAmount || 0))
                  ).toFixed(4)
                }}%。
              </p>
              <label class="process-check"
                ><input
                  type="checkbox"
                  v-model="record.termsReviewed"
                />已核对协议、认购金额与股权安排；这是个人核对声明，不是在线法律签署</label
              >
              </template>
            </article>
          </template>


          <article
            v-if="['receipt', 'close'].includes(current.key)"
            class="panel process-receipt"
          >
            <h3>本次办理记录</h3>
            <p>
              原始业务：{{
                payable?.businessNo || need?.needNo || event?.eventNo || "—"
              }}
            </p>
            <p v-if="order" :title="traceHint()">
              支付订单：{{ order.orderNo }} · {{ statusLabel(order.status) }}
            </p>
            <p v-if="application" :title="traceHint()">
              融资申请：{{ application.applicationNo }} ·
              {{ statusLabel(application.status) }}
            </p>
            <p v-if="investmentRecord">认购 #{{ investmentRecord.id }} · {{ money(investmentRecord.amount) }} · 股权 {{ investmentRecord.equityPercent }}%</p>
            <div v-for="c in receiptCash" :key="c.id" class="process-item">
              <b class="trace-number" :title="traceHint(c)"
                >财务流水：{{ c.transactionNo }} · {{ money(c.amount) }}</b
              >
              <p>来源与说明：{{ c.sourceReference || "系统关联业务记录" }}</p>
            </div>
            <ol v-if="trace.progress?.length">
              <li v-for="p in trace.progress" :key="p.id">
                {{ p.operatedAt }} · {{ statusLabel(p.toStatus) }} ·
                {{ p.commentText }}
              </li>
            </ol>
          </article>
        </template>
      </div>
    </div>
    <ProcessHelp>
      <template #requirements>
        <p>{{ current.purpose }}</p>
        <p><b>办理岗位</b> {{ current.role }}</p>
        <p><b>核对材料</b> {{ current.materials.join("、") }}</p>
        <p><b>完成条件</b> {{ current.done }}</p>
      </template>
      <template #records>
        <p v-if="!(payable || need || application || order || event || receiptCash.length)">选择业务单据后，可在这里查看关联记录。</p>
        <div v-else class="process-actions">
          <button v-if="payable" class="secondary" @click="openLedger(payable.businessNo)">财务单据 {{ payable.businessNo }}</button>
          <button v-if="need" class="secondary" @click="openNeedPage">融资需求 {{ need.needNo }}</button>
          <button v-if="application" class="secondary" @click="openApplicationPage">融资申请 {{ application.applicationNo }}</button>
          <button v-if="order" class="secondary" @click="openPaymentPage">支付订单 {{ order.orderNo }}</button>
          <button v-if="event" class="secondary" @click="openModule('/financing', { tab: 'equity', eventNo: event.eventNo })">股权项目 {{ event.eventNo }}</button>
          <button v-for="cash in receiptCash" :key="cash.id || cash.transactionNo" class="secondary" @click="openLedger(cash.transactionNo)">财务流水 {{ cash.transactionNo }}</button>
        </div>
        <div v-if="finance && finished" class="process-item">
          <p>如需用本笔放款支付应付款，可另行发起结算。</p>
          <button type="button" class="secondary" @click="openFundingPayment">另办应付款结算</button>
        </div>
      </template>
      <template #guide>
        <ol v-if="kind === 'payment'" class="case-guide">
          <li><b>保存付款草稿并继续</b> 将应付款、收款方、金额和资金来源写入支付订单。经办人联系方式随本次浏览器办理记录保留，不会发起付款。</li>
          <li><b>确认模拟付款</b> 生成待复核的模拟支付交易，应付款余额暂不扣减。</li>
          <li><b>复核入账</b> 管理员复核后，交易变为成功，生成关联支出流水，并扣减对应应付款余额。</li>
          <li><b>对账与回执</b> 核对本单流水和对账结果。差异或风险处理完毕后可导出回执。</li>
        </ol>
        <ol v-else-if="finance" class="case-guide">
          <li v-if="kind === 'cashflow'"><b>核对缺口并保存需求</b> 先核对预测和用途，再创建或复用融资需求，保存额度、期限和还款来源。</li>
          <li v-else><b>核对债权并建立关联需求</b> 选择应收单，或先新增应收单。融资需求保存原单号和未结金额，原应收余额不会扣减。</li>
          <li><b>提交需求、执行准入评估</b> 更新需求状态，保存产品匹配、成本与风险评估结果。</li>
          <li><b>提交融资申请并继续</b> 生成绑定需求与产品的申请，进入审批。</li>
          <li><b>批准或拒绝申请</b> 更新申请状态和审批时间线。批准后回到本笔放款核验。</li>
          <li><b>确认放款入账</b> 记录到账依据，生成关联财务收入流水，然后打开回执。</li>
        </ol>
        <ol v-else class="case-guide">
          <li><b>选择融资项目</b> 查看募集余额、起投金额和截止日期。</li>
          <li><b>确认模拟认购</b> 校验资格、余额与额度，扣减虚拟资金，新增认购和入账流水，同时更新项目募集金额。</li>
          <li><b>导出办理回执</b> 按本次认购编号核对股权比例、金额和流水。</li>
        </ol>
      </template>
    </ProcessHelp>
    <ProcessDialog :open="showEquityConfirmation" title="确认模拟认购" @close="showEquityConfirmation = false">
      <p><b>{{ event?.eventName }}</b> · {{ money(record.amount) }}</p>
      <p class="dialog-intro">确认后将扣减虚拟投资资金，生成认购记录和关联入账流水，再打开回执。</p>
      <template #actions>
        <button type="button" class="secondary" @click="showEquityConfirmation = false">取消</button>
        <button type="button" class="primary" :disabled="!canConfirmEquity" @click="invest">提交模拟认购</button>
      </template>
    </ProcessDialog>
    <ProcessDialog :open="showPaymentConfirmation" title="确认模拟付款" @close="showPaymentConfirmation = false">
      <p><b>{{ payable?.partnerName || order?.orderNo }}</b> · {{ amount(order?.amount, order?.currency) }}</p>
      <p class="dialog-intro">将保存模拟支付记录并提交管理员复核。复核通过后才写入财务流水。</p>
      <template #actions>
        <button type="button" class="secondary" @click="showPaymentConfirmation = false">取消</button>
        <button type="button" class="primary" :disabled="!canAct || blockedPayment || exceedsPayableBalance" @click="submitSimulatedPayment">提交模拟付款</button>
      </template>
    </ProcessDialog>
    <ProcessDialog :open="showCustomReceivable" :busy="busy" title="新增客户应收款" @close="closeCustomReceivable">
      <p class="dialog-intro">保存后写入应收台账，并选为本次待核验的债权。</p>
      <form id="custom-receivable-form" class="case-fields" @submit.prevent="createCustomReceivable">
        <label class="case-field-wide">客户名称
          <input v-model.trim="customReceivable.partnerName" maxlength="160" placeholder="客户或付款方名称" required autofocus />
        </label>
        <label>应收金额
          <input v-model="customReceivable.amount" type="number" min="0.01" step="0.01" placeholder="0.00" required />
        </label>
        <label>币种
          <select v-model="customReceivable.currency">
            <option value="CNY">人民币 CNY</option><option value="USD">美元 USD</option>
            <option value="EUR">欧元 EUR</option><option value="HKD">港币 HKD</option>
          </select>
        </label>
        <label>业务发生日期
          <input v-model="customReceivable.occurrenceDate" type="date" required />
        </label>
        <label>预计到期日
          <input v-model="customReceivable.dueDate" :min="customReceivable.occurrenceDate" type="date" required />
        </label>
        <label class="case-field-wide">业务说明（选填）
          <textarea v-model.trim="customReceivable.remark" maxlength="255" rows="2" />
        </label>
      </form>
      <p v-if="error" class="form-error" role="alert">{{ error }}</p>
      <template #actions>
        <button type="button" class="secondary" :disabled="busy" @click="closeCustomReceivable">取消</button>
        <button type="submit" form="custom-receivable-form" class="primary" :disabled="busy">
          {{ busy ? "保存中…" : "保存并选用" }}
        </button>
      </template>
    </ProcessDialog>
    <ProcessDialog :open="showNewCase" title="办理另一笔" @close="showNewCase = false">
      <p class="dialog-intro">将清除本次临时办理位置。已保存的单据仍可在对应业务模块查阅。</p>
      <template #actions>
        <button type="button" class="secondary" @click="showNewCase = false">取消</button>
        <button type="button" class="primary" @click="newCase">确认开始</button>
      </template>
    </ProcessDialog>
  </section>
</template>

<style scoped>
.process-page { max-width: 1600px; padding: 22px clamp(16px, 2.2vw, 36px) 34px; }
.process-toolbar { margin-bottom: 18px; }
.process-toolbar h1 { margin: 0; font-size: clamp(28px, 3vw, 40px); }
.process-toolbar .process-actions { gap: 8px; }
.process-toolbar button { min-height: 40px; margin: 0; }
.process-toolbar button:disabled { cursor: not-allowed; }
.process-layout { gap: 16px; }
.process-rail { top: 88px; padding: 12px; min-width: 0; }
.process-step-heading {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px 16px;
  margin-bottom: 10px;
  scroll-margin-top: 86px;
}
.process-step-heading h2 { margin: 0; font-size: clamp(21px, 2vw, 27px); }
.process-step-heading span { color: #546c88; font-size: 14px; }
.process-content > .panel { padding: 18px 20px; margin-bottom: 14px; }
.process-footer {
  position: sticky;
  top: 82px;
  z-index: 5;
  justify-content: flex-start;
  gap: 8px 14px;
  margin-bottom: 10px;
  padding: 9px 12px;
  box-shadow: 0 3px 10px #152b4310;
}
.process-footer .primary { margin: 0 0 0 auto; }
.process-footer .process-pending { flex: 1 1 180px; font-size: 13px; }
.process-toast { bottom: 78px; pointer-events: none; }
.receivable-plans { border: 0; margin: 16px 0 0; padding: 0; min-width: 0; }
.receivable-plans legend { padding: 0; color: #173552; font-weight: 700; }
.process-form .receivable-plan {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid #d8e4f1;
  border-radius: 8px;
  cursor: pointer;
}
.receivable-plan.selected { border-color: #477bc9; background: #eef5ff; }
.receivable-plan input { width: auto; margin: 0; }
.receivable-plan small { display: block; margin-top: 3px; color: #546c88; }
.receivable-plan-rate { color: #415d7b; text-align: right; }
.receivable-plan-rate strong { white-space: nowrap; }
.excluded-plans { margin-top: 12px; color: #415d7b; }
.excluded-plans summary { cursor: pointer; }
.excluded-plans li + li { margin-top: 5px; }
.process-complete { font-weight: 700; color: #176649 !important; }
.case-guide { padding-left: 20px; margin: 0; color: #415d7b; line-height: 1.65; }
.case-guide li + li { margin-top: 9px; }
.case-guide b { color: #173552; margin-right: 5px; }
.payment-facts { grid-template-columns: repeat(3, minmax(0, 1fr)); padding: 12px; margin: 12px 0; }
.process-form label, .process-form form { margin-block: 9px; }
.process-form .process-check { padding: 10px 12px; }
.process-content button.primary,
.process-content button.secondary,
.process-content .process-form button:not([class]),
.process-content button.text-button {
  min-height: 38px;
  padding: 7px 12px;
  border-radius: 7px;
  font: inherit;
  font-size: 14px;
  font-weight: 650;
}
.process-content .process-form button:not([class]) {
  border: 1px solid #2e69bd;
  background: #3977cc;
  color: white;
  cursor: pointer;
}
.process-content button.text-button,
.process-content .receipt-flow-strip button:not([class]) {
  border: 1px solid #c6d9f0;
  background: #f0f6fe;
  color: #24548e;
}
.process-content button:disabled { cursor: not-allowed; }
@media (max-width: 900px) {
  .process-layout { grid-template-columns: minmax(0, 1fr); }
}
@media (max-width: 760px) {
  .process-footer { top: 64px; flex-direction: row; align-items: center; }
  .process-footer .process-pending { flex: 1 1 100%; order: -1; }
  .process-step-heading { scroll-margin-top: 68px; }
}
.dialog-intro { margin: 0 0 12px; color: #506984; line-height: 1.55; }
.dialog-intro:last-child { margin-bottom: 0; }
.case-fields, .process-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 13px 16px;
}
.case-fields label, .process-form-grid label {
  display: grid;
  gap: 6px;
  margin: 0;
  min-width: 0;
  color: #304d6e;
  font-size: 14px;
  font-weight: 600;
}
.case-field-wide { grid-column: 1 / -1; }
.case-fields :is(input, select, textarea) {
  width: 100%;
  max-width: none;
  min-width: 0;
  min-height: 40px;
  padding: 8px 10px;
  border: 1px solid #cbd9e9;
  border-radius: 7px;
  background: white;
  color: #193653;
  font: inherit;
  font-weight: 400;
}
.case-fields textarea { resize: vertical; }
@media (max-width: 520px) {
  .case-fields, .process-form-grid { grid-template-columns: 1fr; }
  .payment-facts { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
