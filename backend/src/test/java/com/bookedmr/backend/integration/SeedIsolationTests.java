package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import com.bookedmr.backend.BackendApplication;

class SeedIsolationTests {
    @Test
    void normalStartupDelegatesToSpringBoot() {
        String[] args = {"--server.port=8080"};
        try (var boot = mockStatic(SpringApplication.class)) {
            BackendApplication.main(args);
            boot.verify(() -> SpringApplication.run(BackendApplication.class, args));
        }
    }

    @Test
    void developmentSeedIsOutsideBootMigrationResources() throws Exception {
        var resources = new PathMatchingResourcePatternResolver();
        assertEquals(0, resources.getResources("classpath*:db/migration/V8__seed_first_admin.sql").length);
        assertEquals(0, resources.getResources("classpath*:dev-seed/V8__seed_first_admin.sql").length);
        var template = Files.readString(Path.of("dev-seed/first-admin.sql.template"));
        assertTrue(template.contains("current_database() <> 'bookedmr_test_db'"));
        assertTrue(template.contains("session_user <> 'bookedmr_test_app'"));
        assertTrue(template.indexOf("RAISE EXCEPTION 'Development seed target denied'") >= 0);
        assertTrue(template.indexOf("RAISE EXCEPTION") < template.indexOf("INSERT INTO"));
    }
}
