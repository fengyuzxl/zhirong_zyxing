import assert from "node:assert/strict";
import { createServer } from "vite";
import { createSSRApp, h } from "vue";
import { createMemoryHistory, createRouter, RouterView } from "vue-router";
import { renderToString } from "vue/server-renderer";
import {
  processDefinitions,
  processStepGate,
  paymentComplete,
  caseReconciled,
  financeComplete,
  validEquity,
  outstanding,
} from "./src/processFlow.js";
let checked = 0;
function test(name, fn) {
  fn();
  checked++;
  console.log("PASS " + name);
}
const base = () => ({
  loaded: true,
  record: {
    sourceReviewed: true,
    amount: 40,
    funding: "own",
    termsReviewed: true,
    sourceId: "1",
  },
  payable: {
    id: 1,
    businessType: "PAYABLE",
    status: "OPEN",
    totalAmount: 100,
    settledAmount: 0,
  },
  sourceCurrency: "CNY",
  trace: {},
});
test("missing backend status never unlocks next step", () => {
  assert.equal(
    processStepGate("payment", "source", { ...base(), loaded: false }),
    false,
  );
});
test("partial payment permitted; excessive or zero payment blocked", () => {
  let s = base();
  assert.equal(processStepGate("payment", "source", s), true);
  s.record.amount = 101;
  assert.equal(processStepGate("payment", "source", s), false);
  s.record.amount = 0;
  assert.equal(processStepGate("payment", "source", s), false);
});
test("self-funded payment requires explicit bank-balance declaration", () => {
  let s = base();
  s.record.termsReviewed = false;
  assert.equal(processStepGate("payment", "funding", s), false);
});
test("financing funding requires sufficient amount and matching currency", () => {
  let s = base();
  s.record.funding = "financing";
  s.fundingSource = { availableAmount: 39 };
  assert.equal(processStepGate("payment", "funding", s), false);
  s.fundingSource.availableAmount = 40;
  assert.equal(processStepGate("payment", "funding", s), true);
  s.sourceCurrency = "USD";
  assert.equal(processStepGate("payment", "funding", s), false);
});
test("unrelated order never completes the selected payable step", () => {
  let s = base();
  s.order = { payableId: 2, status: "CREATED" };
  assert.equal(processStepGate("payment", "order", s), false);
});
test("open or frozen risk blocks payment before checkout", () => {
  let s = base();
  s.order = { payableId: 1, status: "CREATED" };
  s.trace.risks = [{ status: "OPEN" }];
  assert.equal(processStepGate("payment", "order", s), false);
  s.trace.risks = [{ status: "CONFIRMED", disposition: "FREEZE" }];
  assert.equal(processStepGate("payment", "order", s), false);
  s.trace.risks = [{ status: "CONFIRMED", disposition: "RELEASE" }];
  assert.equal(processStepGate("payment", "order", s), true);
});
test("successful status alone is insufficient without cash and transaction evidence", () => {
  assert.equal(
    Boolean(paymentComplete({ order: { status: "SUCCESS" } })),
    false,
  );
});
const paid = {
  order: { status: "SUCCESS" },
  transactions: [{ status: "SUCCESS" }],
  cash: [{ transactionNo: "FLOW-1" }],
  risks: [],
  reconciliation: [{ status: "RESOLVED", differenceType: "MATCHED" }],
};
test("paid case cannot close without reconciliation; discrepancies block closure", () => {
  assert.equal(caseReconciled(paid), true);
  assert.equal(Boolean(caseReconciled({ ...paid, reconciliation: [] })), false);
  assert.equal(
    caseReconciled({ ...paid, reconciliation: [{ status: "OPEN" }] }),
    false,
  );
});
test("blocked risk prevents closing an already paid case", () => {
  assert.equal(
    caseReconciled({
      ...paid,
      risks: [{ status: "CONFIRMED", disposition: "REJECT" }],
    }),
    false,
  );
});
test("wrong receivable source cannot be reused as linked financing", () => {
  let s = {
    ...base(),
    need: { sourceBusinessType: "RECEIVABLE", sourceBusinessId: 2 },
  };
  assert.equal(processStepGate("receivable", "need", s), false);
  s.need.sourceBusinessId = 1;
  assert.equal(processStepGate("receivable", "need", s), true);
});
test("receivable intake only completes after a current non-terminal application exists", () => {
  const s = {
    ...base(),
    record: { needId: "5" },
    application: { needId: 5, status: "SUBMITTED" },
  };
  assert.equal(processStepGate("receivable", "intake", s), true);
  s.application.status = "REJECTED";
  assert.equal(processStepGate("receivable", "intake", s), false);
  s.application.status = "CLOSED";
  assert.equal(processStepGate("receivable", "intake", s), false);
});
test("rejected application cannot proceed to approval or disbursement", () => {
  let s = {
    ...base(),
    record: { needId: "5" },
    application: { needId: 5, status: "REJECTED" },
  };
  assert.equal(processStepGate("cashflow", "apply", s), false);
  assert.equal(processStepGate("cashflow", "review", s), false);
  assert.equal(
    Boolean(
      financeComplete({ application: { status: "APPROVED" }, cash: [{}] }),
    ),
    false,
  );
});
test("financing application transitions stay separated", () => {
  let s = {
    ...base(),
    record: { needId: "5" },
    application: { needId: 5, status: "SUBMITTED" },
  };
  assert.equal(processStepGate("receivable", "review", s), false);
  assert.equal(processStepGate("receivable", "approval", s), false);
  s.application.status = "REVIEWING";
  assert.equal(processStepGate("receivable", "review", s), true);
  assert.equal(processStepGate("receivable", "approval", s), false);
  s.application.status = "APPROVED";
  assert.equal(processStepGate("receivable", "approval", s), true);
  assert.equal(processStepGate("receivable", "disburse", s), false);
});
test("funding completion requires actual linked ledger evidence", () => {
  assert.equal(
    Boolean(
      financeComplete({ application: { status: "DISBURSED" }, cash: [] }),
    ),
    false,
  );
  assert.equal(
    financeComplete({ application: { status: "DISBURSED" }, cash: [{}] }),
    true,
  );
});
test("equity periods are checked against local calendar dates", () => {
  const now = new Date(2026, 9, 26);
  assert.equal(
    validEquity(
      { status: "OPEN", startDate: "2026-10-01", endDate: "2026-10-25" },
      now,
    ),
    false,
  );
  assert.equal(
    validEquity(
      { status: "OPEN", startDate: "2026-10-26", endDate: "2026-10-26" },
      now,
    ),
    true,
  );
});
test("equity receipt uses the selected investment instead of aggregate raised amount", () => {
  const s = {
    ...base(),
    investmentRecord: { id: 12, status: "CONFIRMED" },
    investmentCash: [],
  };
  assert.equal(processStepGate("equity", "receipt", s), false);
  s.investmentCash = [{ investmentId: 12 }];
  assert.equal(processStepGate("equity", "receipt", s), true);
});
test("unsettled balances cannot become negative", () =>
  assert.equal(outstanding({ totalAmount: 100, settledAmount: 110 }), 0));
globalThis.localStorage = { getItem: () => null };
globalThis.sessionStorage = { getItem: () => null, setItem: () => {} };
const server = await createServer({
  configLoader: "runner",
  server: { middlewareMode: true },
  appType: "custom",
});
try {
  const { default: View } = await server.ssrLoadModule(
    "/src/views/BusinessProcessView.vue",
  );
  for (const [kind, definition] of Object.entries(processDefinitions)) {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: "/business-process/:kind", component: View }],
    });
    await router.push("/business-process/" + kind);
    await router.isReady();
    const app = createSSRApp({ render: () => h(RouterView) });
    app.use(router);
    const html = await renderToString(app);
    assert.ok(html.includes(definition.title));
    assert.ok(html.includes("完成条件"));
    assert.ok(html.includes("未核对前不会开放下一步"));
    checked++;
    console.log("PASS server render " + kind);
  }
} finally {
  await server.close();
}
console.log(
  `PASS ${checked} checks; no real payment, investment or approval was performed.`,
);
