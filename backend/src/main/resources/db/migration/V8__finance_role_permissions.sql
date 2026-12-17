-- 财务模块权限：管理员、财务人员和审计员可访问财务；支付与 AI 角色不展示财务菜单。
DELETE rp
FROM sys_role_permission rp
JOIN sys_role r ON r.id = rp.role_id
WHERE r.role_code IN ('PAYMENT','AI_ADMIN')
  AND rp.permission_id = (SELECT id FROM sys_permission WHERE permission_code = 'finance:view');

INSERT INTO sys_user (enterprise_id,username,password_hash,real_name,status,created_by,updated_by)
SELECT 1,'auditor','{noop}Auditor@123','审计演示用户','ACTIVE',1,1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE enterprise_id=1 AND username='auditor');

INSERT INTO sys_user_role (user_id,role_id,assigned_by)
SELECT u.id,r.id,1 FROM sys_user u JOIN sys_role r ON r.enterprise_id=u.enterprise_id
WHERE u.enterprise_id=1 AND u.username='auditor' AND r.role_code='AUDITOR'
ON DUPLICATE KEY UPDATE assigned_by=VALUES(assigned_by);
