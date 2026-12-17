<script setup>
import { computed, onMounted, reactive, ref, watch } from "vue";
import {
  useRoute,
  useRouter,
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
} from "vue-router";
import { api, session } from "../session";
import {
  processDefinitions,
  statusLabel,
  outstanding,
  activeReceivable,
  paymentComplete,
  caseReconciled,
  financeComplete,
  validEquity,
  unresolvedRisk,
  processStepGate,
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
  checkout = ref(null),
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
const dateOffset = (days = 0) =>
  new Date(Date.now() + days * 86400000).toISOString().slice(0, 10);
const blankCustomReceivable = () => ({
  partnerName: "",
  amount: "",
  occurrenceDate: dateOffset(0),
  dueDate: dateOffset(30),
  currency: "CNY",
  remark: "",
});
const showCustomReceivable = ref(false);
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
  expectedDate: new Date(Date.now() + 30 * 86400000).toISOString().slice(0, 10),
});
const record = reactive(blank()),
  resolution = reactive({ evidence: "", comment: "" });
const storageBase = computed(
  () =>
    `zhirong-process:${session.user?.enterpriseId || session.user?.enterpriseName}:${session.user?.userId || session.user?.id || session.user?.username}`,
);
const storageKey = computed(() => `${storageBase.value}:${kind.value}`);
const index = computed(() => {
  const i = definition.value.steps.findIndex((x) => x.key === route.query.step);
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
const matchedPayableOrders = computed(() =>
  matchedOrders.value.filter(
    (item) => String(item.payableNo) === String(payable.value?.businessNo),
  ),
);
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
    fundingSource: fundingSource.value,
    sourceCurrency: sourceCurrency.value,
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
function incompleteReason() {
  if (!loaded.value) return "正在读取业务状态，请稍候再继续。";
  if (kind.value === "receivable" && current.value.key === "intake") {
    if (!payable.value)
      return "请先选择一笔未结清应收款，再核对合同、发票和回款安排。";
    if (!record.sourceReviewed)
      return "请确认已核对债权资料后，才能生成关联融资需求。";
    if (!need.value) return "请先生成本笔应收款关联的融资需求。";
    if (need.value.status === "DRAFT")
      return "请先提交融资需求，系统才能执行准入评估。";
    if (!evaluation.value?.matches?.some((x) => x.eligible))
      return "请先执行准入评估，并确认至少有一个可申请方案。";
    if (!record.productId) return "请从通过准入的方案中选择一个产品。";
    return "请核对产品材料并提交融资申请；提交后等待管理员直接批准或拒绝。";
  }
  if (current.value.key === "source") {
    if (kind.value === "payment") {
      if (!payable.value) return "请先在“选择应付款”中选择一笔未结清单据。";
      if (!(+record.amount > 0)) return "请填写大于 0 的本次付款金额。";
      if (+record.amount > outstanding(payable.value))
        return "本次付款金额不能超过该应付款的未结余额。";
      if (!record.sourceReviewed) return "请确认已核对付款依据。";
      if (!record.operatorName.trim() || !record.operatorPhone.trim() || !record.operatorDepartment.trim())
        return "请补全付款经办人的姓名、联系电话和所属部门。";
      if (!order.value) return "请核对支付方式和付款用途后，创建本笔支付订单。";
    }
    if (kind.value === "receivable" && !payable.value)
      return "请先选择一笔未结清应收款，再核对合同、发票和回款安排。";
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
  changeStep(index.value + 1);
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
    sessionStorage.setItem(storageKey.value, JSON.stringify(record));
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
  checkout.value = null;
  productTerms.value = null;
  confirmAction.value = false;
}
function changeStep(i) {
  if (i > maxIndex.value) {
    notice.value = "请先完成前面的办理条件";
    return;
  }
  router.push({
    path: route.path,
    query: { ...route.query, step: definition.value.steps[i].key },
  });
}
async function run(label, action) {
  if (!canAct.value) return;
  busy.value = true;
  error.value = "";
  notice.value = label + "…";
  try {
    const pendingNotice = notice.value;
    await action();
    save();
    await load();
    if (notice.value === pendingNotice)
      notice.value = label + "已完成，已重新核对单据状态";
  } catch (e) {
    error.value = e.message;
    notice.value = "";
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
    const existing = result.checkout?.[0];
    checkout.value = existing?.valid ? existing : null;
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
    trace.value = result;
    record.needId = String(result.application.needId);
    const selected = data.needs.find((n) => String(n.id) === record.needId);
    if (
      activeKind === "receivable" &&
      selected?.sourceBusinessType === "RECEIVABLE"
    )
      record.sourceId = String(selected.sourceBusinessId);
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
  loaded.value = false;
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
      const events = await api("/api/financing/equity/events");
      if (version !== loadVersion) return;
      data.events = events;
    }
    await refreshTrace(version);
    if (version !== loadVersion) return;
    if (finance.value && record.needId)
      evaluation.value = await api(
        `/api/financing/needs/${record.needId}/evaluation`,
      );
    loaded.value = true;
    save();
    if (index.value > maxIndex.value)
      router.replace({
        path: route.path,
        query: {
          ...route.query,
          step: definition.value.steps[maxIndex.value].key,
        },
      });
  } catch (e) {
    error.value = e.message;
    trace.value = {};
  } finally {
    if (version === loadVersion) loading.value = false;
  }
}
async function initialize() {
  restore();
  if (route.query.orderId && kind.value === "payment") {
    if (String(record.orderId) !== String(route.query.orderId))
      Object.assign(record, blank());
    record.orderId = String(route.query.orderId);
  }
  if (route.query.fundingApplicationId && kind.value === "payment") {
    record.funding = "financing";
    record.fundingId = String(route.query.fundingApplicationId);
  }
  if (route.query.applicationId && finance.value) {
    if (String(record.applicationId) !== String(route.query.applicationId))
      Object.assign(record, blank());
    record.applicationId = String(route.query.applicationId);
    if (kind.value === "cashflow") record.sourceReviewed = true;
  }
  if (route.query.sourceId && kind.value === "receivable") {
    Object.assign(record, blank());
    record.sourceId = String(route.query.sourceId);
  }
  await load();
  if (
    kind.value === "receivable" &&
    record.sourceId &&
    unavailableReceivableIds.value.has(String(record.sourceId)) &&
    !record.applicationId
  ) {
    const occupiedApplication = receivableApplicationBySourceId.value.get(
      String(record.sourceId),
    );
    const replacement = sourceOptions.value[0];
    Object.assign(record, blank());
    if (replacement) record.sourceId = String(replacement.id);
    notice.value = replacement
      ? `原应收单已关联融资申请 ${occupiedApplication?.applicationNo || ""}（${statusLabel(occupiedApplication?.status)}），不能重复融资；已切换至 ${replacement.businessNo}。`
      : `原应收单已关联融资申请 ${occupiedApplication?.applicationNo || ""}（${statusLabel(occupiedApplication?.status)}），不能重复融资。当前没有可新办的应收款，请先新增客户应收款或查看申请进度。`;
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
  () => {
    confirmAction.value = false;
    error.value = "";
    notice.value = "";
    if (loaded.value) save();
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
  await run("创建关联支付订单", async () => {
    if (!payable.value || !record.sourceReviewed)
      throw new Error("请先选择应付款并确认已核对付款依据");
    if (!(+record.amount > 0) || +record.amount > outstanding(payable.value))
      throw new Error("本次付款金额必须大于零且不超过应付款未结余额");
    if (!record.operatorName.trim() || !record.operatorPhone.trim() || !record.operatorDepartment.trim())
      throw new Error("请补全经办人姓名、联系电话和所属部门");
    const result = await api("/api/payment/orders", {
      method: "POST",
      body: JSON.stringify({
        payeePartnerId: Number(payable.value.partnerId),
        payableId: Number(record.sourceId),
        amount: +record.amount,
        currency: sourceCurrency.value,
        paymentMethodId: record.methodId ? +record.methodId : null,
        fundingApplicationId: null,
        purpose: record.purpose,
      }),
    });
    record.orderId = String(result.id);
    await router.replace({
      path: route.path,
      query: { ...route.query, orderId: record.orderId },
    });
  });
}
function submitOrder() {
  run("提交支付指令", () =>
    api(`/api/payment/orders/${record.orderId}/submit`, { method: "POST" }),
  );
}
function openCheckout() {
  run("打开或恢复收银台", async () => {
    checkout.value = await api(
      `/api/payment/orders/${record.orderId}/checkout`,
      { method: "POST" },
    );
  });
}
function confirmCheckout() {
  run("提交模拟付款确认", () =>
    api(`/api/payment/checkouts/${checkout.value.id}/confirm`, {
      method: "POST",
    }),
  );
}
function reviewPayment(action) {
  run(action === "approve" ? "确认支付入账" : "驳回付款", () =>
    api(`/api/payment/orders/${record.orderId}/review?action=${action}`, {
      method: "POST",
    }),
  );
}
async function createNeed() {
  await run("保存关联融资需求", async () => {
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
      const next = sourceOptions.value.find(
        (item) => String(item.id) !== String(record.sourceId),
      );
      record.needId = "";
      record.applicationId = "";
      record.productId = "";
      evaluation.value = null;
      productTerms.value = null;
      if (next) {
        record.sourceId = String(next.id);
        record.sourceReviewed = false;
        notice.value = `${result.message} 已切换至 ${next.businessNo}，请核对债权资料后生成这笔应收款的融资需求。`;
      } else notice.value = `${result.message} 当前没有其他可新办的应收款，请新增客户应收款或在融资申请与进度中查看该申请。`;
      return;
    }
    record.needId = String(result.id);
    record.applicationId = "";
    record.productId = "";
  });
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
function apply() {
  run("提交融资申请", async () => {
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
}
function advance(action) {
  if (action !== 'disburse') {notice.value='请在融资管理 → 申请与进度处理审批。';return;}

  const note =
    action === "disburse" ? record.disbursementNote : record.reviewNote;
  if (!String(note || "").trim()) {
    notice.value =
      action === "disburse"
        ? "请填写到账核验说明后再确认放款。"
        : "请填写本次审核意见后再执行状态变更。";
    return;
  }
  run(
    "融资" +
      {
        approve: "批准",
        reject: "拒绝",
        disburse: "确认放款",
      }[action],
    () =>
      api(
        `/api/financing/applications/${record.applicationId}/advance?action=${action}&comment=${encodeURIComponent(note.trim())}`,
        { method: "POST" },
      ),
  );
}
function invest() {
  run("确认模拟认购", async () => {
    const result = await api(
      `/api/financing/equity/events/${record.eventId}/invest`,
      { method: "POST", body: JSON.stringify({ amount: +record.amount }) },
    );
    record.investmentId = String(result.investmentId);
  });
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
  if (
    !window.confirm(
      "开始另一笔办理？当前系统单据会保留，仅清除本浏览器的临时办理位置。",
    )
  )
    return;
  sessionStorage.removeItem(storageKey.value);
  sessionStorage.removeItem(storageBase.value + ":active");
  Object.assign(record, blank());
  trace.value = {};
  checkout.value = null;
  evaluation.value = null;
  productTerms.value = null;
  matchedOrders.value = [];
  error.value = "";
  notice.value =
    "已清除本浏览器中的临时办理位置。请选择新的原始业务开始办理；历史单据保留在对应模块中。";
  router.replace({
    path: route.path,
    query: {
      step: kind.value === "receivable" ? "intake" : "source",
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
  openModule("/finance", { tab: "data", transaction: businessNo });
}
function openApplicationPage() {
  if (!application.value) return;
  openModule("/financing", {
    tab: "applications",
    applicationNo: application.value.applicationNo,
  });
}
function openNeedPage() {
  if (!need.value) return;
  openModule("/financing", { tab: "needs", needNo: need.value.needNo });
}
function openPaymentPage() {
  if (!order.value) return;
  openModule("/payment", { tab: "orders", orderNo: order.value.orderNo });
}
function openPaymentForPayable() {
  if (!payable.value) {
    notice.value = "请先选择一笔未结清应付款，再发起支付订单。";
    return;
  }
  openModule("/payment", {
    tab: "orders",
    payableId: String(payable.value.id),
    sourceBusinessNo: payable.value.businessNo,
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
      returnFlow: kind.value,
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
    <header class="process-heading">
      <div>
        <p class="eyebrow">工作台 / 业务办理大厅</p>
        <h1>{{ definition.title }}</h1>
        <p>{{ definition.summary }}</p>
      </div>
      <div class="process-actions">
        <button class="secondary" :disabled="loading || busy" @click="load">
          {{ loading ? "核对中…" : "刷新办理状态" }}</button
        ><button class="secondary" :disabled="busy || loading" @click="newCase">
          办理另一笔</button
        ><button
          class="text-button"
          @click="router.push({ path: '/', query: { resume: kind } })"
        >
          返回工作台（保留办理）
        </button>
      </div>
    </header>
    <p class="process-environment">
      系统流程记录可追溯，但不等于真实银行业务。付款收银台及股权认购仍使用现有模拟／虚拟资金机制。凭证、协议及现实到账依据需按步骤另行核实。
    </p>
    <p v-if="error" class="form-error" role="alert">
      {{ error }}
      <button class="text-button" :disabled="busy || loading" @click="load">
        重新核对
      </button>
    </p>
    <p
      v-if="notice || busy"
      class="interaction-feedback"
      role="status"
      aria-live="polite"
    >
      {{ busy ? "正在办理，请勿重复提交。 " : "" }}{{ notice }}
    </p>
    <p v-if="!hasRights" class="form-error">
      当前角色可查看办理说明；业务操作需要普通用户或企业管理员角色。
    </p>
    <div class="process-layout">
      <aside class="process-rail">
        <ol>
          <li v-for="(s, i) in definition.steps" :key="s.key">
            <button
              :class="{ current: i === index, done: loaded && gate(s.key) }"
              :disabled="busy || loading || i > maxIndex"
              @click="changeStep(i)"
            >
              <span>{{ loaded && gate(s.key) ? "✓" : i + 1 }}</span
              ><b>{{ s.title }}</b
              ><small>{{
                i === index
                  ? "当前办理"
                  : loaded && gate(s.key)
                    ? "条件已满足"
                    : i > maxIndex
                      ? "等待前序环节"
                      : "待办理"
              }}</small>
            </button>
          </li>
        </ol>
        <p>
          离开工作台或切换模块后，本次选择、填写内容和步骤位置会自动保留，可从工作台“继续办理”直接恢复。
        </p>
      </aside>
      <div class="process-content">
        <article class="panel process-instruction">
          <p class="eyebrow">
            第 {{ index + 1 }} / {{ definition.steps.length }} 步
          </p>
          <h2>{{ current.title }}</h2>
          <p>{{ current.purpose }}</p>
          <div class="process-guidance">
            <section>
              <small>办理岗位</small><b>{{ current.role }}</b
              ><span
                >当前登录：{{
                  session.user?.roles?.join("、") || "未识别角色"
                }}</span
              >
            </section>
            <section>
              <small>核对材料</small>
              <ul>
                <li v-for="m in current.materials" :key="m">{{ m }}</li>
              </ul>
            </section>
            <section>
              <small>完成条件</small><b>{{ current.done }}</b>
            </section>
          </div>
        </article>
        <article
          v-if="payable || need || application || order || receiptCash.length"
          class="panel process-data-map"
        >
          <div>
            <p class="eyebrow">关联数据与跳转</p>
            <h3>本次办理正在使用的业务记录</h3>
            <p>
              单号不是普通文字：点击可定位到对应模块；鼠标停留可查看该记录后续会流转到哪里。
            </p>
          </div>
          <div class="process-link-row">
            <button
              v-if="payable"
              class="text-button trace-jump"
              :title="
                '财务管理 ＞ 收支与往来：原始往来单据 ' +
                payable.businessNo +
                '\n融资管理 ＞ 融资需求：可作为本次融资的来源依据'
              "
              @click="openLedger(payable.businessNo)"
            >
              财务单据：{{ payable.businessNo }}
            </button>
            <button
              v-if="need"
              class="text-button trace-jump"
              :title="
                '融资管理 ＞ 融资需求：' +
                need.needNo +
                '\n评估与匹配：可查看推荐方案及准入原因'
              "
              @click="openNeedPage"
            >
              融资需求：{{ need.needNo }}
            </button>
            <button
              v-if="application"
              class="text-button trace-jump"
              :title="
                '融资管理 ＞ 申请与进度：' +
                application.applicationNo +
                '\n财务管理 ＞ 收支与往来：放款后生成收入流水\n支付风控 ＞ 支付订单：放款可作为付款资金来源'
              "
              @click="openApplicationPage"
            >
              融资申请：{{ application.applicationNo }}
            </button>
            <button
              v-if="order"
              class="text-button trace-jump"
              :title="
                '支付风控 ＞ 支付订单：' +
                order.orderNo +
                '\n财务管理 ＞ 收支与往来：确认入账后生成支出流水\n支付风控 ＞ 自动对账、支付风控：后续生成对账和风险记录'
              "
              @click="openPaymentPage"
            >
              支付订单：{{ order.orderNo }}
            </button>
            <button
              v-for="cash in receiptCash"
              :key="cash.id || cash.transactionNo"
              class="text-button trace-jump"
              :title="traceHint(cash)"
              @click="openLedger(cash.transactionNo)"
            >
              财务流水：{{ cash.transactionNo }}
            </button>
          </div>
        </article>
        <div v-if="!loaded" class="panel">
          {{
            loading
              ? "正在读取本企业业务状态…"
              : "未能读取完整状态，请先重试。未核对前不会开放下一步。"
          }}
        </div>
        <template v-else>
          <article
            v-if="kind === 'receivable' && current.key === 'intake'"
            class="panel process-form"
          >
            <h3>本次应收账款融资办理</h3>
            <p>
              本环节把债权核验、需求生成、准入评估和申请提交放在一起办理。每一步都必须完成并留下可追溯记录；提交申请不会自动通过审核、审批或放款。
            </p>
            <section class="process-substage">
              <div class="process-substage-head">
                <div>
                  <h4>1. 选择并核对应收债权</h4>
                  <p>当前可融资应收款 {{ sourceOptions.length }} 笔；也可以登记一笔新的客户应收款后立即办理。</p>
                </div>
                <button
                  type="button"
                  class="secondary"
                  :disabled="!!record.needId || !!record.applicationId || busy"
                  @click="showCustomReceivable = true"
                >
                  新增客户应收款
                </button>
              </div>
              <label
                >选择应收款<select
                  v-model="record.sourceId"
                  :disabled="!!record.needId || !!record.applicationId"
                  @change="sourceChanged"
                >
                  <option value="">请选择未结清应收款</option>
                  <option
                    v-for="r in sourceOptions"
                    :key="r.id"
                    :value="String(r.id)"
                  >
                    {{ r.businessNo }} · {{ r.partnerName }} · 未结
                    {{ amount(outstanding(r), r.currency) }}
                  </option>
                </select></label
              >
              <div class="process-link-row receivable-actions"><span>新增客户应收款会同步进入财务管理的应收台账，并自动选中用于本次融资。</span></div>
              <div v-if="unavailableReceivableCount" class="form-hint">
                另有 {{ unavailableReceivableCount }} 笔应收款已进入融资申请或已完成放款，为避免重复融资，未列入本次可选业务。
                <button class="text-button trace-jump" @click="openModule('/financing', { tab: 'applications' })">查看融资申请与进度</button>
              </div>
              <div v-if="payable" class="process-facts">
                <span
                  >往来方 <b>{{ payable.partnerName }}</b></span
                >
                <span
                  >到期日 <b>{{ payable.dueDate }}</b></span
                >
                <span
                  >未结余额
                  <b>{{
                    amount(outstanding(payable), payable.currency)
                  }}</b></span
                >
                <span
                  >原始单据 <b>{{ payable.businessNo }}</b></span
                >
              </div>
              <div v-if="payable" class="process-link-row">
                <button
                  class="text-button trace-jump"
                  :title="
                    '财务管理 ＞ 收支与往来：定位 ' +
                    payable.businessNo +
                    '\n融资管理 ＞ 融资需求：本债权的关联需求与申请'
                  "
                  @click="openLedger(payable.businessNo)"
                >
                  在财务台账定位 {{ payable.businessNo }}
                </button>
              </div>
              <label v-if="payable" class="process-check">
                <input type="checkbox" v-model="record.sourceReviewed" />
                我已核对合同、发票、履约证明、应收余额及回款安排
              </label>
            </section>

            <section
              v-if="payable && record.sourceReviewed"
              class="process-substage"
            >
              <h4>2. 形成并评估融资需求</h4>
              <template v-if="!need">
                <p>
                  将以
                  {{
                    payable.businessNo
                  }}
                  的未结余额建立本次融资需求；已放款的历史申请不能重复用于该债权。
                </p>
                <button :disabled="!canAct" @click="createNeed">
                  生成关联融资需求
                </button>
              </template>
              <template v-else>
                <div class="process-facts">
                  <span
                    >融资需求 <b>{{ need.needNo }}</b></span
                  >
                  <span
                    >金额 <b>{{ money(need.amount) }}</b></span
                  >
                  <span
                    >当前状态 <b>{{ statusLabel(need.status) }}</b></span
                  >
                  <span
                    >来源
                    <b>{{
                      need.sourceBusinessNo || payable.businessNo
                    }}</b></span
                  >
                </div>
                <div class="process-link-row">
                  <button
                    class="text-button trace-jump"
                    :title="
                      '融资管理 ＞ 融资需求：' +
                      need.needNo +
                      '\n财务管理 ＞ 收支与往来：' +
                      (need.sourceBusinessNo || payable.businessNo)
                    "
                    @click="openNeedPage"
                  >
                    查看融资需求与来源业务
                  </button>
                </div>
                <div class="process-actions">
                  <button
                    v-if="need.status === 'DRAFT'"
                    :disabled="!canAct"
                    @click="needAction('submit')"
                  >
                    提交需求进入评估
                  </button>
                  <button
                    v-if="
                      !evaluation?.matches?.length &&
                      ['SUBMITTED', 'MATCHED', 'NO_MATCH'].includes(need.status)
                    "
                    class="secondary"
                    :disabled="!isAdmin || !canAct"
                    @click="needAction('evaluate')"
                  >
                    管理员执行准入评估
                  </button>
                </div>
                <p
                  v-if="
                    !isAdmin &&
                    need.status !== 'DRAFT' &&
                    !evaluation?.matches?.length
                  "
                  class="table-note"
                >
                  准入评估需要企业管理员完成；评估结果生成后会自动刷新到本环节。
                </p>
              </template>
            </section>

            <section
              v-if="need && evaluation?.matches?.length"
              class="process-substage"
            >
              <h4>3. 选择方案并提交融资申请</h4>
              <div
                v-for="m in evaluation.matches"
                :key="m.id"
                class="process-item"
              >
                <b
                  >{{ m.productName }} ·
                  {{ m.eligible ? "可申请" : "未通过" }}</b
                >
                <p>
                  {{ m.institutionName }} · 参考评分 {{ m.matchScore || "—" }} ·
                  {{
                    m.eligible
                      ? "参考年化 " +
                        (Number(m.estimatedAnnualCost || 0) * 100).toFixed(2) +
                        "%"
                      : m.rejectedReason
                  }}
                </p>
              </div>
              <label v-if="!application"
                >选择通过准入的方案<select
                  v-model="record.productId"
                  @change="chooseProduct"
                >
                  <option value="">请选择</option>
                  <option
                    v-for="m in evaluation.matches.filter((x) => x.eligible)"
                    :key="m.id"
                    :value="String(m.productId)"
                  >
                    {{ m.productName }} · {{ m.institutionName }} · 评分
                    {{ m.matchScore }}
                  </option>
                </select></label
              >
              <div v-if="productTerms" class="process-item">
                <b>产品材料与规则</b>
                <p>{{ productTerms.product?.requiredMaterials }}</p>
                <p>{{ productTerms.logic }}</p>
              </div>
              <template v-if="!application">
                <label v-if="record.productId" class="process-check"
                  ><input
                    type="checkbox"
                    v-model="confirmAction"
                  />已按产品清单核对材料、用途、还款来源和条款</label
                >
                <button
                  :disabled="!canAct || !record.productId || !confirmAction"
                  @click="apply"
                >
                  提交融资申请，等待管理员批准
                </button>
              </template>
              <template v-else>
                <p>
                  <b>申请 {{ application.applicationNo }}</b> ·
                  {{
                    statusLabel(application.status)
                  }}。本申请已与需求和应收债权绑定。
                </p>
                <button
                  class="text-button trace-jump"
                  :title="
                    '融资管理 ＞ 申请与进度：' +
                    application.applicationNo +
                    '\n财务管理 ＞ 收支与往来：放款后出现收入流水'
                  "
                  @click="openApplicationPage"
                >
                  查看申请进度与数据流向
                </button>
              </template>
              <p
                v-if="historicalApps.length && !application"
                class="table-note"
              >
                已放款、已拒绝或已关闭的历史申请不会作为本次申请继续项；它们只保留为可查询记录，不能再次占用同一笔应收债权。
              </p>
            </section>
          </article>

          <article
            v-if="current.key === 'source' && kind !== 'receivable'"
            class="panel process-form"
          >
            <template v-if="['payment', 'receivable'].includes(kind)"
              ><h3>本次办理单据</h3>
              <label
                >选择{{ kind === "payment" ? "应付款" : "应收款"
                }}<select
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
              <div v-if="payable" class="process-facts">
                <span
                  >往来方 <b>{{ payable.partnerName }}</b></span
                ><span
                  >到期日 <b>{{ payable.dueDate }}</b></span
                ><span
                  >单据币种
                  <b>{{ sourceCurrency || "未返回币种，需重启后端" }}</b></span
                ><span
                  >未结余额
                  <b>{{
                    amount(outstanding(payable), payable.currency)
                  }}</b></span
                >
              </div>
              <div v-if="payable" class="process-link-row">
                <button
                  class="text-button trace-jump"
                  :title="
                    '财务管理 ＞ 收支与往来：定位 ' +
                    payable.businessNo +
                    '\n融资管理 ＞ 融资需求：可查看或生成关联需求'
                  "
                  @click="openLedger(payable.businessNo)"
                >
                  在财务台账定位 {{ payable.businessNo }}
                </button>
                <button
                  v-if="kind === 'payment'"
                  class="text-button trace-jump"
                  :title="
                    '支付风控 ＞ 支付订单：带入应付款 ' +
                    payable.businessNo +
                    '\n创建订单后在订单列表显示为“已创建”；提交订单后进入“待支付”。'
                  "
                  @click="openPaymentForPayable"
                >
                  在支付订单创建待付款
                </button>
                <button
                  v-if="kind === 'payment' && matchedPayableOrders.length"
                  class="text-button trace-jump"
                  :title="
                    '支付风控 ＞ 支付订单：已关联 ' +
                    matchedPayableOrders.length +
                    ' 笔订单，可继续提交、支付或查看状态。'
                  "
                  @click="
                    openModule('/payment', {
                      tab: 'orders',
                      orderNo: matchedPayableOrders[0].orderNo,
                    })
                  "
                >
                  查看关联支付订单（{{ matchedPayableOrders.length }}）
                </button>
                <button
                  v-if="kind === 'receivable'"
                  class="text-button trace-jump"
                  title="融资管理 ＞ 融资需求：查看该应收债权形成的融资需求和申请进度"
                  @click="openModule('/financing', { tab: 'needs' })"
                >
                  查看关联融资需求
                </button>
              </div>
              <p v-if="kind === 'payment' && payable" class="table-note">
                应付款是财务管理中的债务记录；待支付订单是支付风控中的执行记录。点击“在支付订单创建待付款”会带入同一笔应付款，订单提交后才会在支付订单列表显示为“待支付”。
              </p>
              <label v-if="kind === 'payment'"
                >本次付款金额（{{ sourceCurrency }}）<input
                  v-model="record.amount"
                  type="number"
                  min="0.01"
                  step="0.01"
                  :max="outstanding(payable)"
                  :disabled="!!record.orderId"
              /></label>
              <template v-if="kind === 'payment' && !order">
                <h4>付款订单与经办信息</h4>
                <p class="table-note">经办信息随本次办理记录和回执保存，用于管理员核验；不作为收款账户信息。</p>
                <div class="process-form-grid">
                  <label>经办人姓名<input v-model="record.operatorName" maxlength="50" placeholder="请输入姓名" required /></label>
                  <label>联系电话<input v-model="record.operatorPhone" maxlength="30" placeholder="请输入联系电话" required /></label>
                  <label>所属部门<input v-model="record.operatorDepartment" maxlength="80" placeholder="例如：财务部" required /></label>
                  <label>付款用途<input v-model="record.purpose" maxlength="200" required /></label>
                  <label>支付方式<select v-model="record.methodId"><option value="">由系统按币种与限额选择</option><option v-for="m in data.methods" :key="m.id" :value="String(m.id)">{{ m.methodName }} · {{ m.channelName }}</option></select></label>
                </div>
                <label class="process-check"><input type="checkbox" v-model="confirmAction" />确认经办信息、收款方、币种、金额与付款依据一致</label>
                <button :disabled="!canAct || !confirmAction || !record.sourceReviewed || !sourceCurrency" @click="createOrder">创建并确认付款订单</button>
                <details>
                  <summary>继续已有订单，避免重复建单</summary>
                  <label>已加载且关联同一应付款的订单<select v-model="record.orderId"><option value="">请选择</option><option v-for="o in matchedOrders.filter((x) => x.payableNo === payable?.businessNo && !['CLOSED', 'FAILED'].includes(x.status))" :key="o.id" :value="String(o.id)">{{ o.orderNo }} · {{ statusLabel(o.status) }} · {{ o.amount }}</option></select></label>
                  <button class="secondary" :disabled="!record.orderId || !canAct" @click="adoptOrder">载入已有订单</button>
                </details>
              </template>
              <p v-else-if="kind === 'payment'">已关联付款订单 {{ order.orderNo }} · {{ statusLabel(order.status) }}。请确认信息无误后进入提交付款步骤。</p>
              <p>
                部分付款会保留剩余应付，不会把整笔负债视为结清。若未结余额已变化且不足以覆盖待付金额，请暂停付款，在支付模块核查原指令，不要另行重复付款。
              </p></template
            >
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
                >继续本账号已有认购<select v-model="record.investmentId">
                  <option value="">不继续已有认购</option>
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
            <label v-if="kind !== 'equity'" class="process-check"
              ><input
                type="checkbox"
                v-model="record.sourceReviewed"
              />我已按业务原始资料核对本次办理依据（个人声明，不等于系统认证）</label
            >
          </article>

          <template v-if="kind === 'payment'">
            <article
              v-if="current.key === 'funding'"
              class="panel process-form"
            >
              <h3>本次资金安排：{{ sourceCurrency }} {{ record.amount }}</h3>
              <label
                >资金方式<select
                  v-model="record.funding"
                  :disabled="!!record.orderId"
                  @change="
                    record.termsReviewed = false;
                    record.fundingId = '';
                  "
                >
                  <option value="own">自有资金</option>
                  <option
                    value="financing"
                    :disabled="sourceCurrency !== 'CNY'"
                  >
                    已放款融资资金（人民币）
                  </option>
                </select></label
              ><label v-if="record.funding === 'financing'"
                >选择资金来源<select
                  v-model="record.fundingId"
                  :disabled="!!record.orderId"
                >
                  <option value="">请选择</option>
                  <option
                    v-for="s in data.sources"
                    :key="s.id"
                    :value="String(s.id)"
                  >
                    {{ s.applicationNo }} · 可用 {{ money(s.availableAmount) }}
                  </option>
                  <option
                    v-if="
                      record.orderId &&
                      !data.sources.some(
                        (x) => String(x.id) === record.fundingId,
                      )
                    "
                    :value="record.fundingId"
                  >
                    已关联融资 #{{ record.fundingId }}（以订单为准）
                  </option>
                </select></label
              ><label v-else-if="!record.orderId" class="process-check"
                ><input
                  type="checkbox"
                  v-model="record.termsReviewed"
                />我已核对银行可用余额和本次付款安排；系统未自动核验自有资金余额</label
              >
              <p v-if="record.orderId">
                已有关联订单，资金方式从订单恢复，不能在向导中改写。
              </p>
              <p
                v-if="
                  record.funding === 'financing' &&
                  !fundingSource &&
                  !record.orderId
                "
                class="form-error"
              >
                没有选中可用融资来源。可以先办理融资，放款后回到本步骤选择；无需重新录入应付款。
              </p>
              <button
                class="secondary"
                @click="router.push('/business-process/cashflow')"
              >
                先办理现金缺口融资
              </button>
            </article>
            <article v-if="current.key === 'order'" class="panel process-form">
              <h3>付款指令核对</h3>
              <div class="process-facts">
                <span
                  >应付款 <b>{{ payable?.businessNo }}</b></span
                ><span
                  >收款方 <b>{{ payable?.partnerName }}</b></span
                ><span
                  >本次金额
                  <b>{{ sourceCurrency }} {{ record.amount }}</b></span
                ><span
                  >资金方式
                  <b>{{
                    record.funding === "own"
                      ? "自有资金"
                      : "融资 #" + record.fundingId
                  }}</b></span
                >
              </div>
              <template v-if="!order"
                ><form @submit.prevent="createOrder">
                  <label
                    >付款用途<input
                      v-model="record.purpose"
                      required
                      maxlength="200" /></label
                  ><label
                    >支付方式<select v-model="record.methodId">
                      <option value="">由系统按币种与限额选择</option>
                      <option
                        v-for="m in data.methods"
                        :key="m.id"
                        :value="String(m.id)"
                      >
                        {{ m.methodName }} · {{ m.channelName }}
                      </option>
                    </select></label
                  ><label class="process-check"
                    ><input
                      type="checkbox"
                      v-model="confirmAction"
                    />确认收款方、币种、金额与付款依据一致，保存支付草稿</label
                  ><button
                    :disabled="!canAct || !confirmAction || !sourceCurrency"
                  >
                    创建本笔支付订单
                  </button>
                </form>
                <details>
                  <summary>继续已有订单，避免重复建单</summary>
                  <label
                    >已加载且关联同一应付款的订单<select
                      v-model="record.orderId"
                    >
                      <option value="">请选择</option>
                      <option
                        v-for="o in matchedOrders.filter(
                          (x) =>
                            x.payableNo === payable?.businessNo &&
                            !['CLOSED', 'FAILED'].includes(x.status),
                        )"
                        :key="o.id"
                        :value="String(o.id)"
                      >
                        {{ o.orderNo }} · {{ statusLabel(o.status) }} ·
                        {{ o.amount }}
                      </option>
                    </select></label
                  ><button
                    class="secondary"
                    :disabled="!record.orderId || !canAct"
                    @click="adoptOrder"
                  >
                    载入并核对订单
                  </button>
                </details></template
              >
              <p v-else>
                订单 {{ order.orderNo }} ·
                {{
                  statusLabel(order.status)
                }}。本次办理已绑定此订单，后续按同一编号追踪。
              </p>
              <div v-if="order">
                <h4>付款前风险核验</h4>
                <p v-if="!trace.risks?.length">
                  系统当前未生成本订单风险提示；仍须按合同和付款制度核实。该结果不等于外部反欺诈核验。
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
                  <template v-if="['OPEN', 'REVIEWING'].includes(r.status)"
                    ><label class="process-check"
                      ><input
                        type="checkbox"
                        v-model="confirmAction"
                      />管理员已按原始单据核实风险原因和付款必要性</label
                    ><button
                      class="secondary"
                      :disabled="!isAdmin || !canAct || !confirmAction"
                      @click="resolveRisk(r, 'release')"
                    >
                      记录核验放行，继续办理</button
                    ><button
                      class="secondary"
                      :disabled="!isAdmin || !canAct || !confirmAction"
                      @click="resolveRisk(r, 'freeze')"
                    >
                      记录冻结，转异常处理
                    </button></template
                  >
                  <p
                    v-if="['FREEZE', 'REJECT'].includes(r.disposition)"
                    class="form-error"
                  >
                    已转异常处理，不能在向导中继续付款。该标记不等于银行冻结或退款。
                  </p>
                </div>
              </div>
            </article>
            <article v-if="current.key === 'pay'" class="panel process-form">
              <h3>{{ order?.orderNo }} · {{ statusLabel(order?.status) }}</h3>
              <p>
                当前付款确认会写入平台支付状态并等待回执核验；不会直接代表银行或支付机构已完成真实扣款。
              </p>
              <button
                v-if="order?.status === 'CREATED'"
                :disabled="!canAct"
                @click="submitOrder"
              >
                提交支付指令</button
              ><button
                v-if="['SUBMITTED', 'PAYING'].includes(order?.status)"
                :disabled="!canAct"
                @click="openCheckout"
              >
                {{ checkout ? "恢复当前收银台" : "打开收银台" }}
              </button>
              <div
                v-if="checkout && order?.status === 'PAYING'"
                class="process-checkout"
              >
                <h3>模拟收银台</h3>
                <p>
                  订单：{{ order.orderNo }} · {{ order.currency }}
                  {{ order.amount }}
                </p>
                <p>
                  会话：{{
                    checkout.checkoutNo
                  }}。有效期内继续使用；过期后需重新打开。
                </p>
                <label class="process-check"
                  ><input
                    type="checkbox"
                    v-model="confirmAction"
                  />我确认本次仅执行模拟付款，并提交给管理员核验</label
                ><button
                  :disabled="!canAct || !confirmAction"
                  @click="confirmCheckout"
                >
                  确认模拟付款并提交核验
                </button>
              </div>
              <p v-if="nextReady">付款确认已收到，下一步由管理员核验。</p>
            </article>
            <article v-if="current.key === 'admin'" class="panel process-form">
              <h3>等待管理员在支付订单中确认入账</h3>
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
              <template v-if="order?.status === 'PAYMENT_REVIEW'">
                <p>付款已提交，正在等待企业管理员确认。为避免经办人与审批混在同一页面，此处只展示状态，不提供确认按钮。</p>
                <button :disabled="!canAct" @click="openPaymentPage">前往支付订单进行管理员确认</button>
              </template>
              <p v-else-if="order?.status === 'SUCCESS'">管理员已确认入账，财务应付款和支出流水已同步更新。</p>
              <p
                v-if="['FAILED', 'CLOSED'].includes(order?.status)"
                class="form-error"
              >
                该订单已驳回或关闭，不能跳过继续。核实原因后从“办理另一笔”重新安排，原订单保留。
              </p>
              <p v-if="paymentComplete(trace)">
                成功交易与关联财务支出均已查到，可以进入对账收尾。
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
                    v-for="n in data.needs.filter(
                      (x) =>
                        kind !== 'receivable' ||
                        (x.sourceBusinessType === 'RECEIVABLE' &&
                          String(x.sourceBusinessId) ===
                            String(record.sourceId)),
                    )"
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
              <div v-if="need" class="process-link-row">
                <button
                  class="text-button trace-jump"
                  :title="
                    '融资管理 ＞ 融资需求：' +
                    need.needNo +
                    '\n财务管理 ＞ 收支与往来：查看来源业务与后续放款流水'
                  "
                  @click="openModule('/financing', { tab: 'needs' })"
                >
                  在融资需求中查看 {{ need.needNo }}
                </button>
                <button
                  v-if="need.sourceBusinessNo || payable"
                  class="text-button trace-jump"
                  title="财务管理 ＞ 收支与往来：定位本需求关联的原始应收、应付或现金流依据"
                  @click="
                    openLedger(need.sourceBusinessNo || payable?.businessNo)
                  "
                >
                  查看原始财务业务
                </button>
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
                <form @submit.prevent="createNeed">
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
                  <button
                    :disabled="
                      !canAct ||
                      (kind === 'cashflow' &&
                        !record.manual &&
                        !data.recommendation.hasFundingGap)
                    "
                  >
                    {{
                      kind === "receivable"
                        ? "生成应收关联融资需求"
                        : "保存或载入融资需求"
                    }}
                  </button>
                </form></template
              >
            </article>
            <article
              v-if="kind !== 'receivable' && current.key === 'evaluate'"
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
            <article
              v-if="kind !== 'receivable' && current.key === 'apply'"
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
                ><button
                  :disabled="!canAct || !record.productId || !confirmAction"
                  @click="apply"
                >
                  提交本次融资申请
                </button></template
              >
              <p v-else>
                申请 {{ application.applicationNo }} ·
                {{ statusLabel(application.status) }}。{{
                  application.reviewComment
                }}
              </p>
              <div v-if="application" class="process-link-row">
                <button
                  class="text-button trace-jump"
                  :title="
                    '融资管理 ＞ 申请与进度：' +
                    application.applicationNo +
                    '\n鼠标停留或点击均可查看本申请在财务、支付模块的后续流向。'
                  "
                  @click="openApplicationPage"
                >
                  查看申请时间线与数据流向
                </button>
              </div>
              <p v-if="application?.status === 'REJECTED'" class="form-error">
                该申请被拒绝，不能进入放款。可选择其他方案重新申请，或继续其他申请；旧记录不会删除。
              </p>
            </article>
            <article v-if="current.key === 'approval'" class="panel process-form">
              <h3>等待管理员处理 · {{ application?.applicationNo || '尚未提交申请' }}</h3>
              <p>企业管理员在“融资管理 → 申请与进度”中核验材料并直接批准或拒绝申请。本页只跟踪处理结果，不提供批准或拒绝操作。</p>
              <p v-if="application" role="status">当前申请状态：<b>{{ statusLabel(application.status) }}</b></p>
              <p v-if="application?.reviewComment">最近处理意见：{{application.reviewComment}}</p>
              <p v-if="application?.status === 'SUPPLEMENT'" class="form-hint">请根据补件意见补充资料后，由管理员再次批准或拒绝。</p>
              <p v-if="['REJECTED','CLOSED'].includes(application?.status)" class="form-error">本申请已拒绝或关闭，不能继续放款。请核对原因后另行办理。</p>
              <p v-else-if="nextReady" class="form-hint">本环节处理结果已确认，可以进入下一步。批准不代表资金已经到账。</p>
              <p v-else class="form-hint">尚未达到本环节完成条件，不能跳过。管理员处理后，请刷新办理状态。</p>
              <div class="process-actions">
                <button v-if="isAdmin && application" class="primary" :disabled="!canAct" @click="openApplicationPage">前往融资管理处理本申请</button>
                <button v-else-if="application" class="secondary" @click="openApplicationPage">查看申请进度</button>
                <button class="secondary" :disabled="!canAct" @click="load">{{loading?'正在核对…':'刷新审批结果'}}</button>
              </div>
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
                ><button
                  :disabled="
                    !isAdmin ||
                    !canAct ||
                    !confirmAction ||
                    !record.disbursementNote.trim()
                  "
                  @click="advance('disburse')"
                >
                  确认系统放款并入账
                </button></template
              >
              <p v-if="application?.status === 'DISBURSED'">
                系统已记录放款。关联财务流水
                {{
                  trace.cash?.map((x) => x.transactionNo).join("、") ||
                  "尚未查到，请刷新核查"
                }}。
              </p>
            </article>
            <article
              v-if="kind === 'cashflow' && current.key === 'payment'"
              class="panel process-form"
            >
              <h3>使用放款资金安排付款</h3>
              <p>
                这一步将已放款的融资资金带入支付风控：选择应付款、创建订单、完成管理员复核后，系统才会生成支付交易、财务支出、自动对账和风险记录。
              </p>
              <div class="process-facts">
                <span
                  >融资申请
                  <b :title="traceHint()">{{
                    application?.applicationNo
                  }}</b></span
                ><span
                  >已放款金额 <b>{{ money(application?.applyAmount) }}</b></span
                ><span
                  >放款财务流水
                  <b :title="traceHint(receiptCash[0])">{{
                    receiptCash.map((x) => x.transactionNo).join("、") ||
                    "待核验"
                  }}</b></span
                ><span
                  >已使用金额
                  <b>{{
                    money(
                      (trace.fundedPayments || []).reduce(
                        (sum, p) => sum + Number(p.allocationAmount || 0),
                        0,
                      ),
                    )
                  }}</b></span
                >
              </div>
              <template v-if="!(trace.fundedPayments || []).length"
                ><p>
                  尚未使用本笔放款创建付款订单。请进入应付款结算，系统会预选本申请作为付款资金来源。
                </p>
                <button
                  :disabled="!application"
                  @click="
                    router.push({
                      path: '/business-process/payment',
                      query: {
                        step: 'source',
                        fundingApplicationId: application.id,
                        returnFlow: 'cashflow',
                      },
                    })
                  "
                >
                  使用该笔放款办理应付款
                </button></template
              ><template v-else
                ><div
                  v-for="p in trace.fundedPayments"
                  :key="p.id"
                  class="process-item"
                >
                  <b :title="traceHint()"
                    >支付订单：{{ p.orderNo }} · {{ statusLabel(p.status) }} ·
                    {{ money(p.amount) }}</b
                  >
                  <p>
                    支付交易：{{
                      p.paymentTransactionNo || "尚未确认"
                    }}；财务支出：{{
                      p.cashTransactionNo || "尚未入账"
                    }}；待处理对账差异
                    {{ p.openDifferenceCount || 0 }} 项，待处理风险
                    {{ p.openRiskCount || 0 }} 项。
                  </p>
                  <div class="process-actions">
                    <button
                      class="secondary"
                      @click="
                        openModule('/payment', {
                          tab: 'orders',
                          orderNo: p.orderNo,
                        })
                      "
                    >
                      查看支付订单</button
                    ><button
                      class="secondary"
                      @click="
                        openModule('/payment', {
                          tab: 'reconciliation',
                          orderNo: p.orderNo,
                        })
                      "
                    >
                      查看自动对账</button
                    ><button
                      class="secondary"
                      @click="
                        openModule('/finance', {
                          tab: 'data',
                          transaction: p.cashTransactionNo || '',
                        })
                      "
                    >
                      查看财务支出
                    </button>
                  </div>
                </div>
                <p
                  v-if="
                    (trace.fundedPayments || []).some(
                      (p) => p.status === 'SUCCESS' && p.cashTransactionNo,
                    )
                  "
                >
                  已查到成功付款与财务支出，可以进入办理回执。
                </p></template
              >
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
              <label
                >本次认购金额<input
                  v-model="record.amount"
                  type="number"
                  :min="event?.minInvestment"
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
                }}%。投资人资格与虚拟资金余额由提交接口再次校验。
              </p>
              <label class="process-check"
                ><input
                  type="checkbox"
                  v-model="record.termsReviewed"
                />已核对协议、认购金额与股权安排；这是个人核对声明，不是在线法律签署</label
              >
            </article>
            <article v-if="current.key === 'invest'" class="panel process-form">
              <h3>认购确认</h3>
              <p>{{ event?.eventName }} · 本次 {{ money(record.amount) }}</p>
              <template v-if="!investmentRecord"
                ><label class="process-check"
                  ><input
                    type="checkbox"
                    v-model="confirmAction"
                  />我明确知道本次扣减虚拟投资资金，系统将立即确认认购并生成财务收入，不代表真实银行到账</label
                ><button
                  :disabled="
                    !canAct ||
                    !confirmAction ||
                    !gate('terms') ||
                    !validEquity(event)
                  "
                  @click="invest"
                >
                  确认本次模拟认购
                </button>
                <details v-if="trace.investments?.length">
                  <summary>继续本账号已有认购，避免重复提交</summary>
                  <select v-model="record.investmentId">
                    <option value="">请选择本次认购</option>
                    <option
                      v-for="i in trace.investments"
                      :key="i.id"
                      :value="String(i.id)"
                    >
                      认购 #{{ i.id }} · {{ money(i.amount) }} ·
                      {{ statusLabel(i.status) }}
                    </option>
                  </select>
                </details></template
              >
              <p v-else>
                认购 #{{ investmentRecord.id }} ·
                {{ statusLabel(investmentRecord.status) }} ·
                {{ money(investmentRecord.amount) }}。关联流水
                {{
                  investmentCash.map((x) => x.transactionNo).join("、") ||
                  "尚未查到"
                }}。
              </p>
            </article>
          </template>

          <article v-if="false" class="panel cross-module-flow">
            <p class="eyebrow">跨模块数据流</p>
            <h3>本笔融资资金在平台中的流向</h3>
            <p>
              将鼠标停留在任意带单号的节点上，可查看该数据还出现在哪些模块；点击节点可直接定位。
            </p>
            <div class="cross-module-route">
              <button
                :title="traceHint(receiptCash[0])"
                @click="
                  openModule('/finance', {
                    tab: 'data',
                    transaction: receiptCash[0]?.transactionNo || '',
                  })
                "
              >
                <small>财务管理 / 收支与往来</small
                ><b>{{
                  receiptCash[0]?.transactionNo || "放款财务流水"
                }}</b></button
              ><i>→</i
              ><button
                :title="traceHint()"
                @click="
                  openModule('/financing', {
                    tab: 'applications',
                    applicationNo: application?.applicationNo || '',
                  })
                "
              >
                <small>融资管理 / 申请与进度</small
                ><b>{{ application?.applicationNo || "融资申请" }}</b></button
              ><i>→</i
              ><button
                :title="traceHint()"
                @click="
                  router.push({
                    path: '/business-process/payment',
                    query: {
                      step: 'source',
                      fundingApplicationId: application?.id,
                      returnFlow: 'cashflow',
                    },
                  })
                "
              >
                <small>支付风控 / 支付订单</small
                ><b>{{
                  (trace.fundedPayments || [])[0]?.orderNo || "使用放款办理付款"
                }}</b></button
              ><i>→</i
              ><button
                :title="traceHint()"
                @click="
                  openModule('/payment', {
                    tab: 'reconciliation',
                    orderNo: (trace.fundedPayments || [])[0]?.orderNo || '',
                  })
                "
              >
                <small>支付风控 / 自动对账</small
                ><b>{{
                  (trace.fundedPayments || [])[0]?.paymentTransactionNo ||
                  "付款后自动对账"
                }}</b></button
              ><i>→</i
              ><button
                :title="traceHint()"
                @click="openModule('/finance', { tab: 'report' })"
              >
                <small>财务管理 / 报表与预测</small><b>现金流、风险扫描</b>
              </button>
            </div>
          </article>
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
            <div
              v-if="finance && financeComplete(trace)"
              class="receipt-flow-strip"
            >
              <span :title="traceHint(receiptCash[0])"
                >财务入账：{{ receiptCash[0]?.transactionNo || "待核验" }}</span
              ><i>→</i>
              <span :title="traceHint()"
                >融资申请：{{ application?.applicationNo }}</span
              ><i>→</i>
              <span :title="traceHint()"
                >支付订单：{{
                  (trace.fundedPayments || [])[0]?.orderNo || "待安排"
                }}</span
              ><i>→</i>
              <span :title="traceHint()">自动对账与风险扫描</span>
            </div>
            <p v-if="investmentRecord">
              认购：#{{ investmentRecord.id }} ·
              {{ money(investmentRecord.amount) }} ·
              {{ investmentRecord.equityPercent }}%
            </p>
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
            <div class="process-actions">
              <button class="secondary" @click="exportReceipt">
                导出本次办理回执（TXT）</button
              ><button
                v-if="finance && financeComplete(trace)"
                @click="
                  openModule('/financing', {
                    tab: 'applications',
                    applicationNo: application?.applicationNo || '',
                  })
                "
              >
                在融资管理查看该申请</button
              ><button
                v-if="finance && financeComplete(trace)"
                @click="
                  router.push({
                    path: '/business-process/payment',
                    query: {
                      step: 'source',
                      fundingApplicationId: application?.id,
                      returnFlow: 'cashflow',
                    },
                  })
                "
              >
                使用该笔放款办理应付款</button
              ><button
                class="secondary"
                @click="
                  openModule('/finance', {
                    tab: 'data',
                    transaction: receiptCash[0]?.transactionNo || '',
                  })
                "
              >
                核对关联财务流水</button
              ><button
                class="secondary"
                @click="openModule('/finance', { tab: 'report' })"
              >
                进入报表与预测</button
              ><button
                v-if="kind === 'payment'"
                class="secondary"
                @click="
                  openModule('/payment', {
                    tab: 'risk',
                    orderNo: order?.orderNo || '',
                  })
                "
              >
                进入支付风控处理异常
              </button>
            </div>
            <p>
              报表、预测与风险分析是入账后的后续管理，不以“已打开报表页面”作为本笔业务完成证据。
            </p>
          </article>
        </template>
        <footer class="process-footer">
          <button
            class="secondary"
            :disabled="index === 0 || busy || loading"
            @click="changeStep(index - 1)"
          >
            上一步</button
          ><span :class="{ 'process-pending': !nextReady }">{{
            loaded && nextReady
              ? "本步骤条件已满足，可以进入下一步"
              : incompleteReason()
          }}</span
          ><button
            v-if="index < definition.steps.length - 1"
            :disabled="busy || loading"
            @click="nextStep"
          >
            {{
              nextReady
                ? "下一步：" + definition.steps[index + 1].title
                : "查看未完成项"
            }}</button
          ><button v-else :disabled="busy || loading" @click="finishFlow">
            核对完成，导出办理回执
          </button>
        </footer>
      </div>
    </div>
    <div
      v-if="showCustomReceivable"
      class="checkout-mask"
      @click.self="closeCustomReceivable"
    >
      <article class="checkout-dialog custom-receivable-dialog" role="dialog" aria-modal="true" aria-label="新增客户应收款">
        <button class="checkout-close" type="button" @click="closeCustomReceivable">×</button>
        <h2>新增客户应收款</h2>
        <p>该记录会立即进入财务管理的应收台账，并作为本次应收账款融资的可选债权。</p>
        <form class="process-form-grid" @submit.prevent="createCustomReceivable">
          <label>客户名称<input v-model="customReceivable.partnerName" maxlength="160" placeholder="请输入客户或付款方名称" required /></label>
          <label>应收金额<input v-model="customReceivable.amount" type="number" min="0.01" step="0.01" placeholder="例如：120000" required /></label>
          <label>业务发生日期<input v-model="customReceivable.occurrenceDate" type="date" required /></label>
          <label>预计到期日<input v-model="customReceivable.dueDate" type="date" required /></label>
          <label>币种<select v-model="customReceivable.currency"><option value="CNY">人民币 CNY</option><option value="USD">美元 USD</option><option value="EUR">欧元 EUR</option><option value="HKD">港币 HKD</option></select></label>
          <label>业务说明<input v-model="customReceivable.remark" maxlength="255" placeholder="例如：软件实施项目阶段验收款" /></label>
          <div class="custom-receivable-actions"><button type="button" class="secondary" @click="closeCustomReceivable">取消</button><button type="submit" :disabled="busy">{{ busy ? "保存中…" : "保存并用于本次融资" }}</button></div>
        </form>
      </article>
    </div>
  </section>
</template>
