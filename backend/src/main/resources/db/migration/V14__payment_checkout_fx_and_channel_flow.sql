-- 支付收银台、跨境结算汇率与渠道交互。真实网关密钥仅由后端环境变量读取。
ALTER TABLE payment_order
    ADD COLUMN settlement_currency CHAR(3) NOT NULL DEFAULT 'CNY' AFTER currency,
    ADD COLUMN fx_rate DECIMAL(18,8) NOT NULL DEFAULT 1.00000000 AFTER settlement_currency,
    ADD COLUMN settlement_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 AFTER fx_rate,
    ADD COLUMN route_reason VARCHAR(500) NULL AFTER payment_method_id;

CREATE TABLE payment_fx_rate (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    base_currency CHAR(3) NOT NULL,
    quote_currency CHAR(3) NOT NULL,
    rate DECIMAL(18,8) NOT NULL,
    rate_source VARCHAR(40) NOT NULL DEFAULT 'DEMO_RATE',
    effective_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    expires_at DATETIME(3) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    PRIMARY KEY(id), UNIQUE KEY uk_fx_pair_time(base_currency,quote_currency,effective_at),
    KEY idx_fx_pair_status(base_currency,quote_currency,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='支付结算汇率';

CREATE TABLE payment_checkout (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    order_id BIGINT UNSIGNED NOT NULL,
    payment_method_id BIGINT UNSIGNED NOT NULL,
    checkout_no VARCHAR(64) NOT NULL,
    checkout_type VARCHAR(30) NOT NULL COMMENT 'QR/REDIRECT/BANK',
    state VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/CONFIRMED/EXPIRED/CANCELLED/FAILED',
    qr_payload VARCHAR(500) NULL,
    redirect_url VARCHAR(500) NULL,
    payer_reference_masked VARCHAR(100) NULL,
    expires_at DATETIME(3) NOT NULL,
    confirmed_at DATETIME(3) NULL,
    callback_payload JSON NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY(id), UNIQUE KEY uk_checkout_no(checkout_no),
    KEY idx_checkout_order_state(order_id,state),
    CONSTRAINT fk_checkout_enterprise FOREIGN KEY(enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_checkout_order FOREIGN KEY(order_id) REFERENCES payment_order(id),
    CONSTRAINT fk_checkout_method FOREIGN KEY(payment_method_id) REFERENCES payment_method(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='支付收银台会话';

INSERT INTO payment_fx_rate(base_currency,quote_currency,rate,rate_source,effective_at,status) VALUES
 ('USD','CNY',7.18000000,'DEMO_RATE',CURRENT_TIMESTAMP(3),'ACTIVE'),
 ('EUR','CNY',7.82000000,'DEMO_RATE',CURRENT_TIMESTAMP(3),'ACTIVE'),
 ('HKD','CNY',0.92000000,'DEMO_RATE',CURRENT_TIMESTAMP(3),'ACTIVE');

INSERT INTO payment_channel (id,enterprise_id,channel_code,channel_name,supported_currencies,fee_rate,fixed_fee,single_limit,daily_limit,success_rate,avg_response_ms,risk_level,priority_no,status) VALUES
 (5,NULL,'CROSS_BORDER_SIM','模拟跨境结算',JSON_ARRAY('USD','EUR','HKD'),0.012000,12.00,100000.00,500000.00,0.9650,900,'MEDIUM',30,'ACTIVE');
INSERT INTO payment_method (enterprise_id,method_code,method_name,method_type,channel_id,display_text,status) VALUES
 (1,'CROSS_BORDER','跨境结算支付','THIRD_PARTY',5,'跨境结算 · 含汇率换算与到账金额试算','ACTIVE');
