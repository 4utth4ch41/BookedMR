package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

class UsernameMigrationIT {
    @Test
    void backfillAndConstraintsOnTransactionLocalTables() throws Exception {
        var env = new StandardEnvironment();
        if (env.getActiveProfiles().length == 0) env.setActiveProfiles("integration");
        var db = IntegrationDatabase.load(env);
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V9__add_usernames.sql"));
        try (var c = db.getConnection(); var statement = c.createStatement()) {
            c.setAutoCommit(false);
            try {
                // No public objects on the search path. Repeatable after the real V9 upgrade.
                statement.execute("set local search_path = pg_temp");
                statement.execute("""
                        create temp table users(id bigint primary key, role text, email text, status text);
                        create temp table audit_logs(module text, event_type text, entity_type text, entity_id text, outcome text);
                        insert into users values (1,'EMPLOYEE','admin@example.invalid','PENDING_ACTIVATION'),
                            (15,'ADMIN','first@example.invalid','ACTIVE'), (21,'ADMIN','later@example.invalid','ACTIVE'),
                            (9223372036854775807,'EMPLOYEE','last@example.invalid','SUSPENDED');
                        insert into audit_logs values ('M01','FIRST_ADMIN_SEEDED','USER','15','SUCCESS');
                        create temp table original as select * from users
                        """);
                statement.execute(sql);
                try (var rows = statement.executeQuery("""
                        select username, u.email=o.email and u.status=o.status and u.role=o.role
                        from users u join original o using(id) order by id
                        """)) {
                    for (String expected : new String[]{"user-1", "admin", "user-21", "user-9223372036854775807"}) {
                        assertTrue(rows.next());
                        assertEquals(expected, rows.getString(1));
                        assertTrue(rows.getBoolean(2));
                    }
                    assertFalse(rows.next());
                }
                reject(c, null, "23502");
                reject(c, "ADMIN", "23505");
                reject(c, "User-21", "23505");
                reject(c, "a".repeat(31), "22001");
                for (String bad : new String[]{"", "ab", "user name", "user ", "abc\n", "a@b", "abก"}) {
                    reject(c, bad, "23514");
                }
                assertEquals(2, statement.executeUpdate("""
                        insert into users (id,username) values (30,'a_1'),(31,'Z.-' || repeat('x',27))
                        """));
            } finally {
                c.rollback();
            }
        }
    }

    private static void reject(Connection c, String username, String state) throws SQLException {
        var point = c.setSavepoint();
        try (var insert = c.prepareStatement("insert into users(id,username) values (99,?)")) {
            insert.setString(1, username);
            assertEquals(state, assertThrows(SQLException.class, insert::executeUpdate).getSQLState());
        } finally {
            c.rollback(point);
        }
    }
}
