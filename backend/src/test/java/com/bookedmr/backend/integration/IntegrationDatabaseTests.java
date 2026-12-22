package com.bookedmr.backend.integration;

import static com.bookedmr.backend.integration.IntegrationDatabase.ROLE;
import static com.bookedmr.backend.integration.IntegrationDatabase.URL;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class IntegrationDatabaseTests {
    private final String synthetic = UUID.randomUUID().toString();

    @Test
    void rejectsMissingConfiguration() {
        reject(null, ROLE, synthetic);
        reject(URL, null, synthetic);
        reject(URL, ROLE, null);
        reject(URL, ROLE, " ");
    }

    @Test
    void rejectsDevelopmentAndAlternateTargets() {
        reject(URL.replace("_test", ""), ROLE, synthetic);
        reject(URL, "bookedmr_app", synthetic);
        reject(URL.replace("127.0.0.1", "localhost"), ROLE, synthetic);
        reject(URL + "?currentSchema=public", ROLE, synthetic);
    }

    private void reject(String url, String user, String password) {
        assertThrows(IllegalStateException.class, () -> new IntegrationDatabase(url, user, password));
    }

    @Test
    void rejectsAlternateCredentials() {
        var db = new IntegrationDatabase(URL, ROLE, synthetic);
        assertThrows(SQLException.class, () -> db.getConnection("bookedmr_app", synthetic));
    }

    @Test
    void verifiesServerIdentityAndReadOnlyState() throws SQLException {
        String db = "bookedmr_test_db";
        IntegrationDatabase.verify(db, ROLE, ROLE, true);
        assertThrows(SQLException.class, () -> IntegrationDatabase.verify("bookedmr_db", ROLE, ROLE, true));
        assertThrows(SQLException.class, () -> IntegrationDatabase.verify(db, "other", ROLE, true));
        assertThrows(SQLException.class, () -> IntegrationDatabase.verify(db, ROLE, "other", true));
        assertThrows(SQLException.class, () -> IntegrationDatabase.verify(db, ROLE, ROLE, false));
    }

    @Test
    void rejectsConnectionOverridesAndMixedProfiles() throws Exception {
        var env = new MockEnvironment().withProperty("TEST_DB_URL", URL)
                .withProperty("TEST_DB_USERNAME", ROLE).withProperty("TEST_DB_PASSWORD", synthetic);
        env.setActiveProfiles("integration", "dev");
        assertThrows(IllegalStateException.class, () -> IntegrationDatabase.load(env));
        env.setActiveProfiles("integration");
        IntegrationDatabase.load(env);
        for (String key : new String[]{"spring.flyway.url", "SPRING_FLYWAY_USER", "spring.flyway.password",
                "spring.datasource.url", "spring.datasource.hikari.jdbc-url", "spring.datasource.jndi-name",
                "hibernate.connection.url", "spring.jpa.properties.hibernate.connection.datasource",
                "SPRING_APPLICATION_JSON", "FLYWAY_URL"}) {
            env.setProperty(key, "override");
            assertThrows(IllegalStateException.class, () -> IntegrationDatabase.load(env));
            ((java.util.Map<?, ?>) env.getPropertySources().iterator().next().getSource()).remove(key);
        }
    }
}
