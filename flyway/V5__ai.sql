-- AI能力中心、知识库、对话、模型调用与人工复核

CREATE TABLE knowledge_base (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    base_code VARCHAR(40) NOT NULL,
    base_name VARCHAR(120) NOT NULL,
    description_text VARCHAR(500) NULL,
    embedding_model VARCHAR(100) NOT NULL,
    vector_dimension INT NOT NULL,
    collection_name VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_kb_tenant_code (enterprise_id, base_code),
    CONSTRAINT fk_kb_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库';

CREATE TABLE knowledge_document (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    knowledge_base_id BIGINT UNSIGNED NOT NULL,
    file_id BIGINT UNSIGNED NOT NULL,
    document_name VARCHAR(255) NOT NULL,
    document_type VARCHAR(40) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'UPLOADED' COMMENT 'UPLOADED/PARSING/EMBEDDING/READY/FAILED/DELETED',
    page_count INT NULL,
    chunk_count INT NOT NULL DEFAULT 0,
    error_message VARCHAR(1000) NULL,
    uploaded_by BIGINT UNSIGNED NOT NULL,
    uploaded_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at DATETIME(3) NULL,
    PRIMARY KEY (id),
    KEY idx_doc_kb_status (knowledge_base_id, status),
    KEY idx_doc_tenant_time (enterprise_id, uploaded_at),
    CONSTRAINT fk_doc_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_doc_kb FOREIGN KEY (knowledge_base_id) REFERENCES knowledge_base(id),
    CONSTRAINT fk_doc_file FOREIGN KEY (file_id) REFERENCES file_object(id),
    CONSTRAINT fk_doc_user FOREIGN KEY (uploaded_by) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识文档';

CREATE TABLE knowledge_chunk (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    document_id BIGINT UNSIGNED NOT NULL,
    chunk_no INT NOT NULL,
    page_no INT NULL,
    heading_text VARCHAR(500) NULL,
    content_text MEDIUMTEXT NOT NULL,
    content_hash CHAR(64) NOT NULL,
    vector_point_id VARCHAR(100) NULL COMMENT 'Qdrant point ID',
    token_count INT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'READY',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_chunk_document_no (document_id, chunk_no),
    UNIQUE KEY uk_chunk_vector_point (vector_point_id),
    KEY idx_chunk_tenant_document (enterprise_id, document_id),
    CONSTRAINT fk_chunk_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_chunk_document FOREIGN KEY (document_id) REFERENCES knowledge_document(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识文档片段元数据；向量保存在Qdrant';

CREATE TABLE prompt_template (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NULL COMMENT 'NULL表示系统模板',
    scene_code VARCHAR(64) NOT NULL,
    template_name VARCHAR(120) NOT NULL,
    description_text VARCHAR(500) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_prompt_scene_name (enterprise_id, scene_code, template_name),
    CONSTRAINT fk_prompt_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='提示词模板';

CREATE TABLE prompt_version (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    template_id BIGINT UNSIGNED NOT NULL,
    version_no INT NOT NULL,
    system_prompt MEDIUMTEXT NOT NULL,
    user_prompt_template MEDIUMTEXT NOT NULL,
    variables_json JSON NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/RETIRED',
    published_by BIGINT UNSIGNED NULL,
    published_at DATETIME(3) NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_prompt_version (template_id, version_no),
    CONSTRAINT fk_prompt_version_template FOREIGN KEY (template_id) REFERENCES prompt_template(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='提示词版本';

CREATE TABLE ai_conversation (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    scene_code VARCHAR(64) NOT NULL,
    title VARCHAR(200) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_conversation_user_time (enterprise_id, user_id, updated_at),
    CONSTRAINT fk_conversation_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_conversation_user FOREIGN KEY (user_id) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI会话';

CREATE TABLE ai_message (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT UNSIGNED NOT NULL,
    role_code VARCHAR(20) NOT NULL COMMENT 'SYSTEM/USER/ASSISTANT/TOOL',
    content_text MEDIUMTEXT NOT NULL,
    citation_json JSON NULL,
    tool_call_json JSON NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_message_conversation_time (conversation_id, created_at),
    CONSTRAINT fk_message_conversation FOREIGN KEY (conversation_id) REFERENCES ai_conversation(id) ON DELETE CASCADE,
    CONSTRAINT ck_message_role CHECK (role_code IN ('SYSTEM','USER','ASSISTANT','TOOL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI会话消息';

CREATE TABLE ai_call_log (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    conversation_id BIGINT UNSIGNED NULL,
    scene_code VARCHAR(64) NOT NULL,
    provider_code VARCHAR(40) NOT NULL,
    model_name VARCHAR(100) NOT NULL,
    prompt_version_id BIGINT UNSIGNED NULL,
    request_id VARCHAR(100) NULL,
    input_summary VARCHAR(1000) NULL,
    output_summary VARCHAR(1000) NULL,
    input_tokens INT NULL,
    output_tokens INT NULL,
    latency_ms INT NULL,
    estimated_cost DECIMAL(18,8) NULL,
    citation_count INT NOT NULL DEFAULT 0,
    result_status VARCHAR(20) NOT NULL COMMENT 'SUCCESS/FAILED/TIMEOUT/FALLBACK',
    error_code VARCHAR(64) NULL,
    error_message VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_ai_call_tenant_time (enterprise_id, created_at),
    KEY idx_ai_call_scene_status (scene_code, result_status),
    CONSTRAINT fk_ai_call_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_ai_call_user FOREIGN KEY (user_id) REFERENCES sys_user(id),
    CONSTRAINT fk_ai_call_conversation FOREIGN KEY (conversation_id) REFERENCES ai_conversation(id),
    CONSTRAINT fk_ai_call_prompt_version FOREIGN KEY (prompt_version_id) REFERENCES prompt_version(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='大模型调用审计';

CREATE TABLE ai_review (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id BIGINT UNSIGNED NOT NULL,
    call_log_id BIGINT UNSIGNED NOT NULL,
    review_type VARCHAR(40) NOT NULL,
    risk_level VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACCEPTED/MODIFIED/REJECTED',
    original_output MEDIUMTEXT NOT NULL,
    revised_output MEDIUMTEXT NULL,
    review_comment VARCHAR(1000) NULL,
    reviewed_by BIGINT UNSIGNED NULL,
    reviewed_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_ai_review_tenant_status (enterprise_id, status, created_at),
    CONSTRAINT fk_ai_review_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_ai_review_call FOREIGN KEY (call_log_id) REFERENCES ai_call_log(id),
    CONSTRAINT fk_ai_review_user FOREIGN KEY (reviewed_by) REFERENCES sys_user(id),
    CONSTRAINT ck_ai_review_risk CHECK (risk_level IN ('LOW','MEDIUM','HIGH'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI人工复核';

