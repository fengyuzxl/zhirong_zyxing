-- 智融财脑：系统基础、权限、文件与审计
-- MySQL 8.4 / utf8mb4 / InnoDB

CREATE TABLE enterprise (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '企业ID',
    enterprise_code     VARCHAR(32) NOT NULL COMMENT '企业编码',
    enterprise_name     VARCHAR(120) NOT NULL COMMENT '企业名称',
    credit_code         VARCHAR(32) NULL COMMENT '统一社会信用代码',
    industry_code       VARCHAR(32) NULL COMMENT '行业编码',
    contact_name        VARCHAR(64) NULL COMMENT '联系人',
    contact_phone       VARCHAR(32) NULL COMMENT '联系电话',
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    created_by          BIGINT UNSIGNED NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_by          BIGINT UNSIGNED NULL,
    updated_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    version             INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_enterprise_code (enterprise_code),
    UNIQUE KEY uk_enterprise_credit_code (credit_code),
    KEY idx_enterprise_status (status),
    CONSTRAINT ck_enterprise_status CHECK (status IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='企业/租户';

CREATE TABLE sys_user (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id       BIGINT UNSIGNED NOT NULL,
    username            VARCHAR(64) NOT NULL,
    password_hash       VARCHAR(255) NOT NULL COMMENT 'BCrypt或DelegatingPasswordEncoder格式',
    real_name           VARCHAR(64) NOT NULL,
    mobile              VARCHAR(32) NULL,
    email               VARCHAR(120) NULL,
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    password_changed_at DATETIME(3) NULL,
    last_login_at       DATETIME(3) NULL,
    failed_login_count  INT NOT NULL DEFAULT 0,
    locked_until        DATETIME(3) NULL,
    created_by          BIGINT UNSIGNED NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_by          BIGINT UNSIGNED NULL,
    updated_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    version             INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_tenant_username (enterprise_id, username),
    KEY idx_user_tenant_status (enterprise_id, status),
    CONSTRAINT fk_user_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT ck_user_status CHECK (status IN ('ACTIVE','DISABLED','LOCKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统用户';

CREATE TABLE sys_role (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id       BIGINT UNSIGNED NOT NULL,
    role_code           VARCHAR(64) NOT NULL,
    role_name           VARCHAR(80) NOT NULL,
    data_scope          VARCHAR(20) NOT NULL DEFAULT 'ENTERPRISE' COMMENT 'SELF/ENTERPRISE/ALL',
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    remark              VARCHAR(255) NULL,
    created_by          BIGINT UNSIGNED NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_by          BIGINT UNSIGNED NULL,
    updated_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    version             INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_tenant_code (enterprise_id, role_code),
    CONSTRAINT fk_role_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT ck_role_scope CHECK (data_scope IN ('SELF','ENTERPRISE','ALL')),
    CONSTRAINT ck_role_status CHECK (status IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色';

CREATE TABLE sys_permission (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    parent_id           BIGINT UNSIGNED NULL,
    permission_code     VARCHAR(100) NOT NULL,
    permission_name     VARCHAR(100) NOT NULL,
    permission_type     VARCHAR(20) NOT NULL COMMENT 'MENU/BUTTON/API',
    route_path          VARCHAR(255) NULL,
    http_method         VARCHAR(10) NULL,
    api_path            VARCHAR(255) NULL,
    sort_no             INT NOT NULL DEFAULT 0,
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    PRIMARY KEY (id),
    UNIQUE KEY uk_permission_code (permission_code),
    KEY idx_permission_parent (parent_id),
    CONSTRAINT fk_permission_parent FOREIGN KEY (parent_id) REFERENCES sys_permission(id),
    CONSTRAINT ck_permission_type CHECK (permission_type IN ('MENU','BUTTON','API'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='菜单、按钮和接口权限';

CREATE TABLE sys_user_role (
    user_id             BIGINT UNSIGNED NOT NULL,
    role_id             BIGINT UNSIGNED NOT NULL,
    assigned_by         BIGINT UNSIGNED NULL,
    assigned_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_role_user FOREIGN KEY (user_id) REFERENCES sys_user(id) ON DELETE CASCADE,
    CONSTRAINT fk_user_role_role FOREIGN KEY (role_id) REFERENCES sys_role(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色关系';

CREATE TABLE sys_role_permission (
    role_id             BIGINT UNSIGNED NOT NULL,
    permission_id       BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (role_id, permission_id),
    CONSTRAINT fk_role_permission_role FOREIGN KEY (role_id) REFERENCES sys_role(id) ON DELETE CASCADE,
    CONSTRAINT fk_role_permission_permission FOREIGN KEY (permission_id) REFERENCES sys_permission(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色权限关系';

CREATE TABLE sys_dict_item (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id       BIGINT UNSIGNED NULL COMMENT 'NULL表示系统公共字典',
    dict_type           VARCHAR(64) NOT NULL,
    item_value          VARCHAR(64) NOT NULL,
    item_label          VARCHAR(100) NOT NULL,
    sort_no             INT NOT NULL DEFAULT 0,
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dict_tenant_type_value (enterprise_id, dict_type, item_value),
    KEY idx_dict_type_status (dict_type, status),
    CONSTRAINT fk_dict_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数据字典项';

CREATE TABLE file_object (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id       BIGINT UNSIGNED NOT NULL,
    object_key          VARCHAR(500) NOT NULL COMMENT 'MinIO或本地对象键',
    original_name       VARCHAR(255) NOT NULL,
    content_type        VARCHAR(120) NULL,
    file_size           BIGINT UNSIGNED NOT NULL,
    sha256              CHAR(64) NULL,
    storage_provider    VARCHAR(20) NOT NULL DEFAULT 'LOCAL' COMMENT 'LOCAL/MINIO',
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    uploaded_by         BIGINT UNSIGNED NOT NULL,
    uploaded_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_file_object_key (object_key),
    KEY idx_file_tenant_time (enterprise_id, uploaded_at),
    CONSTRAINT fk_file_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_file_uploader FOREIGN KEY (uploaded_by) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件元数据';

CREATE TABLE audit_log (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    enterprise_id       BIGINT UNSIGNED NOT NULL,
    user_id             BIGINT UNSIGNED NULL,
    module_code         VARCHAR(32) NOT NULL,
    action_code         VARCHAR(64) NOT NULL,
    object_type         VARCHAR(64) NULL,
    object_id           VARCHAR(64) NULL,
    request_method      VARCHAR(10) NULL,
    request_path        VARCHAR(255) NULL,
    request_id          VARCHAR(64) NULL,
    result_status       VARCHAR(20) NOT NULL COMMENT 'SUCCESS/FAIL/DENIED',
    risk_level          VARCHAR(20) NOT NULL DEFAULT 'LOW',
    ip_address          VARCHAR(64) NULL,
    detail_json         JSON NULL,
    occurred_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_audit_tenant_time (enterprise_id, occurred_at),
    KEY idx_audit_user_time (user_id, occurred_at),
    KEY idx_audit_module_action (module_code, action_code),
    CONSTRAINT fk_audit_enterprise FOREIGN KEY (enterprise_id) REFERENCES enterprise(id),
    CONSTRAINT fk_audit_user FOREIGN KEY (user_id) REFERENCES sys_user(id),
    CONSTRAINT ck_audit_result CHECK (result_status IN ('SUCCESS','FAIL','DENIED')),
    CONSTRAINT ck_audit_risk CHECK (risk_level IN ('LOW','MEDIUM','HIGH'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='统一审计日志';

