-- 数据真实性：记录每笔财务流水的采集方式、来源说明及最近核验时间。
ALTER TABLE cash_transaction
  ADD COLUMN source_origin VARCHAR(24) NOT NULL DEFAULT 'MANUAL_ENTRY' COMMENT 'DEMO_SEED/MANUAL_ENTRY/IMPORTED_FILE/SYSTEM_WORKFLOW' AFTER source_type,
  ADD COLUMN source_reference VARCHAR(255) NULL COMMENT '导入文件、业务单号或演示数据说明' AFTER source_origin,
  ADD COLUMN verified_at DATETIME(3) NULL COMMENT '系统确认或人工核验时间' AFTER source_reference;

UPDATE cash_transaction
SET source_origin = CASE
  WHEN source_type IN ('PAYMENT','FINANCING','EQUITY') THEN 'SYSTEM_WORKFLOW'
  WHEN source_type = 'IMPORT' THEN 'IMPORTED_FILE'
  WHEN source_type = 'DEMO_CASE' THEN 'DEMO_SEED'
  WHEN transaction_no LIKE 'CASH-2026%' AND created_by = 1 THEN 'DEMO_SEED'
  ELSE 'MANUAL_ENTRY'
END,
source_reference = CASE
  WHEN source_type = 'PAYMENT' THEN '已确认的支付交易自动入账'
  WHEN source_type = 'FINANCING' THEN '已确认放款自动入账'
  WHEN source_type = 'EQUITY' THEN '已确认股权投资自动入账'
  WHEN source_type = 'IMPORT' THEN '用户导入的 CSV 流水文件'
  WHEN source_type = 'DEMO_CASE' OR transaction_no LIKE 'CASH-2026%' THEN '系统演示业务数据，不代表企业真实账目'
  ELSE '用户手工录入，待按原始单据核验'
END,
verified_at = CASE
  WHEN source_type IN ('PAYMENT','FINANCING','EQUITY') THEN COALESCE(verified_at, created_at)
  ELSE verified_at
END;

CREATE INDEX idx_cash_tenant_origin ON cash_transaction(enterprise_id, source_origin, transaction_date);
