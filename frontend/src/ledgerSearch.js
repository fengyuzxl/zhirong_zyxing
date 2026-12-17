export const ledgerSources = [
  { source: "PAYMENT", label: "支付支出", types: ["PAYMENT"] },
  { source: "FINANCING", label: "融资放款", types: ["FINANCING"] },
  { source: "EQUITY", label: "股权到账", types: ["EQUITY"] },
  { source: "BUSINESS_SCENARIO", label: "业务案例", types: ["BUSINESS_SCENARIO"] },
  { source: "MANUAL", label: "手工／导入", types: ["MANUAL", "IMPORT"] },
  { source: "SIMULATED_SCENARIO", label: "模拟经营", types: ["SIMULATED_SCENARIO", "DEMO_CASE"] },
  { source: "OTHER", label: "其他来源", types: [] },
];

const sourceGroups = new Map(ledgerSources.flatMap(({ source, types }) =>
  types.map((type) => [type, source]),
));

export function ledgerSourceFor(type) {
  return sourceGroups.get(type) ?? "OTHER";
}

export function matchesLedgerQuery(entry, term) {
  return !term || [
    entry.transactionNo,
    entry.transactionDate,
    entry.categoryCode,
    entry.accountName,
    entry.partnerName,
    entry.sourceBusinessNo,
    entry.sourceLabel,
    entry.remark,
    entry.amount,
  ].join(" ").toLowerCase().includes(term);
}
