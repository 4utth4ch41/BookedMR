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

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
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

    private static final String CREDENTIAL = UUID.randomUUID().toString();

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, HealthController.class, ProbeController.class})
    static class TestConfig {

        @Bean
        InMemoryUserDetailsManager users(PasswordEncoder encoder) {
            return new InMemoryUserDetailsManager(User.withUsername("probe")
                    .password(encoder.encode(CREDENTIAL)).roles("USER").build());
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
    void anonymousRequestGetsJsonAndBasicChallenge() throws Exception {
        expectChallenge(mvc.perform(get("/protected")));
    }

    @Test
    void ajaxGetsJsonWithoutBrowserChallenge() throws Exception {
        mvc.perform(get("/protected").header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(content().string("{\"error\":\"UNAUTHORIZED\"}"));
    }

    @Test
    void invalidBasicCredentialsGetTheSameChallenge() throws Exception {
        expectChallenge(mvc.perform(get("/protected").with(httpBasic("probe", UUID.randomUUID().toString()))));
    }

    @Test
    void validBasicCredentialsReachProtectedEndpoint() throws Exception {
        mvc.perform(get("/protected").with(httpBasic("probe", CREDENTIAL)))
                .andExpect(status().isOk()).andExpect(content().string("ok"));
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
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"Realm\""))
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
