const step = (key, title, purpose, role, materials, done) => ({
  key,
  title,
  purpose,
  role,
  materials,
  done,
});
const financeSteps = [
  step(
    "need",
    "形成融资需求",
    "将本次资金用途、额度、期限和还款来源固定为一笔需求，避免申请与原业务脱节。",
    "业务经办人",
    ["资金用途说明", "预计用款日期", "还款来源与担保依据"],
    "已选定或保存一笔融资需求",
  ),
  step(
    "evaluate",
    "准入评估与方案选择",
    "先判断额度、期限、成本是否满足产品条件，再比较方案；规则评分不等于机构授信。",
    "企业管理员评估，经办人选择",
    ["本次融资需求", "产品条款及材料清单"],
    "需求已评估，已选择一项符合准入的产品",
  ),
  step(
    "apply",
    "提交融资申请",
    "将所选方案形成正式系统申请，后续审核、放款与财务入账均跟踪这一申请号。",
    "业务经办人",
    ["营业执照等产品要求材料（系统外核验）", "申请金额与用途"],
    "申请已提交并关联本次需求",
  ),
  step(
    "approval",
    "管理员批准申请",
    "管理员在同一操作中核验申请材料、授信条件和用途，并作出批准或拒绝决定。批准只是授信决定，不代表资金已经到账。",
    "企业管理员",
    ["合同、发票或回款依据", "审批依据或机构通知"],
    "申请已批准；被拒绝的申请不能进入放款",
  ),
  step(
    "disburse",
    "确认放款并核对入账",
    "只有核对到账依据后才确认放款；系统同步生成财务收入，不能把系统确认当作银行到账证明。",
    "企业管理员",
    ["放款通知", "收款账户及银行到账凭证"],
    "申请已放款，且查到关联财务流水",
  ),
  step(
    "receipt",
    "办理回执与后续安排",
    "展示本笔融资的原始业务、申请、操作记录和财务收入；可返回付款办理选择这笔资金。",
    "经办人核对",
    ["融资申请号", "财务流水号"],
    "回执中的申请与流水均来自同一笔业务",
  ),
];
const financingPaymentStep = step(
  "payment",
  "使用放款资金办理付款",
  "放款资金进入财务后，还需要选择一笔应付款发起支付。支付成功会形成支付交易、财务支出、自动对账和风险记录，完整体现资金从融资到使用的去向。",
  "财务经办人、企业管理员",
  ["已放款融资申请号", "关联应付款与付款用途", "支付确认及渠道回执"],
  "已使用本笔放款完成至少一笔付款，并查到支付交易与财务支出流水",
);
export const processDefinitions = {
  payment: {
    title: "应付款结算",
    summary: "付款订单确认 → 提交付款 → 管理员确认入账 → 对账、风险与回执",
    steps: [
      step(
        "source",
        "付款订单确认",
        "在同一环节选择并核对应付款、填写经办信息、确认收款方和金额，并创建关联支付订单；允许按未结余额部分付款。",
        "财务经办人",
        ["合同或采购订单", "发票或验收记录", "应付款台账", "经办人联系方式"],
        "已创建一笔与应付款、经办信息一致的支付订单",
      ),
      step(
        "pay",
        "提交付款",
        "提交支付订单并完成付款确认，系统将订单转入“待管理员确认”；此时尚未更新财务应付款余额。",
        "订单创建人或企业管理员",
        ["支付订单", "付款操作核对"],
        "订单进入待管理员确认或已成功状态",
      ),
      step(
        "admin",
        "管理员复核入账",
        "管理员在“支付风控 ＞ 支付订单”独立界面核验回执并确认入账；确认后才同步财务、更新应付款结算额并触发自动对账。",
        "企业管理员（支付订单界面）",
        ["渠道回执与验签结果", "银行扣款凭证（系统外核验）"],
        "订单成功，存在关联成功交易和财务支出流水",
      ),
      step(
        "close",
        "对账、风险与办理回执",
        "核对同一订单的对账明细、风险处置和应付款余额；部分付款只完成本笔，不将整张应付款标为结清。",
        "管理员处理异常，经办人归档",
        ["平台与渠道交易号", "财务支出流水", "剩余应付余额"],
        "本笔订单成功、已入账、存在对账记录且无未解决差异或未放行风险",
      ),
    ],
  },
  cashflow: {
    title: "现金缺口融资",
    summary: "财务缺口识别 → 融资申请与放款 → 付款使用 → 支付对账与风险核验",
    steps: [
      step(
        "source",
        "确认融资原因",
        "查看预测的现金缺口与安全垫，核对假设后再融资；没有缺口时可选择已有需求或填写有依据的手工需求。",
        "财务与业务经办人",
        ["收支计划", "预测假设", "资金用途"],
        "已确认融资依据，或选择一笔已有需求",
      ),
      ...financeSteps.slice(0, -1),
      financingPaymentStep,
      financeSteps.at(-1),
    ],
  },
  receivable: {
    title: "应收账款融资",
    summary:
      "债权核验、需求评估与申请提交 → 管理员批准 → 放款入账 → 回执",
    steps: [
      step(
        "intake",
        "债权核验、评估与申请提交",
        "在同一办理环节完成应收债权核验、生成关联融资需求、准入评估、方案选择和申请提交。每个操作都会保留结果；提交后才进入独立的审核、审批和放款环节。",
        "财务经办人",
        [
          "合同、发票及履约证明",
          "应收余额及债务人信息",
          "确权或回款安排",
          "产品材料清单",
        ],
        "已提交一笔与当前应收债权对应的融资申请",
      ),
      ...financeSteps.slice(3),
    ],
  },
  equity: {
    title: "股权认购与入账",
    summary: "选择融资轮次 → 核对条款与认购 → 系统认购 → 财务回执",
    steps: [
      step(
        "source",
        "选择股权融资项目",
        "确认本轮融资用途、募集余额、起投金额和截止日期；参与资格由系统现有投资人身份校验。",
        "已开通资格的投资人",
        ["项目说明", "投资人资格"],
        "已选择开放且在募集期间的项目",
      ),
      step(
        "terms",
        "核对投资条款",
        "核对出让比例、估值、募集用途与投资协议。页面勾选仅为经办核对，不代表法律签署或材料已上传。",
        "投资人",
        ["投资协议（系统外签署）", "认购金额及股权安排"],
        "认购额满足起投及剩余额度，已确认核对条款",
      ),
      step(
        "invest",
        "确认系统模拟认购",
        "当前系统扣减投资人虚拟资金，并立即生成确认的认购记录及财务收入，不包含真实银行转账或独立到账审批。",
        "投资人本人",
        ["认购金额", "虚拟投资资金余额"],
        "查到本账号本次已确认认购及其财务流水",
      ),
      step(
        "receipt",
        "认购与财务回执",
        "按本次认购 ID 展示金额、股权和财务流水；现实业务还需留存银行回单、股东名册及必要登记。",
        "投资人与财务人员",
        ["认购记录", "投资协议、银行回单等现实凭证"],
        "本次认购记录与财务流水一一对应",
      ),
    ],
  },
};
export const statusLabel = (v) =>
  ({
    DRAFT: "草稿",
    SUBMITTED: "已提交",
    MATCHED: "已匹配",
    NO_MATCH: "无可用方案",
    APPLIED: "已申请",
    SUPPLEMENT: "待补件",
    REVIEWING: "审核中",
    APPROVED: "已批准",
    REJECTED: "已拒绝",
    DISBURSED: "已放款",
    CREATED: "草稿订单",
    PAYING: "收银台处理中",
    PAYMENT_REVIEW: "待管理员确认",
    SUCCESS: "已成功",
    FAILED: "已驳回",
    CLOSED: "已关闭",
    OPEN: "待处理",
    PARTIAL: "部分结清",
    SETTLED: "已结清",
    CONFIRMED: "已确认",
  })[v] ||
  v ||
  "—";
export function outstanding(row) {
  return Math.max(
    0,
    Number(row?.totalAmount || 0) - Number(row?.settledAmount || 0),
  );
}
export function activeReceivable(row, type) {
  return (
    row?.businessType === type &&
    ["OPEN", "PARTIAL", "OVERDUE"].includes(row.status) &&
    outstanding(row) > 0
  );
}
export function paymentComplete(trace) {
  return (
    trace?.order?.status === "SUCCESS" &&
    trace.transactions?.some((x) => x.status === "SUCCESS") &&
    trace.cash?.length > 0
  );
}
export function unresolvedRisk(r) {
  return (
    ["OPEN", "REVIEWING"].includes(r.status) ||
    ["FREEZE", "REJECT"].includes(r.disposition)
  );
}
export function caseReconciled(trace) {
  return (
    paymentComplete(trace) &&
    trace.reconciliation?.length > 0 &&
    !trace.reconciliation.some((x) => x.status !== "RESOLVED") &&
    !(trace.risks || []).some(unresolvedRisk)
  );
}
export function validEquity(event, now = new Date()) {
  const day = [
    now.getFullYear(),
    String(now.getMonth() + 1).padStart(2, "0"),
    String(now.getDate()).padStart(2, "0"),
  ].join("-");
  return (
    event?.status === "OPEN" &&
    (!event.startDate || String(event.startDate).slice(0, 10) <= day) &&
    (!event.endDate || String(event.endDate).slice(0, 10) >= day)
  );
}
export function financeComplete(trace) {
  return trace?.application?.status === "DISBURSED" && trace.cash?.length > 0;
}

export function processStepGate(kind, key, state) {
  const {
    record,
    loaded,
    payable,
    order,
    need,
    evaluation,
    application,
    event,
    investmentRecord,
    investmentCash,
    fundingSource,
    sourceCurrency,
    trace,
  } = state;
  const finance = ["cashflow", "receivable"].includes(kind);

  if (!loaded) return false;
  if (kind === "payment") {
    if (key === "source")
      return (
        !!payable &&
        !!record.sourceReviewed &&
        !!record.operatorName?.trim() &&
        !!record.operatorPhone?.trim() &&
        !!record.operatorDepartment?.trim() &&
        +record.amount > 0 &&
        !!order &&
        String(order.payableId) === String(payable.id) &&
        !["CLOSED", "FAILED"].includes(order.status)
      );
    if (key === "pay")
      return ["PAYMENT_REVIEW", "SUCCESS"].includes(order?.status);
    if (key === "admin") return paymentComplete(trace);
    return caseReconciled(trace);
  }
  if (finance) {
    if (kind === "receivable" && key === "intake")
      return (
        !!application &&
        String(application.needId) === String(record.needId) &&
        !["REJECTED", "CLOSED"].includes(application.status)
      );
    if (key === "source")
      return (
        record.sourceReviewed &&
        (kind === "cashflow" ||
          activeReceivable(payable, "RECEIVABLE") ||
          (!!need && String(need.sourceBusinessId) === String(record.sourceId)))
      );
    if (key === "need")
      return (
        !!need &&
        (!!application ||
          !["CLOSED", "WITHDRAWN", "REJECTED"].includes(need.status)) &&
        (kind !== "receivable" ||
          (need.sourceBusinessType === "RECEIVABLE" &&
            String(need.sourceBusinessId) === String(record.sourceId)))
      );
    if (key === "evaluate")
      return (
        !!application ||
        !!evaluation?.matches?.some(
          (x) => x.eligible && String(x.productId) === String(record.productId),
        )
      );
    if (key === "apply")
      return (
        !!application &&
        String(application.needId) === String(record.needId) &&
        application.status !== "REJECTED"
      );
    if (key === "approval")
      return ["APPROVED", "DISBURSED"].includes(application?.status);
    if (kind === "cashflow" && key === "payment")
      return (
        financeComplete(trace) &&
        (trace?.fundedPayments || []).some(
          (x) => x.status === "SUCCESS" && x.cashTransactionNo,
        )
      );
    return financeComplete(trace);
  }
  if (key === "source")
    return !!event && (validEquity(event) || !!investmentRecord);
  if (key === "terms")
    return (
      !!investmentRecord ||
      (record.termsReviewed &&
        +record.amount >= Number(event?.minInvestment || 0) &&
        +record.amount > 0 &&
        +record.amount <=
          Math.max(
            0,
            Number(event?.targetAmount || 0) - Number(event?.raisedAmount || 0),
          ))
    );
  return (
    !!investmentRecord &&
    investmentRecord.status === "CONFIRMED" &&
    investmentCash.length > 0
  );
}
