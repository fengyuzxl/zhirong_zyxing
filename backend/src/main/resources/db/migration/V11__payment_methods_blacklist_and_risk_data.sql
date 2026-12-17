-- 支付方式、收款方、黑名单及风控案例
CREATE TABLE payment_method (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    method_code VARCHAR(40) NOT NULL,
    method_name VARCHAR(100) NOT NULL,
    method_type VARCHAR(30) NOT NULL COMMENT 'BANK_CARD/THIRD_PARTY/DIGITAL_CURRENCY',
    channel_id BIGINT UNSIGNED NOT NULL,
    display_text VARCHAR(160) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    PRIMARY KEY (id), UNIQUE KEY uk_payment_method_code (enterprise_id,method_code),
    CONSTRAINT fk_method_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_method_channel FOREIGN KEY (channel_id) REFERENCES payment_channel(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE payment_blacklist (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    partner_id BIGINT UNSIGNED NOT NULL,
    reason_text VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY(id), UNIQUE KEY uk_blacklist_partner(enterprise_id,partner_id),
    CONSTRAINT fk_blacklist_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_blacklist_partner FOREIGN KEY (partner_id) REFERENCES business_partner(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE payment_order ADD COLUMN payment_method_id BIGINT UNSIGNED NULL AFTER selected_channel_id,
  ADD CONSTRAINT fk_payment_order_method FOREIGN KEY (payment_method_id) REFERENCES payment_method(id);

INSERT INTO payment_channel (id,enterprise_id,channel_code,channel_name,supported_currencies,fee_rate,fixed_fee,single_limit,daily_limit,success_rate,avg_response_ms,risk_level,priority_no,status) VALUES
 (3,NULL,'ALIPAY_SIM','模拟支付宝',JSON_ARRAY('CNY'),0.006000,0.00,200000.00,1000000.00,0.9900,180,'LOW',5,'ACTIVE'),
 (4,NULL,'WECHAT_SIM','模拟微信支付',JSON_ARRAY('CNY'),0.006000,0.00,200000.00,1000000.00,0.9850,220,'LOW',6,'ACTIVE');
INSERT INTO payment_method (enterprise_id,method_code,method_name,method_type,channel_id,display_text,status) VALUES
 (1,'ALIPAY','支付宝支付','THIRD_PARTY',3,'支付宝 · 扫码或账户付款','ACTIVE'),
 (1,'WECHAT','微信支付','THIRD_PARTY',4,'微信支付 · 扫码付款','ACTIVE'),
 (1,'BANK_CARD','企业网银','BANK_CARD',1,'企业网银 · 模拟银行A','ACTIVE'),
 (1,'BANK_B','备用网银','BANK_CARD',2,'企业网银 · 模拟银行B','ACTIVE');

INSERT INTO business_partner (id,enterprise_id,partner_code,partner_name,partner_type,status) VALUES
 (3,1,'SUP002','示例供应商B','SUPPLIER','ACTIVE'),(4,1,'SUP003','风险供应商C','SUPPLIER','ACTIVE');
INSERT INTO payment_blacklist (enterprise_id,partner_id,reason_text,status) VALUES (1,4,'历史交易存在异常退单，需人工复核','ACTIVE');

INSERT INTO payment_order (id,enterprise_id,order_no,payee_partner_id,payee_account_masked,amount,currency,purpose,selected_channel_id,payment_method_id,status,idempotency_key,created_by) VALUES
 (4,1,'PAY-202610-004',3,'**** 6008',68000.00,'CNY','供应商B服务款',3,1,'SUCCESS','seed-payment-004',4),
 (5,1,'PAY-202610-005',4,'**** 4339',220000.00,'CNY','风险供应商采购款',2,4,'SUBMITTED','seed-payment-005',4);
INSERT INTO payment_risk_event (enterprise_id,order_id,transaction_id,rule_code,risk_score,risk_level,reason_text,status) VALUES
 (1,1,1,'NIGHT_PAYMENT',65.00,'MEDIUM','订单在夜间支付窗口发起，建议人工确认资金用途。','OPEN'),
 (1,2,2,'ABNORMAL_CHANNEL',55.00,'MEDIUM','备用网银成功率低于推荐阈值，建议核验渠道状态。','OPEN'),
 (1,2,2,'HIGH_FREQUENCY',72.00,'HIGH','同一收款方短期内连续出现多笔支付申请。','OPEN'),
 (1,4,NULL,'DUPLICATE_PAYMENT',78.00,'HIGH','与历史服务款存在相近金额和用途，建议确认是否重复付款。','OPEN'),
 (1,5,NULL,'BLACKLIST',95.00,'HIGH','收款方命中企业黑名单，支付前必须人工放行或拒绝。','OPEN');
