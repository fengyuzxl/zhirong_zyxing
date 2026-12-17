-- 将系统预置案例统一标注为“模拟经营情景”，不将其表述为真实企业交易。
-- 真实企业数据仍须来自导入账单、已确认业务流程或人工核验记录。

UPDATE cash_transaction
SET source_origin = 'SIMULATED_SCENARIO',
    source_reference = '系统模拟经营情景：按支付、融资和财务业务规则生成，可用于流程测试与分析验证',
    source_type = CASE WHEN source_type = 'DEMO_CASE' THEN 'SIMULATED_SCENARIO' ELSE source_type END,
    remark = REPLACE(REPLACE(remark, '演示案例', '模拟经营情景'), '系统演示业务数据', '系统模拟经营情景')
WHERE source_origin = 'DEMO_SEED' OR source_type = 'DEMO_CASE' OR transaction_no LIKE '%-REALREF-%';

UPDATE receivable_payable
SET source_type = CASE WHEN source_type = 'DEMO_CASE' THEN 'SIMULATED_SCENARIO' ELSE source_type END,
    remark = REPLACE(remark, '演示案例', '模拟经营情景')
WHERE source_type = 'DEMO_CASE' OR business_no LIKE '%-REALREF-%';

UPDATE finance_account
SET bank_name = REPLACE(bank_name, '演示结算银行', '模拟结算银行')
WHERE account_code = 'BANK002';

UPDATE business_partner
SET partner_name = REPLACE(partner_name, '（案例）', '（模拟情景）')
WHERE partner_code IN ('CUS002', 'SUP002');

UPDATE payment_order
SET purpose = REPLACE(purpose, '演示案例', '模拟经营情景')
WHERE order_no LIKE '%-REALREF-%';

UPDATE payment_transaction
SET response_message = REPLACE(response_message, '演示渠道', '模拟渠道')
WHERE transaction_no LIKE '%-REALREF-%';

UPDATE channel_statement
SET import_batch_no = REPLACE(import_batch_no, '-DEMO', '-SIM'),
    raw_json = JSON_SET(raw_json, '$.dataClass', 'SIMULATED_SCENARIO', '$.message', '渠道账单与支付交易金额一致（模拟经营情景）')
WHERE order_no LIKE '%-REALREF-%';

UPDATE reconciliation_detail d
JOIN reconciliation_batch b ON b.id = d.batch_id
SET d.handle_comment = REPLACE(d.handle_comment, '演示案例', '模拟经营情景')
WHERE b.batch_no LIKE '%-REALREF%';

UPDATE financing_need
SET recommendation_detail = REPLACE(recommendation_detail, '演示资金缺口', '模拟经营情景资金缺口')
WHERE need_no LIKE '%-REALREF-%';

UPDATE financing_risk_profile p
JOIN financing_need n ON n.id = p.need_id
SET p.attention_text = REPLACE(p.attention_text, '演示案例', '模拟经营情景'),
    p.evidence_json = JSON_SET(p.evidence_json, '$.dataClass', 'SIMULATED_SCENARIO')
WHERE n.need_no LIKE '%-REALREF-%';

UPDATE financing_application
SET review_comment = REPLACE(review_comment, '演示案例', '模拟经营情景')
WHERE application_no LIKE '%-REALREF-%';

UPDATE financing_application_progress p
JOIN financing_application a ON a.id = p.application_id
SET p.comment_text = REPLACE(p.comment_text, '演示案例', '模拟经营情景')
WHERE a.application_no LIKE '%-REALREF-%';

UPDATE equity_financing_event
SET event_name = REPLACE(event_name, '（演示案例）', '（模拟经营情景）')
WHERE event_no LIKE '%-REALREF-%';

UPDATE finance_anomaly
SET detail_text = REPLACE(detail_text, '演示案例', '模拟经营情景'),
    evidence_json = JSON_SET(evidence_json, '$.dataClass', 'SIMULATED_SCENARIO')
WHERE detail_text LIKE '%演示案例%' OR JSON_UNQUOTE(JSON_EXTRACT(evidence_json, '$.dataClass')) = 'DEMO_CASE';
