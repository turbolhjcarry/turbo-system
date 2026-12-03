package com.turbo.system.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.support.AbstractIntegrationTest;
import com.turbo.system.support.TestFixtures;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;

class AuthFlowTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "password1";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void loginReturnsAccessAndRefreshTokens() throws Exception {
        User user = persistUser(Role.ENGINEER, true);

        JsonNode data = login(user.getUsername(), PASSWORD).path("data");

        assertThat(data.path("accessToken").asText()).isNotBlank();
        assertThat(data.path("refreshToken").asText()).isNotBlank();
        assertThat(data.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(data.path("expiresIn").asLong()).isEqualTo(900L);
        assertThat(data.path("user").path("username").asText()).isEqualTo(user.getUsername());
        assertThat(data.path("user").path("role").asText()).isEqualTo("ENGINEER");
    }

    @Test
    void loginWithWrongPasswordIsRejected() throws Exception {
        User user = persistUser(Role.ENGINEER, true);

        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(user.getUsername(), "wrongpass1")))
                .andExpect(status().isUnauthorized())
                .andReturn();

        JsonNode body = TestFixtures.json(result);
        assertThat(body.path("code").asInt()).isEqualTo(ErrorCode.BAD_CREDENTIALS.getCode());
        assertThat(body.path("message").asText()).isNotBlank();
        assertThat(body.path("data").isMissingNode() || body.path("data").isNull()).isTrue();
    }

    @Test
    void disabledUserCannotLogin() throws Exception {
        User user = persistUser(Role.ENGINEER, false);

        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(user.getUsername(), PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(TestFixtures.json(result).path("code").asInt()).isEqualTo(ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    void refreshRotatesTokenAndRejectsReusedToken() throws Exception {
        User user = persistUser(Role.ENGINEER, true);
        String original = login(user.getUsername(), PASSWORD).path("data").path("refreshToken").asText();

        MvcResult rotated = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(original)))
                .andExpect(status().isOk())
                .andReturn();
        String replacement = TestFixtures.json(rotated).path("data").path("refreshToken").asText();

        assertThat(replacement).isNotBlank().isNotEqualTo(original);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(original)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.REFRESH_TOKEN_REVOKED.getCode()));
    }

    @Test
    void logoutRevokesRefreshToken() throws Exception {
        User user = persistUser(Role.ENGINEER, true);
        String refreshToken = login(user.getUsername(), PASSWORD).path("data").path("refreshToken").asText();

        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(refreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ErrorCode.OK.getCode()));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(refreshToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meRequiresAuthentication() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        JsonNode body = TestFixtures.json(result);
        assertThat(body.path("code").asInt()).isEqualTo(ErrorCode.UNAUTHORIZED.getCode());
        assertThat(body.path("message").asText()).isEqualTo(ErrorCode.UNAUTHORIZED.getMessage());
        assertThat(body.path("requestId").asText()).isNotBlank();
    }

    @Test
    void meReturnsAuthenticatedUser() throws Exception {
        User user = persistUser(Role.ENGINEER, true);
        String accessToken = login(user.getUsername(), PASSWORD).path("data").path("accessToken").asText();

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(user.getId()))
                .andExpect(jsonPath("$.data.username").value(user.getUsername()))
                .andExpect(jsonPath("$.data.role").value("ENGINEER"));
    }

    @Test
    void protectedEndpointRejectsInvalidToken() throws Exception {
        mockMvc.perform(get("/api/v1/users").header("Authorization", "Bearer not-a-valid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));
    }

    private JsonNode login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(username, password)))
                .andExpect(status().isOk())
                .andReturn();
        return TestFixtures.json(result);
    }

    private String loginBody(String username, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of("username", username, "password", password));
    }

    private String refreshBody(String refreshToken) throws Exception {
        return objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken));
    }

    private User persistUser(Role role, boolean enabled) {
        String suffix = TestFixtures.uniqueSuffix().toLowerCase();
        User user = new User();
        user.setUsername("auth-" + suffix);
        user.setEmail("auth-" + suffix + "@turbo.local");
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setDisplayName("Auth " + role.name());
        user.setRole(role);
        user.setEnabled(enabled);
        return userRepository.save(user);
    }
}
