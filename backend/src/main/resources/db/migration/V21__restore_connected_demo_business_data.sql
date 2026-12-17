-- 本迁移只为本地演示环境补齐“支付—财务—融资”全链路案例数据。
-- 交易对象与金额为虚构案例，不能作为真实企业账、付款凭证或对外披露数据。
-- 宏观口径参考国家统计局、人民银行等公开发布数据，来源说明见 docs/demo-data-sources.md。

-- 补齐账户与往来单位；若基础数据仍在则不会覆盖原记录。
INSERT INTO finance_account
    (enterprise_id,account_code,account_name,account_type,bank_name,account_no_masked,currency,opening_balance,status)
SELECT 1,'BANK002','经营结算户','BANK','演示结算银行','**** **** **** 2026','CNY',860000.00,'ACTIVE'
WHERE EXISTS (SELECT 1 FROM enterprise WHERE id=1)
  AND NOT EXISTS (SELECT 1 FROM finance_account WHERE enterprise_id=1 AND account_code='BANK002');

INSERT INTO business_partner
    (enterprise_id,partner_code,partner_name,partner_type,status)
SELECT 1,'CUS002','华东数字服务客户（案例）','CUSTOMER','ACTIVE'
WHERE EXISTS (SELECT 1 FROM enterprise WHERE id=1)
  AND NOT EXISTS (SELECT 1 FROM business_partner WHERE enterprise_id=1 AND partner_code='CUS002');

INSERT INTO business_partner
    (enterprise_id,partner_code,partner_name,partner_type,status)
SELECT 1,'SUP002','云算力与研发服务供应商（案例）','SUPPLIER','ACTIVE'
WHERE EXISTS (SELECT 1 FROM enterprise WHERE id=1)
  AND NOT EXISTS (SELECT 1 FROM business_partner WHERE enterprise_id=1 AND partner_code='SUP002');

-- 1. 财务应收应付：后续付款订单引用 AP，客户回款引用 AR。
INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'AR-202610-REALREF-001','RECEIVABLE',p.id,'2026-10-06','2026-10-28',356800.00,356800.00,'CNY','SETTLED','DEMO_CASE',1,'数字化服务项目回款（演示案例）'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='CUS002'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='AR-202610-REALREF-001');

INSERT INTO receivable_payable
    (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,created_by,remark)
SELECT 1,'AP-202610-REALREF-001','PAYABLE',p.id,'2026-10-09','2026-10-23',180000.00,120000.00,'CNY','PARTIAL','DEMO_CASE',1,'云算力与研发服务阶段款（演示案例）'
FROM business_partner p
WHERE p.enterprise_id=1 AND p.partner_code='SUP002'
  AND NOT EXISTS (SELECT 1 FROM receivable_payable WHERE enterprise_id=1 AND business_no='AP-202610-REALREF-001');

-- 2. 支付：应付款 -> 支付订单 -> 成功交易 -> 渠道账单 -> 自动对账 -> 财务支出流水。
INSERT INTO payment_order
    (enterprise_id,order_no,payable_id,payee_partner_id,amount,currency,settlement_currency,fx_rate,settlement_amount,purpose,selected_channel_id,status,idempotency_key,created_by,route_reason)
SELECT 1,'PAY-202610-REALREF-001',rp.id,p.id,120000.00,'CNY','CNY',1.00000000,120000.00,'云算力与研发服务阶段付款（演示案例）',
       c.id,'SUCCESS','demo-connected-payment-001',1,'金额、币种与限额满足，按渠道优先级选择'
FROM receivable_payable rp
JOIN business_partner p ON p.enterprise_id=rp.enterprise_id AND p.partner_code='SUP002'
JOIN payment_channel c ON c.channel_code='BANK_A'
WHERE rp.enterprise_id=1 AND rp.business_no='AP-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM payment_order WHERE enterprise_id=1 AND order_no='PAY-202610-REALREF-001');

INSERT INTO payment_transaction
    (enterprise_id,transaction_no,order_id,channel_id,channel_transaction_no,amount,currency,payer_account_masked,status,response_code,response_message,request_at,callback_at,callback_verified)
SELECT o.enterprise_id,'TXN-202610-REALREF-001',o.id,o.selected_channel_id,'BANKA-REALREF-10001',o.settlement_amount,'CNY','经营结算户 **** 2026',
       'SUCCESS','SUCCESS','演示渠道已确认付款','2026-10-15 10:18:00.000','2026-10-15 10:19:00.000',1
FROM payment_order o
WHERE o.enterprise_id=1 AND o.order_no='PAY-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM payment_transaction WHERE enterprise_id=1 AND transaction_no='TXN-202610-REALREF-001');

INSERT INTO channel_statement
    (enterprise_id,channel_id,statement_date,channel_transaction_no,order_no,amount,currency,channel_account_masked,transaction_time,import_batch_no,raw_json)
SELECT t.enterprise_id,t.channel_id,'2026-10-15',t.channel_transaction_no,o.order_no,t.amount,t.currency,'渠道账户 **** 2026','2026-10-15 10:20:00.000','STMT-20261015-DEMO',
       JSON_OBJECT('dataClass','DEMO_CASE','message','渠道账单与支付交易金额一致')
FROM payment_transaction t JOIN payment_order o ON o.id=t.order_id
WHERE t.enterprise_id=1 AND t.transaction_no='TXN-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM channel_statement WHERE channel_transaction_no='BANKA-REALREF-10001');

INSERT INTO reconciliation_batch
    (enterprise_id,batch_no,channel_id,statement_date,platform_count,channel_count,matched_count,difference_count,status,executed_by,started_at,finished_at)
SELECT t.enterprise_id,'REC-AUTO-20261015-REALREF',t.channel_id,'2026-10-15',1,1,1,0,'COMPLETED',1,'2026-10-15 10:21:00.000','2026-10-15 10:21:01.000'
FROM payment_transaction t
WHERE t.enterprise_id=1 AND t.transaction_no='TXN-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM reconciliation_batch WHERE enterprise_id=1 AND batch_no='REC-AUTO-20261015-REALREF');

INSERT INTO reconciliation_detail
    (batch_id,transaction_id,statement_id,difference_type,platform_amount,channel_amount,status,handle_comment)
SELECT b.id,t.id,s.id,'MATCHED',t.amount,s.amount,'RESOLVED','交易号、金额与时间窗口校验通过（演示案例）'
FROM reconciliation_batch b
JOIN payment_transaction t ON t.enterprise_id=b.enterprise_id AND t.transaction_no='TXN-202610-REALREF-001'
JOIN channel_statement s ON s.enterprise_id=b.enterprise_id AND s.channel_transaction_no=t.channel_transaction_no
WHERE b.enterprise_id=1 AND b.batch_no='REC-AUTO-20261015-REALREF'
  AND NOT EXISTS (SELECT 1 FROM reconciliation_detail d WHERE d.batch_id=b.id AND d.transaction_id=t.id);

INSERT INTO cash_transaction
    (enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,partner_id,amount,currency,source_type,source_id,status,remark,created_by)
SELECT 1,fa.id,'FLOW-PAYMENT-REALREF-001','2026-10-15','OUT','PAYMENT_OUT',p.id,120000.00,'CNY','PAYMENT',t.id,'CONFIRMED','支付订单 PAY-202610-REALREF-001 已确认入账（演示案例）',1
FROM finance_account fa
JOIN business_partner p ON p.enterprise_id=1 AND p.partner_code='SUP002'
JOIN payment_transaction t ON t.enterprise_id=1 AND t.transaction_no='TXN-202610-REALREF-001'
WHERE fa.enterprise_id=1 AND fa.account_code='BANK002'
  AND NOT EXISTS (SELECT 1 FROM cash_transaction WHERE enterprise_id=1 AND transaction_no='FLOW-PAYMENT-REALREF-001');

-- 3. 融资：现金流缺口 -> 融资需求 -> 匹配/申请 -> 放款 -> 财务收入流水。
INSERT INTO financing_need
    (enterprise_id,need_no,amount,currency,term_months,purpose,repayment_source,guarantee_type,max_annual_cost,urgency_level,expected_date,recommendation_source,recommendation_detail,status,created_by,updated_by)
SELECT 1,'FN-202610-REALREF-001',600000.00,'CNY',12,'补充项目交付期运营现金流','已签约服务回款与经营现金流','信用担保',0.080000,'HIGH','2026-10-22','CASHFLOW_GAP',
       '根据应付款、未来三个月支出与安全储备计算的演示资金缺口，建议优先使用 12 个月经营周转贷款。','APPLIED',1,1
WHERE EXISTS (SELECT 1 FROM enterprise WHERE id=1)
  AND NOT EXISTS (SELECT 1 FROM financing_need WHERE enterprise_id=1 AND need_no='FN-202610-REALREF-001');

INSERT INTO financing_match_result
    (enterprise_id,need_id,product_id,rule_version,eligible,match_score,rank_no,estimated_annual_cost,risk_level,rejected_reason)
SELECT n.enterprise_id,n.id,p.id,1,1,91.50,1,0.051000,'LOW',NULL
FROM financing_need n JOIN financing_product p ON p.product_code='LOAN001'
WHERE n.enterprise_id=1 AND n.need_no='FN-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM financing_match_result m WHERE m.need_id=n.id AND m.product_id=p.id AND m.rule_version=1);

INSERT INTO financing_cost_plan
    (enterprise_id,need_id,product_id,principal,term_months,annual_rate,interest_amount,service_fee,guarantee_fee,other_fee,total_cost,annualized_cost,repayment_method)
SELECT n.enterprise_id,n.id,p.id,600000.00,12,0.048000,28800.00,1800.00,0.00,0.00,30600.00,0.051000,'等额本息'
FROM financing_need n JOIN financing_product p ON p.product_code='LOAN001'
WHERE n.enterprise_id=1 AND n.need_no='FN-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM financing_cost_plan c WHERE c.need_id=n.id AND c.product_id=p.id);

INSERT INTO financing_risk_profile
    (enterprise_id,need_id,risk_score,risk_level,solvency_score,cashflow_score,leverage_score,guarantee_score,attention_text,evidence_json)
SELECT n.enterprise_id,n.id,31.00,'LOW',83.00,79.00,74.00,72.00,'演示案例：放款后应持续跟踪项目回款和当期应付款结算。',JSON_OBJECT('dataClass','DEMO_CASE','marketReference','公开宏观指标仅用于背景说明')
FROM financing_need n
WHERE n.enterprise_id=1 AND n.need_no='FN-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM financing_risk_profile r WHERE r.need_id=n.id);

INSERT INTO financing_application
    (enterprise_id,application_no,need_id,product_id,match_result_id,owner_user_id,apply_amount,status,review_comment,submitted_at,completed_at)
SELECT n.enterprise_id,'APP-202610-REALREF-001',n.id,p.id,m.id,1,600000.00,'DISBURSED','演示案例：材料审核完成，已确认放款。','2026-10-13 09:10:00.000','2026-10-16 14:30:00.000'
FROM financing_need n
JOIN financing_product p ON p.product_code='LOAN001'
JOIN financing_match_result m ON m.need_id=n.id AND m.product_id=p.id AND m.eligible=1
WHERE n.enterprise_id=1 AND n.need_no='FN-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM financing_application WHERE enterprise_id=1 AND application_no='APP-202610-REALREF-001');

INSERT INTO financing_application_progress(application_id,from_status,to_status,action_code,comment_text,operated_by,operated_at)
SELECT a.id,NULL,'DRAFT','CREATE','创建现金流缺口关联融资申请（演示案例）',1,'2026-10-12 16:00:00.000'
FROM financing_application a WHERE a.enterprise_id=1 AND a.application_no='APP-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM financing_application_progress p WHERE p.application_id=a.id AND p.action_code='CREATE');
INSERT INTO financing_application_progress(application_id,from_status,to_status,action_code,comment_text,operated_by,operated_at)
SELECT a.id,'DRAFT','SUBMITTED','SUBMIT','已提交融资材料',1,'2026-10-13 09:10:00.000'
FROM financing_application a WHERE a.enterprise_id=1 AND a.application_no='APP-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM financing_application_progress p WHERE p.application_id=a.id AND p.action_code='SUBMIT');
INSERT INTO financing_application_progress(application_id,from_status,to_status,action_code,comment_text,operated_by,operated_at)
SELECT a.id,'SUBMITTED','APPROVED','APPROVE','审核批准',1,'2026-10-15 14:00:00.000'
FROM financing_application a WHERE a.enterprise_id=1 AND a.application_no='APP-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM financing_application_progress p WHERE p.application_id=a.id AND p.action_code='APPROVE');
INSERT INTO financing_application_progress(application_id,from_status,to_status,action_code,comment_text,operated_by,operated_at)
SELECT a.id,'APPROVED','DISBURSED','DISBURSE','确认放款并同步财务收入流水',1,'2026-10-16 14:30:00.000'
FROM financing_application a WHERE a.enterprise_id=1 AND a.application_no='APP-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM financing_application_progress p WHERE p.application_id=a.id AND p.action_code='DISBURSE');

INSERT INTO cash_transaction
    (enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,amount,currency,source_type,source_id,status,remark,created_by)
SELECT 1,fa.id,'FLOW-FINANCING-REALREF-001','2026-10-16','IN','FINANCING_IN',600000.00,'CNY','FINANCING',a.id,'CONFIRMED','融资申请 APP-202610-REALREF-001 已放款入账（演示案例）',1
FROM finance_account fa JOIN financing_application a ON a.enterprise_id=1 AND a.application_no='APP-202610-REALREF-001'
WHERE fa.enterprise_id=1 AND fa.account_code='BANK002'
  AND NOT EXISTS (SELECT 1 FROM cash_transaction WHERE enterprise_id=1 AND transaction_no='FLOW-FINANCING-REALREF-001');

-- 4. 股权融资：融资事件 -> 投资到账 -> 财务收入流水。
INSERT INTO equity_financing_event
    (enterprise_id,event_no,event_name,target_amount,raised_amount,equity_percent,pre_money_valuation,min_investment,start_date,end_date,use_of_funds,status,created_by)
SELECT 1,'EQ-202610-REALREF-001','产品交付与市场拓展股权融资（演示案例）',1500000.00,300000.00,8.0000,17200000.00,50000.00,'2026-10-01','2026-12-31','用于产品交付、市场拓展和核心人才投入','OPEN',1
WHERE EXISTS (SELECT 1 FROM enterprise WHERE id=1)
  AND NOT EXISTS (SELECT 1 FROM equity_financing_event WHERE enterprise_id=1 AND event_no='EQ-202610-REALREF-001');

INSERT INTO equity_investment(event_id,investor_user_id,amount,equity_percent,status,invested_at)
SELECT e.id,5,300000.00,1.6000,'CONFIRMED','2026-10-17 11:00:00.000'
FROM equity_financing_event e
WHERE e.enterprise_id=1 AND e.event_no='EQ-202610-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM equity_investment i WHERE i.event_id=e.id AND i.investor_user_id=5);

INSERT INTO cash_transaction
    (enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,amount,currency,source_type,source_id,status,remark,created_by)
SELECT 1,fa.id,'FLOW-EQUITY-REALREF-001','2026-10-17','IN','EQUITY_IN',i.amount,'CNY','EQUITY',i.id,'CONFIRMED','股权融资事件 EQ-202610-REALREF-001 投资到账（演示案例）',1
FROM finance_account fa
JOIN equity_financing_event e ON e.enterprise_id=1 AND e.event_no='EQ-202610-REALREF-001'
JOIN equity_investment i ON i.event_id=e.id AND i.investor_user_id=5
WHERE fa.enterprise_id=1 AND fa.account_code='BANK002'
  AND NOT EXISTS (SELECT 1 FROM cash_transaction WHERE enterprise_id=1 AND transaction_no='FLOW-EQUITY-REALREF-001');

-- 5. 普通经营现金流，与以上三类跨模块流水一同进入财务预测和风险扫描。
INSERT INTO cash_transaction
    (enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,partner_id,amount,currency,source_type,status,remark,created_by)
SELECT 1,fa.id,'CASH-202610-REALREF-001','2026-10-08','IN','SALES',p.id,356800.00,'CNY','DEMO_CASE','CONFIRMED','数字化服务项目回款（演示案例）',1
FROM finance_account fa JOIN business_partner p ON p.enterprise_id=1 AND p.partner_code='CUS002'
WHERE fa.enterprise_id=1 AND fa.account_code='BANK002'
  AND NOT EXISTS (SELECT 1 FROM cash_transaction WHERE enterprise_id=1 AND transaction_no='CASH-202610-REALREF-001');

INSERT INTO cash_transaction
    (enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,amount,currency,source_type,status,remark,created_by)
SELECT 1,fa.id,'CASH-202610-REALREF-002','2026-10-18','OUT','SALARY',168000.00,'CNY','DEMO_CASE','CONFIRMED','项目交付期人员成本（演示案例）',1
FROM finance_account fa
WHERE fa.enterprise_id=1 AND fa.account_code='BANK002'
  AND NOT EXISTS (SELECT 1 FROM cash_transaction WHERE enterprise_id=1 AND transaction_no='CASH-202610-REALREF-002');

-- 6. 将每一个已完成事件关联到财务流水，供“查看原业务”双向跳转与报告追溯使用。
INSERT IGNORE INTO business_flow_link(enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no)
SELECT 1,'PAYMENT',t.id,'CASH_TRANSACTION',ct.id,'POSTED_TO_LEDGER',o.order_no
FROM payment_transaction t JOIN payment_order o ON o.id=t.order_id
JOIN cash_transaction ct ON ct.enterprise_id=t.enterprise_id AND ct.source_type='PAYMENT' AND ct.source_id=t.id
WHERE t.enterprise_id=1 AND t.transaction_no='TXN-202610-REALREF-001';

INSERT IGNORE INTO business_flow_link(enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no)
SELECT 1,'FINANCING',a.id,'CASH_TRANSACTION',ct.id,'POSTED_TO_LEDGER',a.application_no
FROM financing_application a JOIN cash_transaction ct ON ct.enterprise_id=a.enterprise_id AND ct.source_type='FINANCING' AND ct.source_id=a.id
WHERE a.enterprise_id=1 AND a.application_no='APP-202610-REALREF-001';

INSERT IGNORE INTO business_flow_link(enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no)
SELECT 1,'EQUITY',i.id,'CASH_TRANSACTION',ct.id,'POSTED_TO_LEDGER',e.event_no
FROM equity_investment i JOIN equity_financing_event e ON e.id=i.event_id
JOIN cash_transaction ct ON ct.enterprise_id=e.enterprise_id AND ct.source_type='EQUITY' AND ct.source_id=i.id
WHERE e.enterprise_id=1 AND e.event_no='EQ-202610-REALREF-001';

-- 可见风险信号，展示风险扫描对跨模块资金流的覆盖范围。
INSERT INTO finance_anomaly(enterprise_id,anomaly_type,source_type,source_id,risk_level,title,detail_text,status,evidence_json)
SELECT 1,'LARGE_FINANCING_INFLOW','CASH_TRANSACTION',ct.id,'MEDIUM','大额融资到账复核','融资申请 APP-202610-REALREF-001 已同步入账，需复核授信材料与到账账户（演示案例）。','OPEN',JSON_OBJECT('dataClass','DEMO_CASE','businessNo','APP-202610-REALREF-001')
FROM cash_transaction ct WHERE ct.enterprise_id=1 AND ct.transaction_no='FLOW-FINANCING-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM finance_anomaly a WHERE a.enterprise_id=1 AND a.anomaly_type='LARGE_FINANCING_INFLOW' AND a.source_id=ct.id);

INSERT INTO finance_anomaly(enterprise_id,anomaly_type,source_type,source_id,risk_level,title,detail_text,status,evidence_json)
SELECT 1,'LARGE_EXPENSE','CASH_TRANSACTION',ct.id,'MEDIUM','跨模块大额支出预警','支付订单 PAY-202610-REALREF-001 已同步到财务支出流水，建议核对合同与验收单（演示案例）。','OPEN',JSON_OBJECT('dataClass','DEMO_CASE','businessNo','PAY-202610-REALREF-001')
FROM cash_transaction ct WHERE ct.enterprise_id=1 AND ct.transaction_no='FLOW-PAYMENT-REALREF-001'
  AND NOT EXISTS (SELECT 1 FROM finance_anomaly a WHERE a.enterprise_id=1 AND a.anomaly_type='LARGE_EXPENSE' AND a.source_id=ct.id);
