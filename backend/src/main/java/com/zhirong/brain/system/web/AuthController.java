package com.zhirong.brain.system.web;

import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.system.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;
    private final JdbcTemplate jdbc;

    public AuthController(AuthService authService, JdbcTemplate jdbc) { this.authService = authService; this.jdbc = jdbc; }

    @PostMapping("/login")
    public ApiResponse<Map<String, Object>> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        return ApiResponse.ok(authService.login(request.username().trim(), request.password(), servletRequest.getRemoteAddr()));
    }

    /** 课程演示注册：统一创建为普通用户，管理员可在系统管理页面升级角色。 */
    @PostMapping("/register")
    public ApiResponse<Map<String, Object>> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        int exists = count("SELECT COUNT(*) FROM sys_user WHERE enterprise_id=1 AND username=?", request.username().trim());
        if (exists > 0) throw new IllegalArgumentException("该用户名已被注册，请更换用户名");
        Long userRole = jdbc.queryForObject("SELECT id FROM sys_role WHERE enterprise_id=1 AND role_code='USER' AND status='ACTIVE'", Long.class);
        if (userRole == null) throw new IllegalArgumentException("普通用户角色尚未初始化，请先启动后端完成数据库迁移");
        jdbc.update("INSERT INTO sys_user (enterprise_id,username,password_hash,real_name,status,password_changed_at) VALUES (1,?,?,?,'ACTIVE',CURRENT_TIMESTAMP(3))",
                request.username().trim(), "{noop}" + request.password(), request.realName().trim());
        Long userId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO sys_user_role (user_id,role_id) VALUES (?,?)", userId, userRole);
        authService.writeAudit(1, userId, "SYSTEM", "REGISTER_USER", "sys_user", String.valueOf(userId), "SUCCESS", http.getRemoteAddr(), "{\"username\":\"" + request.username().trim() + "\"}");
        return ApiResponse.ok(Map.of("id", userId, "username", request.username().trim(), "message", "注册成功，请使用新账号登录"));
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return ApiResponse.ok(authService.requireSession(authorization).toPayload());
    }

    @GetMapping("/my-business")
    public ApiResponse<Map<String, Object>> myBusiness(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession s = authService.requireSession(authorization);
        return ApiResponse.ok(Map.of(
                "cashCount", count("SELECT COUNT(*) FROM cash_transaction WHERE enterprise_id=? AND created_by=?", s.enterpriseId(), s.userId()),
                "voucherCount", count("SELECT COUNT(*) FROM voucher WHERE enterprise_id=? AND created_by=?", s.enterpriseId(), s.userId()),
                "financingNeedCount", count("SELECT COUNT(*) FROM financing_need WHERE enterprise_id=? AND created_by=?", s.enterpriseId(), s.userId()),
                "paymentOrderCount", count("SELECT COUNT(*) FROM payment_order WHERE enterprise_id=? AND created_by=?", s.enterpriseId(), s.userId())
        ));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@RequestHeader(value = "Authorization", required = false) String authorization, HttpServletRequest servletRequest) {
        authService.logout(authorization, servletRequest.getRemoteAddr());
        return ApiResponse.ok(null);
    }

    private int count(String sql, Object... args) { Integer value = jdbc.queryForObject(sql, Integer.class, args); return value == null ? 0 : value; }
    public record LoginRequest(@NotBlank(message = "请输入用户名") String username, @NotBlank(message = "请输入密码") String password) { }
    public record RegisterRequest(@NotBlank(message = "请输入用户名") String username, @NotBlank(message = "请输入姓名") String realName, @NotBlank(message = "请输入密码") String password) { }
}
