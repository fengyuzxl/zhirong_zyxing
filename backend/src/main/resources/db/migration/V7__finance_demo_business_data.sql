-- 财务模块第一版演示数据：三个月收支、凭证、应收应付与异常
INSERT INTO cash_transaction (enterprise_id, account_id, transaction_no, transaction_date, direction, category_code, partner_id, amount, source_type, status, remark, created_by) VALUES
 (1,1,'CASH-202608-001','2026-08-05','IN','SALES',1,280000.00,'MANUAL','CONFIRMED','8月项目回款',1),
 (1,1,'CASH-202608-002','2026-08-12','OUT','PROCUREMENT',2,95000.00,'MANUAL','CONFIRMED','采购软硬件服务',1),
 (1,1,'CASH-202608-003','2026-08-25','OUT','SALARY',NULL,78000.00,'MANUAL','CONFIRMED','8月工资支出',1),
 (1,1,'CASH-202609-001','2026-09-04','IN','SALES',1,315000.00,'MANUAL','CONFIRMED','9月客户回款',1),
 (1,1,'CASH-202609-002','2026-09-14','OUT','PROCUREMENT',2,120000.00,'MANUAL','CONFIRMED','供应商货款',1),
 (1,1,'CASH-202609-003','2026-09-28','OUT','SALARY',NULL,82000.00,'MANUAL','CONFIRMED','9月工资支出',1),
 (1,1,'CASH-202610-001','2026-10-03','IN','SALES',1,360000.00,'MANUAL','CONFIRMED','10月客户回款',1),
 (1,1,'CASH-202610-002','2026-10-08','OUT','PROCUREMENT',2,138000.00,'MANUAL','CONFIRMED','10月供应商货款',1),
 (1,1,'CASH-202610-003','2026-10-18','OUT','SALARY',NULL,85000.00,'MANUAL','CONFIRMED','10月工资支出',1),
 (1,1,'CASH-202610-004','2026-10-20','OUT','MARKETING',NULL,42000.00,'MANUAL','CONFIRMED','市场推广费用',1);

INSERT INTO receivable_payable (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,status,source_type,created_by,remark) VALUES
 (1,'AR-202610-001','RECEIVABLE',1,'2026-10-15','2026-11-15',180000.00,0.00,'OPEN','MANUAL',1,'10月应收项目款'),
 (1,'AP-202610-001','PAYABLE',2,'2026-10-12','2026-10-25',96000.00,0.00,'OVERDUE','MANUAL',1,'待付供应商款');

INSERT INTO voucher (enterprise_id,period_id,voucher_no,voucher_date,summary,total_debit,total_credit,status,created_by,updated_by,submitted_by,submitted_at,approved_by,approved_at) VALUES
 (1,2,'记-202610-001','2026-10-03','确认客户回款',360000.00,360000.00,'APPROVED',1,1,2,CURRENT_TIMESTAMP(3),1,CURRENT_TIMESTAMP(3)),
 (1,2,'记-202610-002','2026-10-08','确认供应商付款',138000.00,138000.00,'SUBMITTED',2,2,2,CURRENT_TIMESTAMP(3),NULL,NULL);

INSERT INTO voucher_entry (voucher_id,line_no,subject_id,line_summary,debit_amount,credit_amount,partner_id)
SELECT id,1,2,'收到客户回款',360000.00,0.00,1 FROM voucher WHERE enterprise_id=1 AND voucher_no='记-202610-001'
UNION ALL SELECT id,2,5,'主营业务收入',0.00,360000.00,1 FROM voucher WHERE enterprise_id=1 AND voucher_no='记-202610-001'
UNION ALL SELECT id,1,4,'支付供应商货款',138000.00,0.00,2 FROM voucher WHERE enterprise_id=1 AND voucher_no='记-202610-002'
UNION ALL SELECT id,2,2,'银行存款',0.00,138000.00,2 FROM voucher WHERE enterprise_id=1 AND voucher_no='记-202610-002';

INSERT INTO finance_anomaly (enterprise_id,anomaly_type,source_type,source_id,risk_level,title,detail_text,status) VALUES
 (1,'OVERDUE_PAYABLE','RECEIVABLE_PAYABLE',2,'HIGH','应付账款已逾期','供应商A应付款96,000元已超过到期日，建议尽快处理。','OPEN'),
 (1,'LARGE_EXPENSE','CASH_TRANSACTION',9,'MEDIUM','大额采购支出','10月单笔采购支出138,000元，超过预警阈值100,000元。','OPEN'),
 (1,'TREND_CHANGE','CASH_TRANSACTION',10,'LOW','市场费用增长','10月市场费用较上月新增，需关注费用预算执行。','OPEN');
