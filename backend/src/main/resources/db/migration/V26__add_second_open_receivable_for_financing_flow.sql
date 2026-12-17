-- 为应收账款融资的“办理另一笔”提供独立的未结清业务来源。
-- 该记录是平台内的业务场景数据，不代表外部银行或保理机构的真实交易凭证。
INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'AR-202610-002','RECEIVABLE',p.id,'2026-10-21','2026-12-18',268000.00,0.00,'CNY','OPEN','BUSINESS_SCENARIO',1,'数字化实施项目验收阶段应收款'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='CUS001'
  AND NOT EXISTS (
    SELECT 1 FROM receivable_payable
    WHERE enterprise_id=1 AND business_no='AR-202610-002'
  );
