ALTER TABLE financing_need
    ADD COLUMN recommendation_source VARCHAR(40) NULL COMMENT 'CASHFLOW_FORECAST/手工创建',
    ADD COLUMN recommendation_detail VARCHAR(500) NULL COMMENT '创建时的推荐依据摘要';

CREATE INDEX idx_financing_need_recommendation
    ON financing_need (enterprise_id, recommendation_source, status, created_at);
