package com.zhirong.brain.system.web;

import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.system.service.AuthService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/system/roles")
public class SystemRoleController {
    private final JdbcTemplate jdbcTemplate;
    private final AuthService authService;

    public SystemRoleController(JdbcTemplate jdbcTemplate, AuthService authService) {
        this.jdbcTemplate = jdbcTemplate;
        this.authService = authService;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = authService.requireSession(authorization);
        authService.requireAnyRole(session, "企业管理员");
        return ApiResponse.ok(jdbcTemplate.queryForList("""
                SELECT id, role_code AS roleCode, role_name AS roleName, data_scope AS dataScope, status
                FROM sys_role
                WHERE enterprise_id = ? AND role_code IN ('ADMIN', 'USER') AND status = 'ACTIVE'
                ORDER BY FIELD(role_code, 'ADMIN', 'USER')
                """, session.enterpriseId()));
    }
}
