package com.zhirong.brain.system.web;

import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.system.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 管理员专用的企业账号、角色与审计管理接口。 */
@RestController
@RequestMapping("/api/system/users")
public class SystemUserController {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public SystemUserController(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = adminSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT u.id,u.username,u.real_name AS realName,u.mobile,u.email,u.status,u.last_login_at AS lastLoginAt,
                       CASE WHEN u.password_hash LIKE '{noop}%' THEN SUBSTRING(u.password_hash,7) ELSE '已加密，不可查看' END AS displayPassword,
                       GROUP_CONCAT(r.role_name ORDER BY r.id SEPARATOR '、') AS roles,
                       MAX(r.id) AS roleId
                FROM sys_user u LEFT JOIN sys_user_role ur ON ur.user_id=u.id LEFT JOIN sys_role r ON r.id=ur.role_id
                WHERE u.enterprise_id=?
                GROUP BY u.id,u.username,u.real_name,u.mobile,u.email,u.status,u.last_login_at ORDER BY u.id
                """, session.enterpriseId()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Map<String, Object>> create(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                    @Valid @RequestBody CreateUserRequest request, HttpServletRequest http) {
        AuthService.LoginSession session = adminSession(authorization);
        int exists = count("SELECT COUNT(*) FROM sys_user WHERE enterprise_id=? AND username=?", session.enterpriseId(), request.username().trim());
        if (exists > 0) throw new IllegalArgumentException("用户名已存在");
        jdbc.update("INSERT INTO sys_user (enterprise_id,username,password_hash,real_name,status,created_by,updated_by) VALUES (?,?,?,?,'ACTIVE',?,?)",
                session.enterpriseId(), request.username().trim(), "{noop}" + request.password(), request.realName().trim(), session.userId(), session.userId());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO sys_user_role (user_id,role_id,assigned_by) VALUES (?,?,?)", id, validRoleId(session.enterpriseId(), request.roleId()), session.userId());
        audit(session, "CREATE_USER", id, http, "{\"username\":\"" + request.username().trim() + "\"}");
        return ApiResponse.ok(Map.of("id", id, "message", "用户创建成功"));
    }

    @PostMapping("/{id}/toggle-status")
    public ApiResponse<Void> toggleStatus(@PathVariable long id, @RequestHeader(value = "Authorization", required = false) String authorization, HttpServletRequest http) {
        AuthService.LoginSession session = adminSession(authorization);
        if (id == session.userId()) throw new IllegalArgumentException("不能停用当前登录账号");
        assertNotLastAdmin(session.enterpriseId(), id);
        int changed = jdbc.update("UPDATE sys_user SET status=CASE status WHEN 'ACTIVE' THEN 'DISABLED' ELSE 'ACTIVE' END,updated_by=? WHERE id=? AND enterprise_id=?", session.userId(), id, session.enterpriseId());
        if (changed == 0) throw new IllegalArgumentException("用户不存在或不属于当前企业");
        audit(session, "TOGGLE_USER_STATUS", id, http, "{}");
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/role")
    public ApiResponse<Void> changeRole(@PathVariable long id, @RequestHeader(value = "Authorization", required = false) String authorization,
                                        @RequestBody ChangeRoleRequest request, HttpServletRequest http) {
        AuthService.LoginSession session = adminSession(authorization);
        if (count("SELECT COUNT(*) FROM sys_user WHERE id=? AND enterprise_id=?", id, session.enterpriseId()) == 0) throw new IllegalArgumentException("用户不存在或不属于当前企业");
        long roleId = validRoleId(session.enterpriseId(), request.roleId());
        String code = jdbc.queryForObject("SELECT role_code FROM sys_role WHERE id=?", String.class, roleId);
        if (id == session.userId() && !"ADMIN".equals(code)) throw new IllegalArgumentException("不能将当前登录管理员降级为普通用户");
        if (!"ADMIN".equals(code)) assertNotLastAdmin(session.enterpriseId(), id);
        jdbc.update("DELETE FROM sys_user_role WHERE user_id=?", id);
        jdbc.update("INSERT INTO sys_user_role (user_id,role_id,assigned_by) VALUES (?,?,?)", id, roleId, session.userId());
        audit(session, "CHANGE_USER_ROLE", id, http, "{\"roleCode\":\"" + code + "\"}");
        return ApiResponse.ok(null);
    }

    @GetMapping("/audit-logs")
    public ApiResponse<List<Map<String, Object>>> auditLogs(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = adminSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT a.occurred_at AS createdAt,COALESCE(u.real_name,'系统') AS operatorName,a.action_code AS actionCode,
                       a.object_type AS objectType,a.result_status AS resultStatus,a.ip_address AS ipAddress
                FROM audit_log a LEFT JOIN sys_user u ON u.id=a.user_id WHERE a.enterprise_id=? ORDER BY a.id DESC LIMIT 20
                """, session.enterpriseId()));
    }

    @GetMapping("/business-overview")
    public ApiResponse<List<Map<String, Object>>> businessOverview(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = adminSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT u.id,u.username,u.real_name AS realName,
                  (SELECT COUNT(*) FROM cash_transaction c WHERE c.enterprise_id=u.enterprise_id AND c.created_by=u.id) AS cashCount,
                  (SELECT COUNT(*) FROM voucher v WHERE v.enterprise_id=u.enterprise_id AND v.created_by=u.id) AS voucherCount,
                  (SELECT COUNT(*) FROM financing_need n WHERE n.enterprise_id=u.enterprise_id AND n.created_by=u.id) AS financingNeedCount,
                  (SELECT COUNT(*) FROM financing_application a WHERE a.enterprise_id=u.enterprise_id AND a.owner_user_id=u.id) AS financingApplicationCount,
                  (SELECT COUNT(*) FROM payment_order p WHERE p.enterprise_id=u.enterprise_id AND p.created_by=u.id) AS paymentOrderCount,
                  (SELECT COUNT(*) FROM payment_order p WHERE p.enterprise_id=u.enterprise_id AND p.created_by=u.id AND p.status IN ('CREATED','SUBMITTED','PAYING')) AS paymentPendingCount,
                  (SELECT MAX(a.occurred_at) FROM audit_log a WHERE a.enterprise_id=u.enterprise_id AND a.user_id=u.id) AS latestActionAt
                FROM sys_user u WHERE u.enterprise_id=? ORDER BY u.id
                """, session.enterpriseId()));
    }

    private AuthService.LoginSession adminSession(String authorization) {
        AuthService.LoginSession session = auth.requireSession(authorization);
        auth.requireAnyRole(session, "企业管理员");
        return session;
    }

    private long validRoleId(long enterpriseId, Long roleId) {
        Long actualId = roleId == null ? jdbc.queryForObject("SELECT id FROM sys_role WHERE enterprise_id=? AND role_code='USER' AND status='ACTIVE'", Long.class, enterpriseId) : roleId;
        if (actualId == null) throw new IllegalArgumentException("普通用户角色尚未初始化，请重启后端执行数据库迁移");
        String roleCode = jdbc.queryForObject("SELECT role_code FROM sys_role WHERE id=? AND enterprise_id=? AND status='ACTIVE'", String.class, actualId, enterpriseId);
        if (!("ADMIN".equals(roleCode) || "USER".equals(roleCode))) throw new IllegalArgumentException("只能分配管理员或普通用户角色");
        return actualId;
    }

    private void assertNotLastAdmin(long enterpriseId, long targetUserId) {
        if (count("SELECT COUNT(*) FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=? AND r.role_code='ADMIN' AND r.status='ACTIVE'", targetUserId) == 0) return;
        if (count("SELECT COUNT(DISTINCT u.id) FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id WHERE u.enterprise_id=? AND u.status='ACTIVE' AND r.role_code='ADMIN' AND r.status='ACTIVE'", enterpriseId) <= 1) {
            throw new IllegalArgumentException("系统至少需要保留一名启用的管理员");
        }
    }

    private int count(String sql, Object... args) { Integer value = jdbc.queryForObject(sql, Integer.class, args); return value == null ? 0 : value; }
    private void audit(AuthService.LoginSession s, String action, long id, HttpServletRequest http, String detail) { auth.writeAudit(s.enterpriseId(), s.userId(), "SYSTEM", action, "sys_user", String.valueOf(id), "SUCCESS", http.getRemoteAddr(), detail); }

    public record CreateUserRequest(@NotBlank(message = "请输入用户名") String username, @NotBlank(message = "请输入姓名") String realName, @NotBlank(message = "请输入初始密码") String password, Long roleId) { }
    public record ChangeRoleRequest(Long roleId) { }
}
