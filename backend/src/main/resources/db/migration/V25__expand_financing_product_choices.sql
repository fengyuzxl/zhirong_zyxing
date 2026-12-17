-- 扩充可选融资方案，使不同金额、期限和用途可获得更多可比较的路径。
INSERT INTO financing_product
    (enterprise_id, product_code, product_name, institution_name, product_type,
     min_amount, max_amount, min_term_months, max_term_months, annual_rate, fee_rate,
     guarantee_fee_rate, repayment_method, required_materials, status)
SELECT NULL, 'LOAN002', '科技企业信用贷', '区域商业银行', 'LOAN',
       50000.00, 1500000.00, 3, 24, 0.052000, 0.001000,
       0.000000, 'EQUAL_PRINCIPAL_INTEREST', JSON_ARRAY('营业执照','纳税或经营证明','近六个月经营流水'), 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM financing_product WHERE product_code='LOAN002');

INSERT INTO financing_product
    (enterprise_id, product_code, product_name, institution_name, product_type,
     min_amount, max_amount, min_term_months, max_term_months, annual_rate, fee_rate,
     guarantee_fee_rate, repayment_method, required_materials, status)
SELECT NULL, 'SCF002', '订单履约融资', '供应链金融服务机构', 'SUPPLY_CHAIN',
       30000.00, 2000000.00, 3, 9, 0.058000, 0.004000,
       0.000000, 'MATURITY', JSON_ARRAY('订单或合同','履约进度材料','交易对手确认资料'), 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM financing_product WHERE product_code='SCF002');

INSERT INTO financing_product
    (enterprise_id, product_code, product_name, institution_name, product_type,
     min_amount, max_amount, min_term_months, max_term_months, annual_rate, fee_rate,
     guarantee_fee_rate, repayment_method, required_materials, status)
SELECT NULL, 'LOAN003', '设备更新贷款', '产业金融机构', 'LOAN',
       200000.00, 8000000.00, 12, 60, 0.039000, 0.002000,
       0.000000, 'EQUAL_PRINCIPAL_INTEREST', JSON_ARRAY('设备采购合同','设备清单','项目现金流说明'), 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM financing_product WHERE product_code='LOAN003');

INSERT INTO financing_product_rule
    (product_id, rule_code, rule_name, rule_type, field_code, operator_code, compare_value, reject_reason, sort_no)
SELECT p.id, 'AMOUNT_RANGE', '申请额度范围', 'HARD', 'need.amount', 'BETWEEN', CONCAT(p.min_amount, ',', p.max_amount), '申请金额不在产品额度范围内', 10
FROM financing_product p
WHERE p.product_code IN ('LOAN002','SCF002','LOAN003')
  AND NOT EXISTS (SELECT 1 FROM financing_product_rule r WHERE r.product_id=p.id AND r.rule_code='AMOUNT_RANGE');
