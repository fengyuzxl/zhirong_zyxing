-- 融资模块演示数据：需求、匹配、成本、风险与申请进度
INSERT INTO financing_need (id,enterprise_id,need_no,amount,currency,term_months,purpose,repayment_source,guarantee_type,max_annual_cost,urgency_level,expected_date,status,created_by,updated_by) VALUES
 (1,1,'FN-202610-001',800000.00,'CNY',12,'补充经营周转资金','项目回款与经营现金流','信用担保',0.080000,'HIGH','2026-11-15','MATCHED',3,3),
 (2,1,'FN-202610-002',1500000.00,'CNY',24,'扩大研发团队与市场投入','未来销售回款','无担保',0.100000,'NORMAL','2027-01-20','APPLIED',3,3);

INSERT INTO financing_match_result (enterprise_id,need_id,product_id,rule_version,eligible,match_score,rank_no,estimated_annual_cost,risk_level,rejected_reason) VALUES
 (1,1,1,1,1,92.50,1,0.051000,'LOW',NULL),(1,1,2,1,1,86.00,2,0.060000,'MEDIUM',NULL),(1,1,3,1,0,NULL,NULL,NULL,NULL,'申请金额低于该股权融资产品最低额度'),
 (1,2,1,1,1,78.00,2,0.051000,'MEDIUM',NULL),(1,2,2,1,1,89.00,1,0.060000,'MEDIUM',NULL),(1,2,3,1,1,75.00,3,0.010000,'HIGH',NULL);

INSERT INTO financing_cost_plan (enterprise_id,need_id,product_id,principal,term_months,annual_rate,interest_amount,service_fee,guarantee_fee,other_fee,total_cost,annualized_cost,repayment_method) VALUES
 (1,1,1,800000.00,12,0.048000,38400.00,2400.00,0.00,0.00,40800.00,0.051000,'等额本息'),
 (1,1,2,800000.00,12,0.055000,44000.00,4000.00,0.00,0.00,48000.00,0.060000,'到期还本付息');

INSERT INTO financing_risk_profile (enterprise_id,need_id,risk_score,risk_level,solvency_score,cashflow_score,leverage_score,guarantee_score,attention_text) VALUES
 (1,1,28.00,'LOW',85.00,82.00,78.00,70.00,'现金流稳定，关注回款节奏与担保材料完整性。'),
 (1,2,56.00,'MEDIUM',75.00,68.00,62.00,45.00,'融资金额较高且无担保，建议补充未来订单和还款来源说明。');

INSERT INTO financing_application (id,enterprise_id,application_no,need_id,product_id,match_result_id,owner_user_id,apply_amount,status,submitted_at) VALUES
 (1,1,'APP-202610-001',2,2,5,3,1500000.00,'REVIEWING','2026-10-20 09:30:00.000');
INSERT INTO financing_application_progress (application_id,from_status,to_status,action_code,comment_text,operated_by) VALUES
 (1,NULL,'DRAFT','CREATE','创建融资申请',3),(1,'DRAFT','SUBMITTED','SUBMIT','已提交产品材料',3),(1,'SUBMITTED','REVIEWING','REVIEW','机构已受理，进入审核',1);
