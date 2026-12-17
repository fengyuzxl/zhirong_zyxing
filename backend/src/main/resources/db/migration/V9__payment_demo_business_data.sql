-- 支付管理模块演示数据：订单、交易、渠道账单、对账差异与风控事件
INSERT INTO payment_order (id,enterprise_id,order_no,payable_id,payee_partner_id,payee_account_masked,amount,currency,purpose,selected_channel_id,status,idempotency_key,created_by) VALUES
 (1,1,'PAY-202610-001',2,2,'**** 8831',96000.00,'CNY','支付10月供应商货款',1,'SUCCESS','seed-payment-001',4),
 (2,1,'PAY-202610-002',NULL,2,'**** 8831',138000.00,'CNY','采购软硬件服务款',2,'SUCCESS','seed-payment-002',4),
 (3,1,'PAY-202610-003',NULL,2,'**** 8831',260000.00,'CNY','年度技术服务预付款',1,'SUBMITTED','seed-payment-003',4);

INSERT INTO payment_transaction (id,enterprise_id,transaction_no,order_id,channel_id,channel_transaction_no,amount,currency,status,response_code,response_message,callback_at,callback_verified) VALUES
 (1,1,'TXN-202610-001',1,1,'BANKA-10001',96000.00,'CNY','SUCCESS','SUCCESS','模拟银行A支付成功',CURRENT_TIMESTAMP(3),1),
 (2,1,'TXN-202610-002',2,2,'BANKB-10002',138000.00,'CNY','SUCCESS','SUCCESS','模拟银行B支付成功',CURRENT_TIMESTAMP(3),1);

INSERT INTO channel_statement (enterprise_id,channel_id,statement_date,channel_transaction_no,order_no,amount,currency,transaction_time,import_batch_no) VALUES
 (1,1,'2026-10-20','BANKA-10001','PAY-202610-001',96000.00,'CNY','2026-10-20 10:20:00.000','STMT-20261020-A'),
 (1,2,'2026-10-20','BANKB-10002','PAY-202610-002',138000.00,'CNY','2026-10-20 14:30:00.000','STMT-20261020-B'),
 (1,1,'2026-10-20','BANKA-EXTRA-01','PAY-UNKNOWN',5000.00,'CNY','2026-10-20 16:00:00.000','STMT-20261020-A');

INSERT INTO payment_risk_event (enterprise_id,order_id,transaction_id,rule_code,risk_score,risk_level,reason_text,status) VALUES
 (1,3,NULL,'LARGE_PAYMENT',82.00,'HIGH','订单 PAY-202610-003 金额 260,000 元，超过单笔 200,000 元人工复核阈值。','OPEN');
