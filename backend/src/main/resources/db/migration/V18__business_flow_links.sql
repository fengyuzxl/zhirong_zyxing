-- 第二阶段：跨融资、支付和财务模块的统一业务链路
CREATE TABLE business_flow_link (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    source_id BIGINT UNSIGNED NOT NULL,
    target_type VARCHAR(40) NOT NULL,
    target_id BIGINT UNSIGNED NOT NULL,
    link_type VARCHAR(40) NOT NULL,
    business_no VARCHAR(64) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_business_flow_link (enterprise_id,source_type,source_id,target_type,target_id,link_type),
    KEY idx_business_flow_source (enterprise_id,source_type,source_id),
    KEY idx_business_flow_target (enterprise_id,target_type,target_id),
    CONSTRAINT fk_business_flow_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='跨模块业务数据链路';

-- 金融、支付来源写入 cash_transaction 时使用以下来源类型：PAYMENT、FINANCING、EQUITY。
