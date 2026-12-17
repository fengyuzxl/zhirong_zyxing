package com.zhirong.brain.system.web;

import com.zhirong.brain.common.ApiResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class DatabaseHealthController {
    private final JdbcTemplate jdbcTemplate;

    public DatabaseHealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/database")
    public ApiResponse<Map<String, Object>> database() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("database", jdbcTemplate.queryForObject("SELECT DATABASE()", String.class));
        result.put("mysqlVersion", jdbcTemplate.queryForObject("SELECT VERSION()", String.class));
        result.put("tableCount", jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()",
                Long.class
        ));
        result.put("enterpriseCount", jdbcTemplate.queryForObject("SELECT COUNT(*) FROM enterprise", Long.class));
        return ApiResponse.ok(result);
    }
}

