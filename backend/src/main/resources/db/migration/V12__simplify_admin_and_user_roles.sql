-- 课程演示权限模型：仅保留管理员与普通用户两类身份。
-- 管理员拥有全部菜单和业务操作；普通用户仅浏览业务数据。
INSERT INTO sys_role (enterprise_id, role_code, role_name, data_scope, status)
SELECT 1, 'USER', '普通用户', 'ENTERPRISE', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE enterprise_id = 1 AND role_code = 'USER');

UPDATE sys_role
SET status = 'DISABLED'
WHERE enterprise_id = 1 AND role_code IN ('FINANCE', 'FINANCING', 'PAYMENT', 'AI_ADMIN', 'AUDITOR');

DELETE ur
FROM sys_user_role ur
JOIN sys_user u ON u.id = ur.user_id
JOIN sys_role r ON r.id = ur.role_id
WHERE u.enterprise_id = 1 AND r.role_code <> 'ADMIN';

INSERT INTO sys_user_role (user_id, role_id, assigned_by)
SELECT u.id, user_role.id, 1
FROM sys_user u
JOIN sys_role user_role ON user_role.enterprise_id = u.enterprise_id AND user_role.role_code = 'USER'
WHERE u.enterprise_id = 1
  AND NOT EXISTS (
      SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id = ur.role_id
      WHERE ur.user_id = u.id AND r.role_code = 'ADMIN'
  );

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.permission_code IN ('dashboard:view', 'finance:view', 'financing:view', 'payment:view', 'ai:view')
WHERE r.enterprise_id = 1 AND r.role_code = 'USER'
ON DUPLICATE KEY UPDATE permission_id = VALUES(permission_id);
