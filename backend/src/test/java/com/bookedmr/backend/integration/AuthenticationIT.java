package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import java.time.Instant;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.security.AccessTokens;
import com.bookedmr.backend.auth.service.AuthMail;
import com.bookedmr.backend.auth.service.PasswordService;
import com.bookedmr.backend.user.repository.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import tools.jackson.databind.json.JsonMapper;

@GuardedApplicationTest
@Import(AuthenticationIT.Delivery.class)
class AuthenticationIT {
    private static final String BASE = "/api/auth";
    private static final String REFRESH = "__Host-bookedmr-refresh";
    private static final AtomicReference<String> mailbox = new AtomicReference<>();

    private static final AtomicReference<Instant> time = new AtomicReference<>(Instant.now());

    @TestConfiguration
    static class Delivery {
        @Bean
        @Primary
        Clock clock() {
            return new Clock() {
                public Instant instant() { return time.get(); }
                public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
                public Clock withZone(java.time.ZoneId zone) { return Clock.fixed(instant(), zone); }
            };
        }

        @Bean
        AuthMail mail() {
            return (purpose, address, token) -> mailbox.set(token);
        }
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        registry.add("bookedmr.security.jwt.key", () -> Base64.getEncoder().encodeToString(key));
        registry.add("bookedmr.security.email.allowed-domains", () -> "example.org");
    }

    @Autowired WebApplicationContext context;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired PasswordService passwords;
    @Autowired AuthSessionRepository sessions;
    @Autowired AccessTokens access;
    @Autowired PlatformTransactionManager manager;

    private final JsonMapper json = new JsonMapper();
    private MockMvc mvc;
    private Cookie csrf;
    private String header;
    private Long adminId;

    @BeforeEach
    void setup() {
        time.set(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        mailbox.set(null);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        adminId = jdbc.queryForObject("select id from public.users where role='ADMIN'", Long.class);
    }

    private void csrf() throws Exception {
        var response = mvc.perform(get(BASE + "/csrf").secure(true)).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        csrf = response.getCookie("__Host-XSRF-TOKEN");
        assertNotNull(csrf);
        assertTrue(csrf.isHttpOnly() && csrf.getSecure());
        header = json.readTree(response.getContentAsByteArray()).get("token").asString();
    }

    private MockHttpServletResponse request(String path, String body,
            String bearer, Cookie refresh, int expected) throws Exception {
        var request = post(BASE + path).secure(true).cookie(csrf)
                .header("X-XSRF-TOKEN", header).contentType("application/json").content(body);
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        if (refresh != null) request.cookie(refresh);
        var response = mvc.perform(request).andReturn().getResponse();
        assertEquals(expected, response.getStatus(), path);
        em.flush();
        em.clear();
        return response;
    }

    private String token(MockHttpServletResponse response) throws Exception {
        var cookie = response.getCookie(REFRESH);
        assertNotNull(cookie);
        assertTrue(cookie.isHttpOnly() && cookie.getSecure());
        assertEquals("Strict", cookie.getAttribute("SameSite"));
        var data = json.readTree(response.getContentAsByteArray());
        assertTrue(data.get("userId").asLong() > 0);
        assertEquals("EMPLOYEE", data.get("role").asString());
        assertFalse(data.has("refreshToken"));
        return data.get("accessToken").asString();
    }

    // The outer test transaction rolls back. Dispatch only our mock delivery callback
    // to retrieve the in-memory link without committing fixtures or exposing the token.
    private String delivered() {
        var callbacks = TransactionSynchronizationManager.getSynchronizations();
        callbacks.stream().filter(s -> s.getClass().getName().startsWith("com.bookedmr.backend.auth.service.MailDelivery"))
                .forEach(s -> s.afterCommit());
        var value = mailbox.getAndSet(null);
        assertNotNull(value);
        return value;
    }

    @Test
    @Transactional
    void completeLifecycleRollsBack() throws Exception {
        csrf();
        var adminSession = sessions.save(new AuthSession(adminId, time.get()));
        em.flush();
        String admin = access.issue(adminSession).getTokenValue();
        String username = "Test.User_" + UUID.randomUUID().toString().substring(0, 12);
        String canonical = username.toLowerCase(java.util.Locale.ROOT);
        String email = UUID.randomUUID() + "@example.org";
        String password = UUID.randomUUID().toString();
        String invite = """
                {"username":"%s","email":"%s","firstName":"First","lastName":"Last","role":"EMPLOYEE"}
                """.formatted(username, email);
        request("/admin/invitations", invite.replace(username, " has-space"), admin, null, 400);
        request("/admin/invitations", invite.replace("\"username\":\"" + username + "\",", ""), admin, null, 400);
        request("/admin/invitations", invite.replace("example.org", "sub.example.org"), admin, null, 400);
        var created = request("/admin/invitations", invite, admin, null, 201);
        request("/admin/invitations", invite.replace(username, "distinct.name")
                .replace(email, email.toUpperCase(java.util.Locale.ROOT)), admin, null, 409);
        request("/admin/invitations", invite.replace(username, canonical)
                .replace(email, "another@example.org"), admin, null, 409);
        long id = json.readTree(created.getContentAsByteArray()).get("userId").asLong();
        assertEquals(canonical, users.findById(id).orElseThrow().getUsername());
        request("/admin/invitations/" + id + "/resend", "{}", admin, null, 429);
        String previous = delivered();
        for (int i=0; i<5; i++) {
            time.updateAndGet(t -> t.plusSeconds(60));
            request("/admin/invitations/" + id + "/resend", "{}", admin, null, 204);
        }
        time.updateAndGet(t -> t.plusSeconds(60));
        request("/admin/invitations/" + id + "/resend", "{}", admin, null, 429);
        request("/activate", payload(previous, password), null, null, 400);
        String activation = payload(delivered(), password);
        request("/activate", activation, null, null, 204);
        request("/activate", activation, null, null, 400);
        String login = credentials(username.toUpperCase(java.util.Locale.ROOT), password);
        for (String invalid : new String[]{credentials(email, password), credentials(email, password)
                .replace("\"username\"", "\"email\""), credentials(" " + username, password),
                credentials("not-a-real-user", password)}) {
            var denial = request("/login", invalid, null, null, 401);
            assertEquals("INVALID_CREDENTIALS", json.readTree(denial.getContentAsByteArray()).get("error").asString());
        }
        assertEquals(0, jdbc.queryForObject("select failed_attempts from user_login_security where user_id=?",
                Integer.class, id));
        assertEquals(403, mvc.perform(post(BASE + "/login").secure(true).contentType("application/json")
                .content(login)).andReturn().getResponse().getStatus());
        var first = request("/login", login, null, null, 200);
        String jwt = token(first);
        request("/admin/invitations", invite, jwt, null, 403);
        var other = request("/login", login, null, null, 200);
        var rotated = request("/refresh", "{}", null, first.getCookie(REFRESH), 200);
        String rotatedJwt = token(rotated);
        request("/refresh", "{}", null, first.getCookie(REFRESH), 401);
        request("/logout", "{}", rotatedJwt, null, 401);
        request("/logout", "{}", token(other), null, 204);
        request("/refresh", "{}", null, other.getCookie(REFRESH), 401);
        String beforeLock = token(request("/login", login, null, null, 200));
        for (int i=0; i<5; i++) request("/login", credentials(i % 2 == 0 ? canonical : username, UUID.randomUUID().toString()), null, null, 401);
        assertEquals(5, jdbc.queryForObject("select failed_attempts from user_login_security where user_id=?", Integer.class, id));
        request("/logout", "{}", beforeLock, null, 401);
        String forgot = "{\"email\":\"" + email + "\"}";
        request("/forgot-password", forgot, null, null, 202);
        String replacement = UUID.randomUUID().toString();
        String reset = payload(delivered(), replacement);
        request("/forgot-password", forgot, null, null, 202);
        request("/reset-password", reset, null, null, 204);
        request("/reset-password", reset, null, null, 400);
        String next = credentials(canonical, replacement);
        request("/login", next, null, null, 401);
        request("/admin/users/" + id + "/unlock", "{\"reason\":\"Identity verified\"}", admin, null, 204);
        var device = request("/login", next, null, null, 200);
        var second = request("/login", next, null, null, 200);
        String changed = UUID.randomUUID().toString();
        request("/change-password", "{\"currentPassword\":\"" + replacement + "\",\"password\":\"" + changed + "\"}",
                token(second), null, 204);
        request("/refresh", "{}", null, device.getCookie(REFRESH), 401);
        var beforeReset = request("/login", credentials(username, changed), null, null, 200);
        time.updateAndGet(t -> t.plusSeconds(60));
        request("/forgot-password", forgot, null, null, 202);
        String finalPassword = UUID.randomUUID().toString();
        request("/reset-password", payload(delivered(), finalPassword), null, null, 204);
        request("/refresh", "{}", null, beforeReset.getCookie(REFRESH), 401);
        request("/login", credentials(username, finalPassword), null, null, 200);
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from audit_logs where event_type='REFRESH_REUSE'
                and entity_id=? and outcome='DENIED' and metadata is null
                """, Integer.class, Long.toString(id)));
    }


    @Test
    @Transactional
    void passwordResetPreservesUnrelatedBrowserSession() throws Exception {
        csrf();

        var adminSession = sessions.save(
                new AuthSession(adminId, time.get()));
        em.flush();

        String admin = access.issue(adminSession).getTokenValue();

        String usernameA = "test-a-" + UUID.randomUUID().toString().substring(0, 12);
        String usernameB = "test-b-" + UUID.randomUUID().toString().substring(0, 12);

        String emailA = UUID.randomUUID() + "@example.org";
        String emailB = UUID.randomUUID() + "@example.org";

        String passwordA = UUID.randomUUID().toString();
        String passwordB = UUID.randomUUID().toString();

        // สร้างบัญชี A และ B ภายใน Test Transaction
        createActiveEmployee(admin, usernameA, emailA, passwordA);
        createActiveEmployee(admin, usernameB, emailB, passwordB);

        // Login ทั้งสองบัญชี
        var loginA = request("/login",
                credentials(usernameA, passwordA), null, null, 200);

        var loginB = request("/login",
                credentials(usernameB, passwordB), null, null, 200);

        Cookie cookieA = loginA.getCookie(REFRESH);
        Cookie cookieB = loginB.getCookie(REFRESH);

        assertNotNull(cookieA);
        assertNotNull(cookieB);

        String jwtB = token(loginB);

        // SR-T12: Token ไม่ถูกต้องต้องไม่กระทบ Cookie บัญชี A
        var invalid = request("/reset-password",
                payload("A".repeat(43), UUID.randomUUID().toString()),
                null, cookieA, 400);

        assertNull(invalid.getCookie(REFRESH));

        // ขอ Reset Token สำหรับบัญชี B
        request("/forgot-password",
                "{\"email\":\"" + emailB + "\"}",
                null, null, 202);

        String newPasswordB = UUID.randomUUID().toString();

        // SR-T08, SR-T09:
        // Reset บัญชี B ขณะที่ Browser ถือ Cookie บัญชี A
        var resetB = request("/reset-password",
                payload(delivered(), newPasswordB),
                null, cookieA, 204);

        assertNull(resetB.getCookie(REFRESH));

        // บัญชี A ต้อง Refresh ได้ตามปกติ
        var refreshedA = request("/refresh",
                "{}", null, cookieA, 200);

        token(refreshedA);

        Cookie currentCookieA = refreshedA.getCookie(REFRESH);
        assertNotNull(currentCookieA);

        // SR-T11: Session เดิมของบัญชี B ต้องใช้ไม่ได้
        request("/refresh", "{}", null, cookieB, 401);
        request("/logout", "{}", jwtB, null, 401);

        // บัญชี B ต้อง Login ด้วยรหัสผ่านใหม่ได้
        request("/login",
                credentials(usernameB, newPasswordB),
                null, null, 200);

        // SR-T10: Reset บัญชี A ซึ่งเป็นเจ้าของ Cookie ปัจจุบัน
        request("/forgot-password",
                "{\"email\":\"" + emailA + "\"}",
                null, null, 202);

        String newPasswordA = UUID.randomUUID().toString();

        var resetA = request("/reset-password",
                payload(delivered(), newPasswordA),
                null, currentCookieA, 204);

        assertNull(resetA.getCookie(REFRESH));

        // แม้ Cookie ยังอยู่ แต่ Backend ต้องปฏิเสธ Session เดิม
        request("/refresh", "{}", null, currentCookieA, 401);

        // Login ใหม่ด้วยรหัสผ่านใหม่ได้
        request("/login",
                credentials(usernameA, newPasswordA),
                null, null, 200);
    }

    private void createActiveEmployee(
            String admin,
            String username,
            String email,
            String password) throws Exception {

        String invite = """
                {"username":"%s","email":"%s","firstName":"Test","lastName":"Employee","role":"EMPLOYEE"}
                """.formatted(username, email);

        request("/admin/invitations", invite, admin, null, 201);

        request("/activate",
                payload(delivered(), password),
                null, null, 204);
    }

    private static String payload(String token, String password) {
        return "{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}";
    }

    private static String credentials(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }

    @Test
    @Transactional
    void firstAdminResolvesByCanonicalUsernameWithOriginalCredentials() {
        var admin = users.findLockedByUsername("admin").orElseThrow();
        assertEquals(adminId, admin.getId());
        assertEquals("admin", admin.getUsername());
        assertTrue(admin.getPasswordHash().startsWith("$argon2id$"));
    }

    @Test
    void concurrentCaseVariantsContendOnTheUniqueIndex() throws Exception {
        // Hold the first uncommitted insert. A second identity and email must still
        // wait for it. Neither transaction may persist a user in the seed fixture.
        String insert = """
                insert into public.users(username, email, first_name, last_name)
                values (?, ?, 'Test', 'Fixture')
                """;
        var tx = new TransactionTemplate(manager);
        try (var pool = Executors.newSingleThreadExecutor()) {
            tx.executeWithoutResult(status -> {
                status.setRollbackOnly();
                jdbc.update(insert, "parallel.user", "one@example.invalid");
                var contender = pool.submit(() -> tx.executeWithoutResult(second -> {
                    second.setRollbackOnly();
                    jdbc.execute("set local lock_timeout = '350ms'");
                    jdbc.update(insert, "Parallel.User", "two@example.invalid");
                }));
                var failure = assertThrows(ExecutionException.class, () -> contender.get(5, TimeUnit.SECONDS));
                Throwable cause = failure;
                while (cause.getCause() != null) cause = cause.getCause();
                assertTrue(cause instanceof java.sql.SQLException e && "55P03".equals(e.getSQLState()));
            });
        }
        assertFalse(users.existsByUsername("parallel.user"));
    }

    @Test
    void concurrentPasswordRequestsSerializeOnSameUser() throws Exception {
        var tx = new TransactionTemplate(manager);
        var locked = new CompletableFuture<String>();
        var release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var owner = pool.submit(() -> tx.executeWithoutResult(status -> {
                status.setRollbackOnly();
                String email = users.findById(adminId).orElseThrow().getEmail();
                passwords.forgot(email);
                em.flush();
                locked.complete(email);
                try {
                    assertTrue(release.await(15, TimeUnit.SECONDS));
                } catch (InterruptedException interrupted) {
                    throw new IllegalStateException(interrupted);
                }
            }));
            try {
                String address = locked.get(5, TimeUnit.SECONDS);
                var contender = pool.submit(() -> tx.executeWithoutResult(status -> {
                    status.setRollbackOnly();
                    jdbc.execute("SET LOCAL lock_timeout = '350ms'");
                    passwords.forgot(address);
                }));
                var error = assertThrows(ExecutionException.class, () -> contender.get(5, TimeUnit.SECONDS));
                Throwable cause = error;
                while (cause.getCause() != null) cause = cause.getCause();
                assertTrue(cause instanceof java.sql.SQLException e && "55P03".equals(e.getSQLState()));
            } finally {
                release.countDown();
            }
            owner.get(5, TimeUnit.SECONDS);
            tx.executeWithoutResult(status -> {
                status.setRollbackOnly();
                assertTrue(users.findLockedById(adminId).isPresent());
                assertEquals(0, jdbc.queryForObject("select count(*) from password_reset_tokens where user_id=?",
                        Integer.class, adminId));
                assertNull(mailbox.get());
            });
        }
    }

    // USR-09 GAP-01: distinct accounts compete to UPDATE to the same case-folded email.
    // Both transactions roll back. Never commit fixtures to the shared seed database.
    @Test
    void usr09ConcurrentEmailUpdatesContendOnUniqueIndex() throws Exception {
        String tag = "u09-" + UUID.randomUUID().toString().substring(0, 12);
        String first = tag + "-a";
        String second = tag + "-b";
        String candidate = tag + "@example.org";
        String insert = """
                insert into public.users(username, email, first_name, last_name)
                values (?, ?, 'Test', 'Fixture')
                """;
        String update = "update public.users set email=? where username=?";
        var tx = new TransactionTemplate(manager);
        try (var pool = Executors.newSingleThreadExecutor()) {
            tx.executeWithoutResult(owner -> {
                owner.setRollbackOnly();
                jdbc.update(insert, first, first + "@example.org");
                assertEquals(1, jdbc.update(update, candidate, first));
                var contender = pool.submit(() -> tx.executeWithoutResult(other -> {
                    other.setRollbackOnly();
                    jdbc.update(insert, second, second + "@example.org");
                    jdbc.execute("set local lock_timeout = '350ms'");
                    jdbc.execute("set local statement_timeout = '3s'");
                    jdbc.update(update, candidate.toUpperCase(java.util.Locale.ROOT), second);
                }));
                var failure = assertThrows(ExecutionException.class,
                        () -> contender.get(5, TimeUnit.SECONDS));
                Throwable cause = failure;
                while (cause.getCause() != null) cause = cause.getCause();
                assertTrue(cause instanceof java.sql.SQLException e
                        && "55P03".equals(e.getSQLState()),
                        "Expected PostgreSQL unique-index contention");
            });
        }

        // Once no contender owns the key, one transaction can use it, but a
        // second identity within the same transaction must hit unique violation.
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbc.update(insert, first, first + "@example.org");
            jdbc.update(insert, second, second + "@example.org");
            assertEquals(1, jdbc.update(update, candidate, first));
            var failure = assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                    () -> jdbc.update(update, candidate.toUpperCase(java.util.Locale.ROOT), second));
            Throwable cause = failure;
            while (cause.getCause() != null) cause = cause.getCause();
            assertTrue(cause instanceof java.sql.SQLException e
                    && "23505".equals(e.getSQLState()), "Expected unique violation");
        });
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            assertEquals(0L, jdbc.queryForObject("""
                select count(*) from public.users
                where username in (?, ?) or lower(email)=lower(?)
                """, Long.class, first, second, candidate).longValue());
        });
    }
}
