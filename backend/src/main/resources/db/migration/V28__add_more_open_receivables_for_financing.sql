-- 扩充可供应收账款融资选择的未结清应收记录；均为平台内经营业务场景，可在应收台账继续维护。
INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'BIZ28-R-01','RECEIVABLE',p.id,'2026-10-26','2026-11-25',96800.00,0.00,'CNY','OPEN','BUSINESS_SCENARIO',1,'客户数字化平台二期验收款'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='BIZ27-P1'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='BIZ28-R-01');

INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'BIZ28-R-02','RECEIVABLE',p.id,'2026-10-20','2026-11-18',128600.00,0.00,'CNY','OPEN','BUSINESS_SCENARIO',1,'企业服务项目阶段交付应收款'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='BIZ27-P2'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='BIZ28-R-02');

INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'BIZ28-R-03','RECEIVABLE',p.id,'2026-10-12','2026-11-10',84300.00,0.00,'CNY','OPEN','BUSINESS_SCENARIO',1,'系统集成项目实施服务款'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='BIZ27-P3'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='BIZ28-R-03');

INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'BIZ28-R-04','RECEIVABLE',p.id,'2026-09-28','2026-10-31',76500.00,15300.00,'CNY','PARTIAL','BUSINESS_SCENARIO',1,'客户运营支持服务款，已收到部分回款'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='BIZ27-P1'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='BIZ28-R-04');

INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'BIZ28-R-05','RECEIVABLE',p.id,'2026-09-18','2026-10-25',113200.00,0.00,'CNY','OVERDUE','BUSINESS_SCENARIO',1,'客户数据治理项目尾款，待持续跟进回收'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='BIZ27-P2'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='BIZ28-R-05');

INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'BIZ28-R-06','RECEIVABLE',p.id,'2026-10-29','2026-12-05',157900.00,0.00,'CNY','OPEN','BUSINESS_SCENARIO',1,'智能运营系统采购实施应收款'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='BIZ27-P3'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='BIZ28-R-06');

INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'BIZ28-R-07','RECEIVABLE',p.id,'2026-10-05','2026-11-08',69700.00,20910.00,'CNY','PARTIAL','BUSINESS_SCENARIO',1,'产品技术支持服务款，已回收部分款项'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='BIZ27-P1'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='BIZ28-R-07');

INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'BIZ28-R-08','RECEIVABLE',p.id,'2026-10-22','2026-11-30',142400.00,0.00,'CNY','OPEN','BUSINESS_SCENARIO',1,'客户系统升级项目结算应收款'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='BIZ27-P2'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='BIZ28-R-08');
