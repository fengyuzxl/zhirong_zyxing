package com.zhirong.brain;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class DatabaseSmokeTest {
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldConnectAndLoadSeedEnterprise() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM enterprise", Integer.class);
        assertThat(count).isNotNull().isGreaterThanOrEqualTo(1);
    }
}

