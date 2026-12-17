-- 融资业务身份、用户间虚拟借贷及股权融资事件（本地课程演示用途）
CREATE TABLE financing_participant (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    identity_type VARCHAR(20) NOT NULL COMMENT 'BORROWER/LENDER/INVESTOR',
    virtual_fund DECIMAL(18,2) NOT NULL DEFAULT 0,
    credit_score INT NOT NULL DEFAULT 70,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_financing_participant (enterprise_id,user_id,identity_type),
    KEY idx_participant_identity (enterprise_id,identity_type,status),
    CONSTRAINT fk_financing_participant_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_financing_participant_user FOREIGN KEY (user_id) REFERENCES sys_user(id),
    CONSTRAINT ck_financing_identity CHECK (identity_type IN ('BORROWER','LENDER','INVESTOR'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='融资业务参与者身份';

CREATE TABLE peer_loan (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    loan_no VARCHAR(40) NOT NULL,
    borrower_user_id BIGINT UNSIGNED NOT NULL,
    lender_user_id BIGINT UNSIGNED NOT NULL,
    principal DECIMAL(18,2) NOT NULL,
    annual_rate DECIMAL(10,6) NOT NULL,
    term_months INT NOT NULL,
    purpose VARCHAR(255) NOT NULL,
    repayment_source VARCHAR(255) NULL,
    guarantee_type VARCHAR(80) NULL,
    risk_score DECIMAL(8,2) NOT NULL DEFAULT 50,
    status VARCHAR(20) NOT NULL DEFAULT 'REQUESTED' COMMENT 'REQUESTED/APPROVED/REJECTED/DISBURSED/REPAID',
    review_comment VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    reviewed_at DATETIME(3) NULL,
    disbursed_at DATETIME(3) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_peer_loan_no (enterprise_id,loan_no),
    KEY idx_peer_loan_borrower (enterprise_id,borrower_user_id,status),
    KEY idx_peer_loan_lender (enterprise_id,lender_user_id,status),
    CONSTRAINT fk_peer_loan_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_peer_loan_borrower FOREIGN KEY (borrower_user_id) REFERENCES sys_user(id),
    CONSTRAINT fk_peer_loan_lender FOREIGN KEY (lender_user_id) REFERENCES sys_user(id),
    CONSTRAINT ck_peer_loan_principal CHECK (principal > 0),
    CONSTRAINT ck_peer_loan_term CHECK (term_months > 0),
    CONSTRAINT ck_peer_loan_status CHECK (status IN ('REQUESTED','APPROVED','REJECTED','DISBURSED','REPAID'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户间虚拟借贷订单';

CREATE TABLE equity_financing_event (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    event_no VARCHAR(40) NOT NULL,
    event_name VARCHAR(160) NOT NULL,
    target_amount DECIMAL(18,2) NOT NULL,
    raised_amount DECIMAL(18,2) NOT NULL DEFAULT 0,
    equity_percent DECIMAL(8,4) NOT NULL,
    pre_money_valuation DECIMAL(18,2) NOT NULL,
    min_investment DECIMAL(18,2) NOT NULL DEFAULT 10000,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    use_of_funds VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT 'DRAFT/OPEN/CLOSED',
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_equity_event_no (enterprise_id,event_no),
    KEY idx_equity_event_status (enterprise_id,status),
    CONSTRAINT fk_equity_event_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_equity_event_creator FOREIGN KEY (created_by) REFERENCES sys_user(id),
    CONSTRAINT ck_equity_target CHECK (target_amount > 0),
    CONSTRAINT ck_equity_dates CHECK (end_date >= start_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='股权融资事件';

CREATE TABLE equity_investment (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    event_id BIGINT UNSIGNED NOT NULL,
    investor_user_id BIGINT UNSIGNED NOT NULL,
    amount DECIMAL(18,2) NOT NULL,
    equity_percent DECIMAL(8,4) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED',
    invested_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_equity_investor_event (event_id,investor_user_id),
    KEY idx_equity_investment_user (investor_user_id,invested_at),
    CONSTRAINT fk_equity_investment_event FOREIGN KEY (event_id) REFERENCES equity_financing_event(id) ON DELETE CASCADE,
    CONSTRAINT fk_equity_investment_user FOREIGN KEY (investor_user_id) REFERENCES sys_user(id),
    CONSTRAINT ck_equity_investment_amount CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='股权融资投资记录';

INSERT INTO financing_participant(enterprise_id,user_id,identity_type,virtual_fund,credit_score) VALUES
 (1,2,'LENDER',3000000,88),(1,3,'BORROWER',0,76),(1,4,'LENDER',1200000,82),
 (1,4,'INVESTOR',800000,82),(1,5,'INVESTOR',1500000,90)
ON DUPLICATE KEY UPDATE virtual_fund=VALUES(virtual_fund),credit_score=VALUES(credit_score),status='ACTIVE';

INSERT INTO equity_financing_event(id,enterprise_id,event_no,event_name,target_amount,raised_amount,equity_percent,pre_money_valuation,min_investment,start_date,end_date,use_of_funds,status,created_by)
VALUES(1,1,'EQ-202610-001','智融科技 A 轮增长融资',2000000,650000,12.5000,14000000,50000,'2026-10-01','2026-12-31','产品研发、市场拓展与核心人才引进','OPEN',1)
ON DUPLICATE KEY UPDATE event_name=VALUES(event_name),target_amount=VALUES(target_amount),raised_amount=VALUES(raised_amount),status='OPEN';

INSERT INTO equity_investment(event_id,investor_user_id,amount,equity_percent,status) VALUES
 (1,5,400000,2.5000,'CONFIRMED'),(1,4,250000,1.5625,'CONFIRMED')
ON DUPLICATE KEY UPDATE amount=VALUES(amount),equity_percent=VALUES(equity_percent),status='CONFIRMED';
