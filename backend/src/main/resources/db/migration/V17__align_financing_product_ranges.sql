-- 对齐演示融资需求与产品额度，并修正已保存评估的可申请状态

ALTER TABLE financing_need DROP CHECK ck_need_status;
ALTER TABLE financing_need ADD CONSTRAINT ck_need_status CHECK (status IN ('DRAFT','SUBMITTED','MATCHED','NO_MATCH','APPLIED','CLOSED','WITHDRAWN'));

-- 小额周转需求可从 ¥100 起申请；股权产品覆盖大额战略融资需求。
UPDATE financing_product SET min_amount=100.00,max_amount=3000000.00 WHERE product_code='LOAN001';
UPDATE financing_product SET min_amount=100.00,max_amount=5000000.00 WHERE product_code='SCF001';
UPDATE financing_product SET min_amount=1000000.00,max_amount=2000000000.00 WHERE product_code='EQUITY001';

UPDATE financing_product_rule r
JOIN financing_product p ON p.id=r.product_id
SET r.compare_value='100,3000000'
WHERE p.product_code='LOAN001' AND r.rule_code='AMOUNT_RANGE';

-- 让已评估的历史需求立即按新额度生效，无需删除或重新创建需求。
UPDATE financing_match_result m
JOIN financing_need n ON n.id=m.need_id
JOIN financing_product p ON p.id=m.product_id
SET m.eligible=1,
    m.match_score=CASE p.product_code WHEN 'LOAN001' THEN 88.00 WHEN 'SCF001' THEN 84.00 WHEN 'EQUITY001' THEN 90.00 ELSE m.match_score END,
    m.rank_no=CASE p.product_code WHEN 'LOAN001' THEN 1 WHEN 'SCF001' THEN 2 WHEN 'EQUITY001' THEN 1 ELSE m.rank_no END,
    m.estimated_annual_cost=COALESCE(p.annual_rate,0)+COALESCE(p.fee_rate,0)+COALESCE(p.guarantee_fee_rate,0),
    m.risk_level=COALESCE(m.risk_level,'LOW'),
    m.rejected_reason=NULL,
    m.calculated_at=CURRENT_TIMESTAMP(3)
WHERE p.status='ACTIVE'
  AND n.amount BETWEEN p.min_amount AND p.max_amount
  AND (p.min_term_months IS NULL OR n.term_months>=p.min_term_months)
  AND (p.max_term_months IS NULL OR n.term_months<=p.max_term_months)
  AND (n.max_annual_cost IS NULL OR n.max_annual_cost=0 OR COALESCE(p.annual_rate,0)+COALESCE(p.fee_rate,0)+COALESCE(p.guarantee_fee_rate,0)<=n.max_annual_cost);

UPDATE financing_need n
SET n.status='MATCHED'
WHERE n.status IN ('SUBMITTED','MATCHED','NO_MATCH')
  AND EXISTS (SELECT 1 FROM financing_match_result m WHERE m.need_id=n.id AND m.eligible=1);

UPDATE financing_need n
SET n.status='NO_MATCH'
WHERE n.status IN ('SUBMITTED','MATCHED')
  AND NOT EXISTS (SELECT 1 FROM financing_match_result m WHERE m.need_id=n.id AND m.eligible=1);
