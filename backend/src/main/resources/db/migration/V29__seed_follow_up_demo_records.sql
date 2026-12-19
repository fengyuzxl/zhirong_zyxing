-- Local course scenarios for the three workbench follow-up lists.
-- Existing practice records keep their current processing status.
START TRANSACTION;

SET @follow_demo_enterprise = (SELECT id FROM enterprise WHERE enterprise_code = 'DEMO001');
SET @follow_demo_admin = (
    SELECT id FROM sys_user WHERE enterprise_id = @follow_demo_enterprise AND username = 'admin'
);
SET @follow_demo_supplier = (
    SELECT id FROM business_partner WHERE enterprise_id = @follow_demo_enterprise AND partner_code = 'SUP001'
);
SET @follow_demo_channel = (SELECT id FROM payment_channel WHERE channel_code = 'BANK_A' AND enterprise_id IS NULL);
SET @follow_demo_product = (SELECT id FROM financing_product WHERE product_code = 'LOAN001' AND enterprise_id IS NULL);

CREATE TEMPORARY TABLE follow_up_demo_fixture (
    seq INT PRIMARY KEY,
    scenario VARCHAR(40) NOT NULL,
    amount DECIMAL(18,2) NOT NULL,
    risk_rule VARCHAR(40) NOT NULL,
    risk_level VARCHAR(12) NOT NULL,
    risk_score INT NOT NULL,
    risk_note VARCHAR(150) NOT NULL,
    application_status VARCHAR(24) NOT NULL,
    recon_batch INT NOT NULL
) CHARACTER SET utf8mb4;

INSERT INTO follow_up_demo_fixture VALUES
 (1,'采购备货',220000,'LARGE_PAYMENT','HIGH',84,'采购备货付款超过演示复核额度。','SUBMITTED',1),
 (2,'项目交付',178000,'DUPLICATE_PAYMENT','HIGH',79,'项目交付款与另一笔演示申请的用途相似，待比对合同。','REVIEWING',1),
 (3,'设备维护',125000,'HIGH_FREQUENCY','HIGH',75,'设备维护期间有多笔同类演示付款，待检查批次。','SUPPLEMENT',1),
 (4,'渠道核验',96000,'ABNORMAL_CHANNEL','MEDIUM',61,'演示渠道近期回单延迟，待核验处理状态。','SUBMITTED',1),
 (5,'市场拓展',64000,'NIGHT_PAYMENT','MEDIUM',58,'市场拓展费用在非工作时段登记，待确认用途。','REVIEWING',2),
 (6,'供应商结算',320000,'LARGE_PAYMENT','HIGH',90,'供应商结算金额较大，待复核付款依据。','SUPPLEMENT',2),
 (7,'库存周转',132000,'DUPLICATE_PAYMENT','HIGH',81,'库存周转演示付款需复核，是否重复登记。','SUBMITTED',2),
 (8,'仓库扩容',240000,'LARGE_PAYMENT','HIGH',86,'仓库扩容款超过演示复核额度，待核验合同。','SUBMITTED',3),
 (9,'技术外包',118000,'DUPLICATE_PAYMENT','HIGH',77,'技术外包演示款可能与另一笔服务费重复，待核验。','REVIEWING',3),
 (10,'物流运输',85000,'HIGH_FREQUENCY','MEDIUM',62,'物流服务演示付款连续登记，待核对运输批次。','SUPPLEMENT',3),
 (11,'客户支持',72000,'NIGHT_PAYMENT','MEDIUM',56,'客户支持费用在非工作时段登记，待确认用途。','SUBMITTED',3),
 (12,'设备配件',156000,'ABNORMAL_CHANNEL','MEDIUM',64,'设备配件演示款的回单延迟，待核验渠道。','REVIEWING',4),
 (13,'年度续约',285000,'LARGE_PAYMENT','HIGH',89,'年度续约款需核对演示授权与金额。','SUPPLEMENT',4),
 (14,'验收尾款',136000,'DUPLICATE_PAYMENT','HIGH',80,'验收尾款需核实有无重复登记。','SUBMITTED',4);

INSERT INTO payment_order
 (enterprise_id,order_no,payee_partner_id,amount,currency,purpose,selected_channel_id,status,idempotency_key,created_by)
SELECT @follow_demo_enterprise,CONCAT('PAY-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0')),@follow_demo_supplier,
       d.amount,'CNY',CONCAT('待跟进演示 · ',d.scenario),@follow_demo_channel,'CREATED',CONCAT('followup-demo-order-',d.seq),@follow_demo_admin
FROM follow_up_demo_fixture d
WHERE @follow_demo_admin IS NOT NULL AND @follow_demo_supplier IS NOT NULL AND @follow_demo_channel IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM payment_order p WHERE p.enterprise_id=@follow_demo_enterprise
      AND (p.order_no=CONCAT('PAY-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0')) OR p.idempotency_key=CONCAT('followup-demo-order-',d.seq))
  );

INSERT INTO payment_risk_event
 (enterprise_id,order_id,rule_code,risk_score,risk_level,reason_text,evidence_json,status)
SELECT @follow_demo_enterprise,p.id,d.risk_rule,d.risk_score,d.risk_level,CONCAT('待跟进演示 · ',d.risk_note),
       JSON_OBJECT('scenario',d.scenario,'origin','local_follow_up_demo'),IF(MOD(d.seq,3)=0,'REVIEWING','OPEN')
FROM follow_up_demo_fixture d
JOIN payment_order p ON p.enterprise_id=@follow_demo_enterprise AND p.order_no=CONCAT('PAY-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
WHERE NOT EXISTS (
    SELECT 1 FROM payment_risk_event r WHERE r.enterprise_id=p.enterprise_id AND r.order_id=p.id AND r.rule_code=d.risk_rule
);

INSERT INTO reconciliation_batch
 (enterprise_id,batch_no,channel_id,statement_date,platform_count,channel_count,matched_count,difference_count,status,executed_by,started_at,finished_at)
SELECT @follow_demo_enterprise,CONCAT('REC-FOLLOWUP-DEMO-',LPAD(d.recon_batch,2,'0')),@follow_demo_channel,CURDATE(),
       0,COUNT(*),0,COUNT(*),'COMPLETED',@follow_demo_admin,NOW(3),NOW(3)
FROM follow_up_demo_fixture d
WHERE @follow_demo_admin IS NOT NULL AND @follow_demo_channel IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM reconciliation_batch b WHERE b.enterprise_id=@follow_demo_enterprise
      AND b.batch_no=CONCAT('REC-FOLLOWUP-DEMO-',LPAD(d.recon_batch,2,'0'))
  )
GROUP BY d.recon_batch;

INSERT INTO channel_statement
 (enterprise_id,channel_id,statement_date,channel_transaction_no,order_no,amount,currency,transaction_time,raw_json,import_batch_no)
SELECT @follow_demo_enterprise,@follow_demo_channel,CURDATE(),CONCAT('CHANNEL-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0')),
       CONCAT('CHANNEL-ORDER-DEMO-',LPAD(d.seq,2,'0')),d.amount,'CNY',NOW(3),
       JSON_OBJECT('scenario',d.scenario,'origin','local_follow_up_demo'),CONCAT('STMT-FOLLOWUP-DEMO-',LPAD(d.recon_batch,2,'0'))
FROM follow_up_demo_fixture d
WHERE @follow_demo_admin IS NOT NULL AND @follow_demo_channel IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM channel_statement s WHERE s.channel_id=@follow_demo_channel
      AND s.channel_transaction_no=CONCAT('CHANNEL-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
  );

INSERT INTO reconciliation_detail
 (batch_id,statement_id,difference_type,platform_amount,channel_amount,status)
SELECT b.id,s.id,'CHANNEL_ONLY',NULL,s.amount,'OPEN'
FROM follow_up_demo_fixture d
JOIN reconciliation_batch b ON b.enterprise_id=@follow_demo_enterprise
 AND b.batch_no=CONCAT('REC-FOLLOWUP-DEMO-',LPAD(d.recon_batch,2,'0'))
JOIN channel_statement s ON s.enterprise_id=b.enterprise_id AND s.channel_id=b.channel_id
 AND s.channel_transaction_no=CONCAT('CHANNEL-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
WHERE NOT EXISTS (SELECT 1 FROM reconciliation_detail r WHERE r.batch_id=b.id AND r.statement_id=s.id);

INSERT INTO financing_need
 (enterprise_id,need_no,amount,currency,term_months,purpose,repayment_source,guarantee_type,max_annual_cost,
  urgency_level,expected_date,status,created_by,updated_by)
SELECT @follow_demo_enterprise,CONCAT('FN-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0')),d.amount,'CNY',6,
       CONCAT('待跟进演示 · ',d.scenario),'演示经营回款','信用担保',0.10,'NORMAL',
       DATE_ADD(CURDATE(),INTERVAL 30 DAY),'APPLIED',@follow_demo_admin,@follow_demo_admin
FROM follow_up_demo_fixture d
WHERE @follow_demo_admin IS NOT NULL AND @follow_demo_product IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM financing_need n WHERE n.enterprise_id=@follow_demo_enterprise
      AND n.need_no=CONCAT('FN-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
  );

INSERT INTO financing_match_result
 (enterprise_id,need_id,product_id,eligible,match_score,rank_no,estimated_annual_cost,risk_level,reason_json)
SELECT n.enterprise_id,n.id,@follow_demo_product,1,72+d.seq,1,0.051,'LOW',
       JSON_OBJECT('origin','local_follow_up_demo','reason','产品额度及期限符合演示需求')
FROM follow_up_demo_fixture d
JOIN financing_need n ON n.enterprise_id=@follow_demo_enterprise AND n.need_no=CONCAT('FN-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
WHERE @follow_demo_product IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM financing_match_result m WHERE m.need_id=n.id AND m.product_id=@follow_demo_product AND m.rule_version=1
  );

INSERT INTO financing_application
 (enterprise_id,application_no,need_id,product_id,match_result_id,owner_user_id,apply_amount,status,review_comment,submitted_at)
SELECT n.enterprise_id,CONCAT('APP-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0')),n.id,m.product_id,m.id,@follow_demo_admin,
       d.amount,d.application_status,CASE d.application_status
          WHEN 'SUPPLEMENT' THEN '演示待补件：请补充回款与资金用途依据。'
          WHEN 'REVIEWING' THEN '演示审核中：已进入人工核验队列。' END,NOW(3)
FROM follow_up_demo_fixture d
JOIN financing_need n ON n.enterprise_id=@follow_demo_enterprise AND n.need_no=CONCAT('FN-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
JOIN financing_match_result m ON m.need_id=n.id AND m.product_id=@follow_demo_product AND m.rule_version=1
WHERE @follow_demo_admin IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM financing_application a WHERE a.enterprise_id=n.enterprise_id
      AND a.application_no=CONCAT('APP-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
  );

INSERT INTO financing_application_progress
 (application_id,from_status,to_status,action_code,comment_text,operated_by,operated_at)
SELECT a.id,NULL,'SUBMITTED','SUBMIT','本地待跟进演示申请已提交。',@follow_demo_admin,a.submitted_at
FROM follow_up_demo_fixture d
JOIN financing_application a ON a.enterprise_id=@follow_demo_enterprise AND a.application_no=CONCAT('APP-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
WHERE @follow_demo_admin IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM financing_application_progress p WHERE p.application_id=a.id AND p.to_status='SUBMITTED'
  );

INSERT INTO financing_application_progress
 (application_id,from_status,to_status,action_code,comment_text,operated_by,operated_at)
SELECT a.id,'SUBMITTED',a.status,a.status,a.review_comment,@follow_demo_admin,a.updated_at
FROM follow_up_demo_fixture d
JOIN financing_application a ON a.enterprise_id=@follow_demo_enterprise AND a.application_no=CONCAT('APP-FOLLOWUP-DEMO-',LPAD(d.seq,2,'0'))
WHERE @follow_demo_admin IS NOT NULL AND a.status=d.application_status AND d.application_status IN ('SUPPLEMENT','REVIEWING')
  AND NOT EXISTS (
      SELECT 1 FROM financing_application_progress p WHERE p.application_id=a.id AND p.to_status=a.status
  );

DROP TEMPORARY TABLE follow_up_demo_fixture;
COMMIT;
