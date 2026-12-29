package com.oj.server.security;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oj.common.enums.Role;
import com.oj.common.enums.UserStatus;
import com.oj.server.config.SecurityConfig;
import com.oj.server.security.port.AuthUserSnapshot;
import com.oj.server.security.port.UserAuthLookupPort;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(properties = "app.jwt.secret=0123456789abcdef0123456789abcdef")
@Import({SecurityFilterTest.TestController.class, SecurityConfig.class, JwtUtils.class,
        SecurityFilterTest.JwtTestConfig.class})
class SecurityFilterTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtUtils jwtUtils;

    @MockitoBean
    private UserAuthLookupPort userAuthLookupPort;

    @TestConfiguration
    static class JwtTestConfig {

        @Bean
        JwtProperties jwtProperties() {
            JwtProperties properties = new JwtProperties();
            properties.setSecret(SECRET);
            properties.setIssuer("oj-server");
            properties.setAccessTokenTtl(Duration.ofMinutes(30));
            return properties;
        }
    }

    @RestController
    public static class TestController {

        @GetMapping("/api/test/me")
        public String me() {
            return "ok";
        }

        @GetMapping("/api/test/admin")
        @PreAuthorize("hasRole('ADMIN')")
        public String adminOnly() {
            return "admin";
        }

        @PostMapping("/api/auth/login")
        public String loginStub() {
            return "login";
        }
    }

    private String bearerFor(long userId) {
        return "Bearer " + jwtUtils.generateToken(userId, UUID.randomUUID().toString());
    }

    private static AuthUserSnapshot activeUser(long id, Role role) {
        return new AuthUserSnapshot(id, "user" + id, "$2a$10$hash", role, UserStatus.ACTIVE, false);
    }

    @Test
    void protectedEndpointWithoutTokenReturns40100() throws Exception {
        mockMvc.perform(get("/api/test/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void invalidTokenReturns40100() throws Exception {
        mockMvc.perform(get("/api/test/me").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        JwtUtils other = new JwtUtils(otherProperties());
        String foreignToken = other.generateToken(1L, UUID.randomUUID().toString());
        mockMvc.perform(get("/api/test/me").header("Authorization", "Bearer " + foreignToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    private static JwtProperties otherProperties() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("fedcba9876543210fedcba9876543210");
        properties.setIssuer("oj-server");
        properties.setAccessTokenTtl(Duration.ofMinutes(30));
        return properties;
    }

    @Test
    void disabledUserReturns40102() throws Exception {
        when(userAuthLookupPort.findById(7L)).thenReturn(Optional.of(
                new AuthUserSnapshot(7L, "banned", "$2a$10$hash", Role.STUDENT, UserStatus.DISABLED, false)));

        mockMvc.perform(get("/api/test/me").header("Authorization", bearerFor(7L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40102));
    }

    @Test
    void missingUserReturns40102() throws Exception {
        when(userAuthLookupPort.findById(8L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/test/me").header("Authorization", bearerFor(8L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40102));
    }

    @Test
    void activeUserCanAccessProtectedEndpoint() throws Exception {
        when(userAuthLookupPort.findById(1L)).thenReturn(Optional.of(activeUser(1L, Role.STUDENT)));

        mockMvc.perform(get("/api/test/me").header("Authorization", bearerFor(1L)))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }

    @Test
    void nonAdminGets40300FromAdminEndpoint() throws Exception {
        when(userAuthLookupPort.findById(2L)).thenReturn(Optional.of(activeUser(2L, Role.STUDENT)));

        mockMvc.perform(get("/api/test/admin").header("Authorization", bearerFor(2L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    void adminCanAccessAdminEndpoint() throws Exception {
        when(userAuthLookupPort.findById(3L)).thenReturn(Optional.of(activeUser(3L, Role.ADMIN)));

        mockMvc.perform(get("/api/test/admin").header("Authorization", bearerFor(3L)))
                .andExpect(status().isOk())
                .andExpect(content().string("admin"));
    }

    @Test
    void roleChangeInDatabaseTakesEffectImmediately() throws Exception {
        String token = bearerFor(4L);
        when(userAuthLookupPort.findById(4L))
                .thenReturn(Optional.of(activeUser(4L, Role.STUDENT)))
                .thenReturn(Optional.of(activeUser(4L, Role.ADMIN)));

        mockMvc.perform(get("/api/test/admin").header("Authorization", token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(get("/api/test/admin").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(content().string("admin"));
    }

    @Test
    void publicPathAllowsRequestWithoutToken() throws Exception {
        mockMvc.perform(post("/api/auth/login"))
                .andExpect(status().isOk())
                .andExpect(content().string("login"));
    }
}
