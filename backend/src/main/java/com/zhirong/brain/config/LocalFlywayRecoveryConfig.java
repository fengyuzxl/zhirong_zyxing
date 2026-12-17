package com.zhirong.brain.config;

import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 本地演示数据库在迁移中断后会留下 failed 记录，Flyway 因而拒绝后续启动。
 * 本策略只在 local profile 下运行：先修复迁移历史，再按当前脚本继续迁移；不会清空业务表。
 */
@Configuration
@Profile("local")
public class LocalFlywayRecoveryConfig {
    @Bean
    FlywayMigrationStrategy localFlywayMigrationStrategy() {
        return flyway -> {
            flyway.repair();
            flyway.migrate();
        };
    }
}
