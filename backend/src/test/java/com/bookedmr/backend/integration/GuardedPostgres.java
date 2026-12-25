package com.bookedmr.backend.integration;

import java.io.IOException;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;

@TestConfiguration(proxyBeanMethods = false)
public class GuardedPostgres {

    @Bean
    DataSource guardedDataSource() throws IOException {
        var env = new StandardEnvironment();
        if (env.getActiveProfiles().length == 0) env.setActiveProfiles("integration");
        var db = IntegrationDatabase.load(env);
        var jdbc = new JdbcTemplate(db);
        int versions = jdbc.queryForObject("""
                select count(*) from public.flyway_schema_history
                where success and version in ('1','2','3','4','5','6','7','8','9','10','11','12')
                """, Integer.class);
        if (versions != 12) throw new IllegalStateException("Requires pre-existing test schema V12");
        Flyway.configure().dataSource(db).defaultSchema("public")
                .locations("classpath:db/migration", "filesystem:dev-seed")
                .baselineOnMigrate(false).cleanDisabled(true).load().validate();
        return db;
    }
}
