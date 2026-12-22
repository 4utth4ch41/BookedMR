package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;

final class SeedChecks {
    private static final Path DIRECTORY = Path.of("dev-seed");
    private final String sql;
    private final String email;
    private final String hash;

    SeedChecks() throws Exception {
        String migration = Files.readString(DIRECTORY.resolve("V8__seed_first_admin.sql"));
        String template = Files.readString(DIRECTORY.resolve("first-admin.sql.template"));
        var match = Pattern.compile(Pattern.quote(template).replace("%s", "\\E('(?:''|[^'])*')\\Q"))
                .matcher(migration);
        assertTrue(match.matches(), "Unexpected seed migration structure");
        email = unquote(match.group(1));
        hash = unquote(match.group(4));
        assertTrue(hash.startsWith("$argon2id$v=19$m=19456,t=2,p=1$"));
        assertTrue(hash.length() <= 255);
        // PostgreSQL may log failed statements. Never include the real hash in fault injection.
        sql = migration.replace(match.group(4), "'test-only-redacted'");
    }

    void rejectActiveAdmin(IntegrationDatabase db) throws SQLException {
        try (Connection c = db.getConnection()) {
            c.setAutoCommit(false);
            try {
                expectFailure(c, sql, "P0601");
            } finally {
                c.rollback();
            }
        }
    }

    private static String unquote(String literal) {
        return literal.substring(1, literal.length() - 1).replace("''", "'");
    }

    void beforeMigration(IntegrationDatabase db) throws Exception {
        try (Connection c = db.getConnection()) {
            c.setAutoCommit(false);
            try {
                // Each scenario starts from the verified empty V7 schema.
                try (var fixture = c.prepareStatement("""
                        insert into public.users(email, first_name, last_name, role, status)
                        values (upper(?), 'Test', 'Fixture', ?, 'INACTIVE')
                        """)) {
                    for (String role : new String[]{"EMPLOYEE", "ADMIN"}) {
                        fixture.setString(1, role.equals("ADMIN") ? "fixture@example.invalid" : email);
                        fixture.setString(2, role);
                        fixture.executeUpdate();
                        expectFailure(c, sql, role.equals("ADMIN") ? "P0601" : "P0602");
                        c.rollback();
                    }
                }
                // Inject a constraint failure at the last insert without changing the migration file.
                expectFailure(c, sql.replace("new_id::text, 'SUCCESS'", "new_id::text, 'INVALID'"), "23514");
                try (var statement = c.createStatement();
                     var result = statement.executeQuery("""
                            select (select count(*) from public.users) +
                                   (select count(*) from public.user_login_security) +
                                   (select count(*) from public.audit_logs)
                            """)) {
                    assertTrue(result.next());
                    assertEquals(0, result.getLong(1));
                }
            } finally {
                c.rollback();
            }
        }
    }

    private static void expectFailure(Connection c, String statement, String state) throws SQLException {
        var point = c.setSavepoint();
        try (var query = c.createStatement()) {
            query.execute(statement);
            fail("Expected seed rejection");
        } catch (SQLException failure) {
            assertEquals(state, failure.getSQLState());
        } finally {
            c.rollback(point);
        }
    }

    void verify(JdbcTemplate jdbc) {
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from public.users u
                join public.user_login_security s on s.user_id=u.id
                join public.audit_logs a on a.entity_id=u.id::text
                where u.role='ADMIN' and u.status='ACTIVE' and u.email=? and u.password_hash=?
                  and u.activated_at is not null and u.password_changed_at is not null
                  and u.status_changed_at is not null and u.created_by is null and u.status_changed_by is null
                  and s.failed_attempts=0 and s.locked_at is null and s.last_failed_at is null
                  and a.module='M01' and a.event_type='FIRST_ADMIN_SEEDED' and a.entity_type='USER'
                  and a.outcome='SUCCESS' and a.actor_user_id is null and a.metadata is null
                """, Integer.class, email, hash));
    }
}
