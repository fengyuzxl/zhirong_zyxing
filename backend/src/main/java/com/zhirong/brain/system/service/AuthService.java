package com.zhirong.brain.system.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 第一周课程演示用的内存会话服务；后续可替换为 JWT 与 Spring Security。 */
@Service
public class AuthService {
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private final JdbcTemplate jdbcTemplate;
    private final Map<String, LoginSession> sessions = new ConcurrentHashMap<>();

    public AuthService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Map<String, Object> login(String username, String password, String ipAddress) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT u.id AS user_id, u.enterprise_id, u.username, u.password_hash, u.real_name,
                       e.enterprise_name
                FROM sys_user u JOIN enterprise e ON e.id = u.enterprise_id
                WHERE u.username = ? AND u.status = 'ACTIVE' AND e.status = 'ACTIVE'
                """, username);
        if (rows.isEmpty() || !matchesPassword(asString(rows.get(0).get("password_hash")), password)) {
            if (!rows.isEmpty()) {
                jdbcTemplate.update("UPDATE sys_user SET failed_login_count = failed_login_count + 1 WHERE id = ?", rows.get(0).get("user_id"));
            }
            throw new IllegalArgumentException("用户名或密码错误");
        }

        Map<String, Object> user = rows.get(0);
        long userId = asLong(user.get("user_id"));
        long enterpriseId = asLong(user.get("enterprise_id"));
        List<String> roles = jdbcTemplate.queryForList("""
                SELECT r.role_name FROM sys_role r
                JOIN sys_user_role ur ON ur.role_id = r.id
                WHERE ur.user_id = ? AND r.status = 'ACTIVE' ORDER BY r.id
                """, String.class, userId);
        List<Map<String, Object>> menus = jdbcTemplate.queryForList("""
                SELECT DISTINCT p.permission_code AS code, p.permission_name AS name, p.route_path AS path, p.sort_no
                FROM sys_permission p
                JOIN sys_role_permission rp ON rp.permission_id = p.id
                JOIN sys_user_role ur ON ur.role_id = rp.role_id
                WHERE ur.user_id = ? AND p.permission_type = 'MENU' AND p.status = 'ACTIVE'
                ORDER BY p.sort_no
                """, userId);

        String token = UUID.randomUUID().toString().replace("-", "");
        LoginSession session = new LoginSession(token, userId, enterpriseId, asString(user.get("username")),
                asString(user.get("real_name")), asString(user.get("enterprise_name")), roles, menus, LocalDateTime.now());
        sessions.put(token, session);
        jdbcTemplate.update("UPDATE sys_user SET last_login_at = CURRENT_TIMESTAMP(3), failed_login_count = 0 WHERE id = ?", userId);
        // 登录主流程不能因审计附属写入失败而中断；异常会保留在后端日志中供管理员排查。
        safeWriteAudit(enterpriseId, userId, "SYSTEM", "LOGIN", "sys_user", String.valueOf(userId), "SUCCESS", ipAddress,
                "{\"username\":\"" + escapeJson(session.username()) + "\"}");
        return session.toPayload();
    }

    public LoginSession requireSession(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new IllegalArgumentException("请先登录");
        }
        LoginSession session = sessions.get(authorization.substring(7));
        if (session == null) {
            throw new IllegalArgumentException("登录已失效，请重新登录");
        }
        return session;
    }

    public void requireAnyRole(LoginSession session, String... roleNames) {
        for (String roleName : roleNames) {
            if (session.roles().contains(roleName)) {
                return;
            }
        }
        throw new IllegalArgumentException("当前账号没有此项操作权限");
    }

    public void logout(String authorization, String ipAddress) {
        LoginSession session = requireSession(authorization);
        sessions.remove(session.token());
        writeAudit(session.enterpriseId(), session.userId(), "SYSTEM", "LOGOUT", "sys_user", String.valueOf(session.userId()), "SUCCESS", ipAddress, "{}");
    }

    public void writeAudit(long enterpriseId, Long userId, String module, String action, String objectType,
                           String objectId, String result, String ipAddress, String detailJson) {
        jdbcTemplate.update("""
                INSERT INTO audit_log (enterprise_id, user_id, module_code, action_code, object_type, object_id,
                                       request_method, request_path, result_status, risk_level, ip_address, detail_json)
                VALUES (?, ?, ?, ?, ?, ?, 'API', '/api', ?, 'LOW', ?, CAST(? AS JSON))
                """, enterpriseId, userId, module, action, objectType, objectId, result, ipAddress, detailJson);
    }

    private void safeWriteAudit(long enterpriseId, Long userId, String module, String action, String objectType,
                                String objectId, String result, String ipAddress, String detailJson) {
        try {
            writeAudit(enterpriseId, userId, module, action, objectType, objectId, result, ipAddress, detailJson);
        } catch (RuntimeException exception) {
            log.warn("登录审计写入失败，已放行登录主流程：{}", exception.getMessage());
        }
    }

    private boolean matchesPassword(String passwordHash, String rawPassword) {
        if (passwordHash == null || !passwordHash.startsWith("{pbkdf2-sha256}")) {
            return passwordHash != null && passwordHash.equals("{noop}" + rawPassword);
        }
        String[] parts = passwordHash.substring("{pbkdf2-sha256}".length()).split(":");
        var decoder = java.util.Base64.getDecoder();
        var spec = new javax.crypto.spec.PBEKeySpec(rawPassword.toCharArray(), decoder.decode(parts[0]), 600000, 256);
        try {
            byte[] key = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return java.security.MessageDigest.isEqual(key, decoder.decode(parts[1]));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
        }
    }

    private long asLong(Object value) { return ((Number) value).longValue(); }
    private String asString(Object value) { return value == null ? "" : String.valueOf(value); }
    private String escapeJson(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\""); }

    public record LoginSession(String token, long userId, long enterpriseId, String username, String realName,
                               String enterpriseName, List<String> roles, List<Map<String, Object>> menus,
                               LocalDateTime loginAt) {
        public Map<String, Object> toPayload() {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("token", token);
            data.put("user", Map.of("id", userId, "username", username, "realName", realName,
                    "enterpriseId", enterpriseId, "enterpriseName", enterpriseName, "roles", new ArrayList<>(roles)));
            data.put("menus", menus);
            return data;
        }
    }
}
