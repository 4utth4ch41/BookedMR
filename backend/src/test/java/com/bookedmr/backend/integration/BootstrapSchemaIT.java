package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

class BootstrapSchemaIT {
    @Test
    void migrateAndVerifyIsolatedSchema() throws Exception {
        // Closed context: no Boot initializers, component scanning or alternate connection beans.
        try (var context = new GenericApplicationContext()) {
            var env = context.getEnvironment();
            if (env.getActiveProfiles().length == 0) {
                env.setActiveProfiles("integration");
            }
            var db = IntegrationDatabase.load(env);
            context.registerBean(IntegrationDatabase.class, () -> db);
            context.refresh();
            assertSame(db, context.getBean(DataSource.class));
            try (var connection = db.getConnection()) {
                assertTrue(connection.isValid(5));
            }

            var seed = new SeedChecks();
            var jdbc = new JdbcTemplate(db);
            int version = jdbc.queryForObject(
                    "select max(version::int) from public.flyway_schema_history where success", Integer.class);
            assertTrue(version >= 7 && version <= 12);
            verifySchema(jdbc, version);
            if (version == 7) {
                seed.beforeMigration(db);
            } else {
                seed.verify(jdbc);
            }
            Flyway flyway = Flyway.configure().dataSource(db).defaultSchema("public")
                    .locations("classpath:db/migration", "filesystem:dev-seed").target("12")
                    .baselineOnMigrate(false).validateOnMigrate(true).cleanDisabled(true).load();
            assertSame(db, flyway.getConfiguration().getDataSource());
            try {
                assertEquals(12 - version, flyway.migrate().migrationsExecuted);
                flyway.validate();
                assertEquals(0, flyway.migrate().migrationsExecuted);
            } catch (RuntimeException failure) {
                fail("Guarded seed migration failed. No automatic repair attempted.");
            }

            verifySchema(jdbc, 12);
            assertEquals(1, jdbc.queryForObject(
                    "select count(*) from public.users where role='ADMIN' and username='admin'", Integer.class));
            seed.verify(jdbc);
            seed.rejectActiveAdmin(db);
            validateMappings(db);
        }
    }

    private static void validateMappings(DataSource db) {
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(db);
        factory.setPackagesToScan("com.bookedmr.backend");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
        factory.afterPropertiesSet();
        try {
            assertEquals(12, factory.getObject().getMetamodel().getEntities().size());
        } finally {
            factory.destroy();
        }
    }

    private static void verifySchema(JdbcTemplate jdbc, int version) throws Exception {
        boolean seeded = version >= 8;
        assertEquals(java.util.stream.IntStream.rangeClosed(1, version).mapToObj(String::valueOf).toList(), jdbc.queryForList(
                "select version from public.flyway_schema_history where success order by installed_rank", String.class));
        assertEquals(version, jdbc.queryForObject("select count(*) from public.flyway_schema_history", Integer.class));
        assertEquals(19, jdbc.queryForObject("select count(*) from pg_tables where schemaname='public'", Integer.class));
        assertTrue(jdbc.queryForObject("select exists(select from pg_extension where extname='btree_gist')", Boolean.class));

        StringBuilder ddl = new StringBuilder();
        try (var files = Files.list(Path.of("src/main/resources/db/migration"))) {
            String pattern = switch (version) {
                case 12 -> "V(?:[1-79]|1[0-2])__.*sql";
                case 11 -> "V(?:[1-79]|1[01])__.*sql";
                case 10 -> "V(?:[1-79]|10)__.*sql";
                case 9 -> "V[1-79]__.*sql";
                default -> "V[1-7]__.*sql";
            };
            for (Path file : files.filter(p -> p.getFileName().toString().matches(pattern)).toList()) {
                ddl.append(Files.readString(file)).append('\n');
            }
        }
        var tables = names(ddl, "CREATE TABLE");
        assertEquals(18, tables.size());
        for (String table : tables) {
            boolean seededTable = Set.of("users", "user_login_security", "audit_logs").contains(table);
            int expected = table.equals("booking_quota_policies") || (seeded && seededTable) ? 1 : 0;
            assertEquals(expected, jdbc.queryForObject("select count(*) from public." + table, Integer.class), table);
        }
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from public.booking_quota_policies
                where daily_limit_minutes=120 and effective_from=date '2000-01-01' and created_by is null
                """, Integer.class));
        var constraints = names(ddl, "(?:ADD )?CONSTRAINT");
        var indexes = names(ddl, "CREATE (?:UNIQUE )?INDEX");
        assertEquals(version >= 12 ? 70 : version >= 9 ? 64 : 63, constraints.size());
        assertEquals(version >= 12 ? 30 : version >= 11 ? 28 : version >= 9 ? 26 : 25, indexes.size());
        assertTrue(jdbc.queryForList("""
                select conname from pg_constraint where connamespace='public'::regnamespace and convalidated
                """, String.class).containsAll(constraints));
        assertTrue(jdbc.queryForList("""
                select c.relname from pg_index i join pg_class c on c.oid=i.indexrelid
                where c.relnamespace='public'::regnamespace and i.indisvalid
                """, String.class).containsAll(indexes));
    }

    private static Set<String> names(CharSequence ddl, String prefix) {
        return Pattern.compile("(?m)^ *" + prefix + " ([a-z0-9_]+)").matcher(ddl)
                .results().map(match -> match.group(1)).collect(Collectors.toSet());
    }
}
