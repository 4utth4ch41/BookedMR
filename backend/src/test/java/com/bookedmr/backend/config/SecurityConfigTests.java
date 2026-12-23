package com.bookedmr.backend.config;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.*;

import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.security.AccessTokens;
import com.bookedmr.backend.user.enums.UserRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.bookedmr.backend.health.HealthController;

import jakarta.servlet.DispatcherType;

@SpringJUnitWebConfig(SecurityConfigTests.TestConfig.class)
class SecurityConfigTests {

    @Autowired private AccessTokens tokens;
    @Autowired private AuthSessionRepository sessions;

    @TestConfiguration
    @EnableWebMvc
    @Import({SecurityConfig.class, HealthController.class, ProbeController.class})
    static class TestConfig {

        @Bean
        AuthSessionRepository sessions() {
            return mock(AuthSessionRepository.class);
        }

        @Bean
        AccessTokens tokens(AuthSessionRepository sessions) {
            byte[] key = new byte[32];
            new java.security.SecureRandom().nextBytes(key);
            return new AccessTokens(java.util.Base64.getEncoder().encodeToString(key), Clock.systemUTC(), sessions);
        }
    }

    @RestController
    static class ProbeController {

        @GetMapping({"/protected", "/error"})
        String read() {
            return "ok";
        }

        @PostMapping("/protected")
        String write() {
            return "ok";
        }
    }

    private MockMvc mvc;

    @BeforeEach
    void setup(WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void healthGetIsPublic() throws Exception {
        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.application").value("BookedMR"));
    }

    @Test
    void healthPostIsProtectedEvenWithCsrf() throws Exception {
        expectChallenge(mvc.perform(post("/api/health").with(csrf())));
    }

    @Test
    void anonymousRequestGetsJsonAndBearerChallenge() throws Exception {
        expectChallenge(mvc.perform(get("/protected")));
    }

    @Test
    void ajaxGetsJsonAndBearerChallenge() throws Exception {
        mvc.perform(get("/protected").header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().string("{\"error\":\"UNAUTHORIZED\"}"));
    }

    @Test
    void invalidBasicCredentialsGetTheSameChallenge() throws Exception {
        expectChallenge(mvc.perform(get("/protected").with(httpBasic("probe", UUID.randomUUID().toString()))));
    }

    @Test
    void validBearerCredentialsReachProtectedEndpoint() throws Exception {
        String jwt = accessToken();
        mvc.perform(get("/protected").header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk()).andExpect(content().string("ok"));
    }

    private String accessToken() {
        var session = new AuthSession(1L, java.time.Instant.now());
        UUID sid = UUID.randomUUID();
        ReflectionTestUtils.setField(session, "id", sid);
        when(sessions.liveRole(eq(sid), eq(1L), any(), any())).thenReturn(Optional.of(UserRole.EMPLOYEE));
        return tokens.issue(session).getTokenValue();
    }

    @Test
    void bearerRequiresCsrfAndLiveSession() throws Exception {
        String jwt = accessToken();
        expectForbidden(mvc.perform(post("/protected").header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)));
        mvc.perform(post("/protected").header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt).with(csrf()))
                .andExpect(status().isOk());
        reset(sessions);
        expectChallenge(mvc.perform(get("/protected").header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)));
    }

    @Test
    void malformedBearerIsRejected() throws Exception {
        expectChallenge(mvc.perform(get("/protected").header(HttpHeaders.AUTHORIZATION, "Bearer invalid")));
    }

    @Test
    void employeeCannotAccessAdminRoutes() throws Exception {
        expectForbidden(mvc.perform(post("/api/auth/admin/invitations").with(csrf())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())));
    }

    @Test
    void csrfRejectsMissingOrInvalidTokensEvenWhenAuthenticated() throws Exception {
        expectForbidden(mvc.perform(post("/protected").with(user("probe"))));
        expectForbidden(mvc.perform(post("/protected").with(user("probe")).with(csrf().useInvalidToken())));
    }

    @Test
    void validCsrfAllowsAuthenticatedPost() throws Exception {
        mvc.perform(post("/protected").with(user("probe")).with(csrf()))
                .andExpect(status().isOk()).andExpect(content().string("ok"));
    }

    @Test
    void onlyErrorDispatchMayReachErrorPathAnonymously() throws Exception {
        expectChallenge(mvc.perform(get("/error")));
        mvc.perform(get("/error").with(request -> {
            request.setDispatcherType(DispatcherType.ERROR);
            return request;
        })).andExpect(status().isOk()).andExpect(content().string("ok"));
    }

    private static void expectChallenge(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("{\"error\":\"UNAUTHORIZED\"}"));
    }

    private static void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("{\"error\":\"FORBIDDEN\"}"));
    }
}
