-- 财务数据、报表与异常检测

CREATE TABLE account_subject (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    parent_id BIGINT UNSIGNED NULL,
    subject_code VARCHAR(32) NOT NULL,
    subject_name VARCHAR(100) NOT NULL,
    subject_type VARCHAR(20) NOT NULL COMMENT 'ASSET/LIABILITY/EQUITY/REVENUE/EXPENSE',
    balance_direction VARCHAR(10) NOT NULL COMMENT 'DEBIT/CREDIT',
    level_no INT NOT NULL DEFAULT 1,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_by BIGINT UNSIGNED NOT NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    version INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_subject_tenant_code (enterprise_id, subject_code),
    KEY idx_subject_parent (parent_id),
    CONSTRAINT fk_subject_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_subject_parent FOREIGN KEY (parent_id) REFERENCES account_subject(id),
    CONSTRAINT ck_subject_type CHECK (subject_type IN ('ASSET','LIABILITY','EQUITY','REVENUE','EXPENSE')),
    CONSTRAINT ck_subject_direction CHECK (balance_direction IN ('DEBIT','CREDIT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会计科目';

CREATE TABLE accounting_period (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    period_year SMALLINT NOT NULL,
    period_month TINYINT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
    closed_by BIGINT UNSIGNED NULL,
    closed_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_period_tenant_year_month (enterprise_id, period_year, period_month),
    KEY idx_period_tenant_status (enterprise_id, status),
    CONSTRAINT fk_period_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT ck_period_month CHECK (period_month BETWEEN 1 AND 12),
    CONSTRAINT ck_period_dates CHECK (end_date >= start_date),
    CONSTRAINT ck_period_status CHECK (status IN ('OPEN','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会计期间';

CREATE TABLE finance_account (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    account_code VARCHAR(32) NOT NULL,
    account_name VARCHAR(100) NOT NULL,
    account_type VARCHAR(20) NOT NULL COMMENT 'CASH/BANK/OTHER',
    bank_name VARCHAR(120) NULL,
    account_no_masked VARCHAR(64) NULL,
    currency CHAR(3) NOT NULL DEFAULT 'CNY',
    opening_balance DECIMAL(18,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_fin_account_tenant_code (enterprise_id, account_code),
    CONSTRAINT fk_fin_account_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='现金/银行账户';

CREATE TABLE business_partner (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    partner_code VARCHAR(32) NOT NULL,
    partner_name VARCHAR(160) NOT NULL,
    partner_type VARCHAR(20) NOT NULL COMMENT 'CUSTOMER/SUPPLIER/BOTH',
    credit_code VARCHAR(32) NULL,
    contact_name VARCHAR(64) NULL,
    contact_phone VARCHAR(32) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_partner_tenant_code (enterprise_id, partner_code),
    KEY idx_partner_tenant_name (enterprise_id, partner_name),
    CONSTRAINT fk_partner_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT ck_partner_type CHECK (partner_type IN ('CUSTOMER','SUPPLIER','BOTH'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='客户和供应商';

CREATE TABLE voucher (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    period_id BIGINT UNSIGNED NOT NULL,
    voucher_no VARCHAR(40) NOT NULL,
    voucher_date DATE NOT NULL,
    summary VARCHAR(255) NOT NULL,
    total_debit DECIMAL(18,2) NOT NULL DEFAULT 0.00,
    total_credit DECIMAL(18,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/SUBMITTED/APPROVED/VOID',
    attachment_count INT NOT NULL DEFAULT 0,
    submitted_by BIGINT UNSIGNED NULL,
    submitted_at DATETIME(3) NULL,
    approved_by BIGINT UNSIGNED NULL,
    approved_at DATETIME(3) NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_by BIGINT UNSIGNED NOT NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    version INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_voucher_tenant_no (enterprise_id, voucher_no),
    KEY idx_voucher_tenant_date (enterprise_id, voucher_date),
    KEY idx_voucher_period_status (period_id, status),
    CONSTRAINT fk_voucher_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_voucher_period FOREIGN KEY (period_id) REFERENCES accounting_period(id),
    CONSTRAINT ck_voucher_balance CHECK (total_debit = total_credit),
    CONSTRAINT ck_voucher_status CHECK (status IN ('DRAFT','SUBMITTED','APPROVED','VOID'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会计凭证';

CREATE TABLE voucher_entry (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    voucher_id BIGINT UNSIGNED NOT NULL,
    line_no INT NOT NULL,
    subject_id BIGINT UNSIGNED NOT NULL,
    line_summary VARCHAR(255) NULL,
    debit_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00,
    credit_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00,
    partner_id BIGINT UNSIGNED NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_voucher_entry_line (voucher_id, line_no),
    KEY idx_entry_subject (subject_id),
    CONSTRAINT fk_entry_voucher FOREIGN KEY (voucher_id) REFERENCES voucher(id) ON DELETE CASCADE,
    CONSTRAINT fk_entry_subject FOREIGN KEY (subject_id) REFERENCES account_subject(id),
    CONSTRAINT fk_entry_partner FOREIGN KEY (partner_id) REFERENCES business_partner(id),
    CONSTRAINT ck_entry_one_side CHECK (
        (debit_amount > 0 AND credit_amount = 0) OR
        (credit_amount > 0 AND debit_amount = 0)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='凭证分录';

CREATE TABLE cash_transaction (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    account_id BIGINT UNSIGNED NOT NULL,
    transaction_no VARCHAR(64) NOT NULL,
    transaction_date DATE NOT NULL,
    direction VARCHAR(10) NOT NULL COMMENT 'IN/OUT',
    category_code VARCHAR(32) NULL,
    partner_id BIGINT UNSIGNED NULL,
    amount DECIMAL(18,2) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'CNY',
    source_type VARCHAR(20) NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL/IMPORT/PAYMENT',
    source_id BIGINT UNSIGNED NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED',
    remark VARCHAR(255) NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_cash_tenant_no (enterprise_id, transaction_no),
    KEY idx_cash_tenant_date (enterprise_id, transaction_date),
    KEY idx_cash_account_date (account_id, transaction_date),
    CONSTRAINT fk_cash_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_cash_account FOREIGN KEY (account_id) REFERENCES finance_account(id),
    CONSTRAINT fk_cash_partner FOREIGN KEY (partner_id) REFERENCES business_partner(id),
    CONSTRAINT ck_cash_direction CHECK (direction IN ('IN','OUT')),
    CONSTRAINT ck_cash_amount CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='收支流水';

CREATE TABLE receivable_payable (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    business_no VARCHAR(64) NOT NULL,
    business_type VARCHAR(20) NOT NULL COMMENT 'RECEIVABLE/PAYABLE',
    partner_id BIGINT UNSIGNED NOT NULL,
    occurrence_date DATE NOT NULL,
    due_date DATE NULL,
    total_amount DECIMAL(18,2) NOT NULL,
    settled_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00,
    currency CHAR(3) NOT NULL DEFAULT 'CNY',
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/PARTIAL/SETTLED/OVERDUE/CANCELLED',
    source_type VARCHAR(32) NULL,
    source_id BIGINT UNSIGNED NULL,
    remark VARCHAR(255) NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    version INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rp_tenant_no (enterprise_id, business_no),
    KEY idx_rp_tenant_type_status (enterprise_id, business_type, status),
    KEY idx_rp_due_date (enterprise_id, due_date),
    CONSTRAINT fk_rp_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_rp_partner FOREIGN KEY (partner_id) REFERENCES business_partner(id),
    CONSTRAINT ck_rp_type CHECK (business_type IN ('RECEIVABLE','PAYABLE')),
    CONSTRAINT ck_rp_amount CHECK (total_amount > 0 AND settled_amount >= 0 AND settled_amount <= total_amount)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='应收应付';

CREATE TABLE finance_import_batch (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    import_type VARCHAR(32) NOT NULL,
    file_id BIGINT UNSIGNED NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PROCESSING/SUCCESS/PARTIAL/FAILED',
    total_count INT NOT NULL DEFAULT 0,
    success_count INT NOT NULL DEFAULT 0,
    failure_count INT NOT NULL DEFAULT 0,
    started_at DATETIME(3) NULL,
    finished_at DATETIME(3) NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_import_tenant_time (enterprise_id, created_at),
    CONSTRAINT fk_import_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_import_file FOREIGN KEY (file_id) REFERENCES file_object(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='财务导入批次';

CREATE TABLE finance_import_error (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    batch_id BIGINT UNSIGNED NOT NULL,
    row_no INT NOT NULL,
    field_name VARCHAR(64) NULL,
    raw_value VARCHAR(500) NULL,
    error_code VARCHAR(64) NOT NULL,
    error_message VARCHAR(500) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_import_error_batch_row (batch_id, row_no),
    CONSTRAINT fk_import_error_batch FOREIGN KEY (batch_id) REFERENCES finance_import_batch(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='财务导入错误';

CREATE TABLE report_snapshot (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    period_id BIGINT UNSIGNED NOT NULL,
    report_type VARCHAR(24) NOT NULL COMMENT 'BALANCE_SHEET/INCOME/CASH_FLOW',
    report_version INT NOT NULL DEFAULT 1,
    status VARCHAR(20) NOT NULL DEFAULT 'GENERATED',
    report_json JSON NOT NULL,
    generated_by BIGINT UNSIGNED NOT NULL,
    generated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_report_period_type_version (enterprise_id, period_id, report_type, report_version),
    KEY idx_report_tenant_period (enterprise_id, period_id),
    CONSTRAINT fk_report_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_report_period FOREIGN KEY (period_id) REFERENCES accounting_period(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='三大报表快照';

CREATE TABLE finance_metric (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    period_id BIGINT UNSIGNED NOT NULL,
    metric_code VARCHAR(64) NOT NULL,
    metric_name VARCHAR(100) NOT NULL,
    metric_value DECIMAL(24,8) NOT NULL,
    unit VARCHAR(20) NULL,
    formula_text VARCHAR(500) NULL,
    input_json JSON NULL,
    calculated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_metric_period_code (enterprise_id, period_id, metric_code),
    CONSTRAINT fk_metric_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_metric_period FOREIGN KEY (period_id) REFERENCES accounting_period(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='财务指标';

CREATE TABLE finance_anomaly (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    anomaly_type VARCHAR(40) NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    source_id BIGINT UNSIGNED NULL,
    risk_level VARCHAR(20) NOT NULL,
    title VARCHAR(160) NOT NULL,
    detail_text TEXT NULL,
    evidence_json JSON NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CONFIRMED/IGNORED/CLOSED',
    handled_by BIGINT UNSIGNED NULL,
    handled_at DATETIME(3) NULL,
    handle_comment VARCHAR(500) NULL,
    detected_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_anomaly_tenant_status (enterprise_id, status, detected_at),
    CONSTRAINT fk_anomaly_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT ck_anomaly_risk CHECK (risk_level IN ('LOW','MEDIUM','HIGH'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='财务异常';

