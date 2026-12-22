package com.bookedmr.backend.integration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.jdbc.datasource.AbstractDataSource;

// Dedicated test context only. Never import application.properties or Boot auto-configuration.
final class IntegrationDatabase extends AbstractDataSource {
    static final String URL = "jdbc:postgresql://127.0.0.1:5432/bookedmr_test_db";
    static final String ROLE = "bookedmr_test_app";
    private final PGSimpleDataSource target = new PGSimpleDataSource();

    static IntegrationDatabase load(ConfigurableEnvironment env) throws IOException {
        if (!java.util.Arrays.equals(env.getActiveProfiles(), new String[]{"integration"})) {
            throw new IllegalStateException("Expected only the integration profile");
        }
        for (var source : env.getPropertySources()) {
            if (!(source instanceof EnumerablePropertySource<?> properties)) {
                throw new IllegalStateException("Unexpected property source");
            }
            for (String key : properties.getPropertyNames()) {
                String name = key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                if (name.startsWith("springdatasource") || name.startsWith("springflyway")
                        || name.startsWith("flyway") || name.startsWith("springjpa")
                        || name.startsWith("hibernate") || name.startsWith("jakartapersistence")
                        || name.startsWith("springapplicationjson") || name.startsWith("springsql")) {
                    throw new IllegalStateException("Database overrides forbidden");
                }
            }
        }
        String password = env.getProperty("TEST_DB_PASSWORD");
        if (password == null) {
            Path file = Path.of(System.getProperty("user.home"), "BookedMR-security", "TEST_DB_PASSWORD");
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                    || !Files.getPosixFilePermissions(file).equals(PosixFilePermissions.fromString("rw-------"))) {
                throw new IllegalStateException("Required private test password file missing or unsafe");
            }
            password = Files.readString(file);
        }
        return new IntegrationDatabase(env.getProperty("TEST_DB_URL"),
                env.getProperty("TEST_DB_USERNAME"), password);
    }

    IntegrationDatabase(String url, String username, String password) {
        if (!URL.equals(url) || !ROLE.equals(username) || password == null || password.isBlank()) {
            throw new IllegalStateException("Invalid integration database configuration");
        }
        target.setUrl(URL);
        target.setUser(ROLE);
        target.setPassword(password);
        target.setReadOnly(true);
    }

    static void verify(String database, String user, String session, boolean readOnly) throws SQLException {
        if (!"bookedmr_test_db".equals(database) || !ROLE.equals(user) || !ROLE.equals(session) || !readOnly) {
            throw new SQLException("Integration database identity check failed");
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        Connection connection = target.getConnection();
        try {
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("""
                         select current_database(), current_user, session_user,
                                current_setting('transaction_read_only')::boolean
                         """)) {
                result.next();
                verify(result.getString(1), result.getString(2), result.getString(3), result.getBoolean(4));
            }
            connection.rollback();
            connection.setAutoCommit(true);
            connection.setReadOnly(false);
            return connection;
        } catch (SQLException | RuntimeException failure) {
            connection.close();
            throw failure;
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLException("Alternate credentials forbidden");
    }
}
