-- 第三阶段：财务、融资与支付风控的共享资金链路
ALTER TABLE financing_need
    ADD COLUMN source_business_type VARCHAR(40) NULL COMMENT 'CASHFLOW_GAP/PAYMENT_GAP/RECEIVABLE',
    ADD COLUMN source_business_id BIGINT UNSIGNED NULL COMMENT '触发该融资需求的财务或支付业务主键',
    ADD COLUMN source_business_no VARCHAR(64) NULL COMMENT '触发业务编号';

ALTER TABLE payment_order
    ADD COLUMN funding_application_id BIGINT UNSIGNED NULL COMMENT '本次支付使用的已放款融资申请';

ALTER TABLE payment_order
    ADD CONSTRAINT fk_payment_order_funding_application
    FOREIGN KEY (funding_application_id) REFERENCES financing_application(id);

CREATE INDEX idx_financing_need_source_business
    ON financing_need(enterprise_id, source_business_type, source_business_id, status);
CREATE INDEX idx_payment_order_funding_application
    ON payment_order(enterprise_id, funding_application_id, status);

CREATE TABLE fund_usage_allocation (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    financing_application_id BIGINT UNSIGNED NOT NULL,
    payment_order_id BIGINT UNSIGNED NOT NULL,
    payment_transaction_id BIGINT UNSIGNED NULL,
    allocation_amount DECIMAL(18,2) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED' COMMENT 'CONFIRMED/REVERSED',
    allocated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_fund_usage_payment (payment_order_id),
    KEY idx_fund_usage_application (enterprise_id, financing_application_id, status),
    CONSTRAINT fk_fund_usage_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_fund_usage_application FOREIGN KEY (financing_application_id) REFERENCES financing_application(id),
    CONSTRAINT fk_fund_usage_order FOREIGN KEY (payment_order_id) REFERENCES payment_order(id),
    CONSTRAINT fk_fund_usage_transaction FOREIGN KEY (payment_transaction_id) REFERENCES payment_transaction(id),
    CONSTRAINT ck_fund_usage_amount CHECK (allocation_amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='融资放款资金用于支付的分配记录';
