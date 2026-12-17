-- 仅供本地课程演示。上线或公开演示前必须删除默认账号或修改密码。

INSERT INTO enterprise
    (id, enterprise_code, enterprise_name, credit_code, industry_code, contact_name, contact_phone, status)
VALUES
    (1, 'DEMO001', '智融科技示例企业', '91310000DEMO000001', 'SOFTWARE', '项目负责人', '13800000000', 'ACTIVE');

INSERT INTO sys_user
    (id, enterprise_id, username, password_hash, real_name, status)
VALUES
    (1, 1, 'admin', '{noop}Admin@123', '演示管理员', 'ACTIVE'),
    (2, 1, 'finance', '{noop}Finance@123', '财务演示用户', 'ACTIVE'),
    (3, 1, 'financing', '{noop}Financing@123', '融资演示用户', 'ACTIVE'),
    (4, 1, 'payment', '{noop}Payment@123', '支付演示用户', 'ACTIVE'),
    (5, 1, 'ai', '{noop}Ai@LocalDemo', 'AI 演示用户', 'ACTIVE');

INSERT INTO sys_role
    (id, enterprise_id, role_code, role_name, data_scope, status)
VALUES
    (1, 1, 'ADMIN', '企业管理员', 'ENTERPRISE', 'ACTIVE'),
    (2, 1, 'FINANCE', '财务经理/会计', 'ENTERPRISE', 'ACTIVE'),
    (3, 1, 'FINANCING', '融资专员', 'ENTERPRISE', 'ACTIVE'),
    (4, 1, 'PAYMENT', '支付与风控专员', 'ENTERPRISE', 'ACTIVE'),
    (5, 1, 'AI_ADMIN', 'AI能力管理员', 'ENTERPRISE', 'ACTIVE'),
    (6, 1, 'AUDITOR', '审计员', 'ENTERPRISE', 'ACTIVE');

INSERT INTO sys_permission
    (id, parent_id, permission_code, permission_name, permission_type, route_path, sort_no, status)
VALUES
    (1, NULL, 'dashboard:view', '工作台', 'MENU', '/dashboard', 10, 'ACTIVE'),
    (2, NULL, 'finance:view', '财务管理', 'MENU', '/finance', 20, 'ACTIVE'),
    (3, NULL, 'report:view', '财务报表', 'MENU', '/reports', 30, 'ACTIVE'),
    (4, NULL, 'financing:view', '融资管理', 'MENU', '/financing', 40, 'ACTIVE'),
    (5, NULL, 'payment:view', '支付管理', 'MENU', '/payment', 50, 'ACTIVE'),
    (6, NULL, 'assistant:view', '智能助手', 'MENU', '/assistant', 60, 'ACTIVE'),
    (7, NULL, 'ai:view', 'AI能力中心', 'MENU', '/ai-center', 70, 'ACTIVE'),
    (8, NULL, 'system:view', '系统管理', 'MENU', '/system', 80, 'ACTIVE'),
    (9, NULL, 'monitor:view', '运行监控', 'MENU', '/monitor', 90, 'ACTIVE');

INSERT INTO sys_user_role (user_id, role_id, assigned_by) VALUES
    (1, 1, 1), (2, 2, 1), (3, 3, 1), (4, 4, 1), (5, 5, 1);

INSERT INTO sys_role_permission (role_id, permission_id) VALUES
    (1,1),(1,2),(1,3),(1,4),(1,5),(1,6),(1,7),(1,8),(1,9),
    (2,1),(2,2),(2,3),(2,5),(2,6),
    (3,1),(3,3),(3,4),(3,6),
    (4,1),(4,2),(4,5),(4,6),
    (5,1),(5,2),(5,3),(5,4),(5,5),(5,6),(5,7),
    (6,1),(6,2),(6,3),(6,4),(6,5),(6,7),(6,9);

INSERT INTO accounting_period
    (id, enterprise_id, period_year, period_month, start_date, end_date, status)
VALUES
    (1, 1, 2026, 9, '2026-09-01', '2026-09-30', 'OPEN'),
    (2, 1, 2026, 10, '2026-10-01', '2026-10-31', 'OPEN');

INSERT INTO account_subject
    (id, enterprise_id, parent_id, subject_code, subject_name, subject_type, balance_direction, level_no, created_by, updated_by)
VALUES
    (1,1,NULL,'1001','库存现金','ASSET','DEBIT',1,1,1),
    (2,1,NULL,'1002','银行存款','ASSET','DEBIT',1,1,1),
    (3,1,NULL,'1122','应收账款','ASSET','DEBIT',1,1,1),
    (4,1,NULL,'2202','应付账款','LIABILITY','CREDIT',1,1,1),
    (5,1,NULL,'6001','主营业务收入','REVENUE','CREDIT',1,1,1),
    (6,1,NULL,'6401','主营业务成本','EXPENSE','DEBIT',1,1,1),
    (7,1,NULL,'6602','管理费用','EXPENSE','DEBIT',1,1,1);

INSERT INTO finance_account
    (id, enterprise_id, account_code, account_name, account_type, bank_name, account_no_masked, currency, opening_balance)
VALUES
    (1,1,'BANK001','基本户','BANK','示例银行','**** **** **** 1001','CNY',500000.00),
    (2,1,'CASH001','现金账户','CASH',NULL,NULL,'CNY',20000.00);

INSERT INTO business_partner
    (id, enterprise_id, partner_code, partner_name, partner_type, status)
VALUES
    (1,1,'CUS001','示例客户A','CUSTOMER','ACTIVE'),
    (2,1,'SUP001','示例供应商A','SUPPLIER','ACTIVE');

INSERT INTO financing_product
    (id, enterprise_id, product_code, product_name, institution_name, product_type,
     min_amount, max_amount, min_term_months, max_term_months, annual_rate, fee_rate,
     guarantee_fee_rate, repayment_method, required_materials, status)
VALUES
    (1,NULL,'LOAN001','经营周转贷款','示例银行A','LOAN',100000,3000000,6,36,0.048000,0.003000,0,'EQUAL_PRINCIPAL_INTEREST',JSON_ARRAY('营业执照','近一年财务报表','银行流水'),'ACTIVE'),
    (2,NULL,'SCF001','应收账款融资','示例保理机构','SUPPLY_CHAIN',50000,5000000,3,12,0.055000,0.005000,0,'MATURITY',JSON_ARRAY('应收账款凭证','交易合同'),'ACTIVE'),
    (3,NULL,'EQUITY001','成长型股权融资','示例投资机构','EQUITY',1000000,20000000,NULL,NULL,NULL,0.010000,0,NULL,JSON_ARRAY('商业计划书','审计报告'),'ACTIVE');

INSERT INTO financing_product_rule
    (product_id, rule_code, rule_name, rule_type, field_code, operator_code, compare_value, score_weight, reject_reason, sort_no)
VALUES
    (1,'AMOUNT_RANGE','贷款金额范围','HARD','need.amount','BETWEEN','100000,3000000',NULL,'申请金额不在产品额度范围内',10),
    (1,'DEBT_RATIO','资产负债率评分','SCORE','metric.debt_ratio','LE','0.70',0.35,NULL,20),
    (1,'CASHFLOW','经营现金流评分','SCORE','metric.operating_cashflow','GT','0',0.35,NULL,30),
    (2,'RECEIVABLE','应收账款余额','HARD','metric.receivable_balance','GT','0',NULL,'缺少可融资应收账款',10);

INSERT INTO payment_channel
    (id, enterprise_id, channel_code, channel_name, supported_currencies, fee_rate, fixed_fee,
     single_limit, daily_limit, success_rate, avg_response_ms, risk_level, priority_no, status)
VALUES
    (1,NULL,'BANK_A','模拟银行A',JSON_ARRAY('CNY'),0.001000,1.00,500000.00,3000000.00,0.9800,500,'LOW',10,'ACTIVE'),
    (2,NULL,'BANK_B','模拟银行B',JSON_ARRAY('CNY'),0.000800,2.00,200000.00,2000000.00,0.9600,350,'LOW',20,'ACTIVE');

INSERT INTO knowledge_base
    (id, enterprise_id, base_code, base_name, description_text, embedding_model, vector_dimension, collection_name, created_by)
VALUES
    (1,1,'FINANCE_POLICY','财务与融资知识库','存放财务制度、融资产品说明和课程资料','text-embedding-v4',1024,'zhirong_enterprise_1',5);

INSERT INTO prompt_template
    (id, enterprise_id, scene_code, template_name, description_text)
VALUES
    (1,1,'FINANCE_QA','财务问答模板','基于授权财务数据和知识库回答'),
    (2,1,'REPORT_INTERPRET','报表解读模板','解释报表变化并提供引用'),
    (3,1,'FINANCING_EXPLAIN','融资解释模板','解释规则匹配、成本和风险');

INSERT INTO prompt_version
    (template_id, version_no, system_prompt, user_prompt_template, variables_json, status, published_by, published_at, created_by)
VALUES
    (1,1,'你是企业财务助手。只能依据授权数据和给定证据回答；证据不足时明确说明。','证据：{evidence}\n问题：{question}',JSON_ARRAY('evidence','question'),'PUBLISHED',5,CURRENT_TIMESTAMP(3),5);

INSERT INTO sys_dict_item (enterprise_id, dict_type, item_value, item_label, sort_no) VALUES
    (NULL,'RISK_LEVEL','LOW','低风险',10),
    (NULL,'RISK_LEVEL','MEDIUM','中风险',20),
    (NULL,'RISK_LEVEL','HIGH','高风险',30),
    (NULL,'CURRENCY','CNY','人民币',10),
    (NULL,'FINANCING_TYPE','LOAN','贷款',10),
    (NULL,'FINANCING_TYPE','EQUITY','股权融资',20),
    (NULL,'FINANCING_TYPE','SUPPLY_CHAIN','供应链金融',30);
