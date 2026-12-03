package com.turbo.system.identity;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.common.security.UserPrincipal;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.support.AbstractIntegrationTest;
import com.turbo.system.support.TestFixtures;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class UserManagementRbacTest extends AbstractIntegrationTest {

    private static final String CREATION_PASSWORD = "password1";

    @Autowired
    private UserRepository userRepository;

    @Test
    void viewerCannotCreateUser() throws Exception {
        User viewer = TestFixtures.persistUser(userRepository, Role.VIEWER);

        mockMvc.perform(post("/api/v1/users")
                        .with(asUser(viewer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(uniqueUsername("denied"), "denied@turbo.local", "ENGINEER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()))
                .andExpect(jsonPath("$.message").value(ErrorCode.FORBIDDEN.getMessage()));
    }

    @Test
    void adminCreatesUser() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);
        String username = uniqueUsername("created");

        mockMvc.perform(post("/api/v1/users")
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(username, username + "@turbo.local", "ENGINEER")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.username").value(username))
                .andExpect(jsonPath("$.data.role").value("ENGINEER"))
                .andExpect(jsonPath("$.data.enabled").value(true));
    }

    @Test
    void duplicateUsernameReturnsConflict() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);
        String username = uniqueUsername("dupe");
        String body = createBody(username, username + "@turbo.local", "VIEWER");

        mockMvc.perform(post("/api/v1/users")
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/users")
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(username, username + "-other@turbo.local", "VIEWER")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.USERNAME_TAKEN.getCode()));
    }

    @Test
    void duplicateEmailReturnsConflict() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);
        String username = uniqueUsername("mail");
        String email = username + "@turbo.local";

        mockMvc.perform(post("/api/v1/users")
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(username, email, "VIEWER")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/users")
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(uniqueUsername("mail2"), email, "VIEWER")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.EMAIL_TAKEN.getCode()));
    }

    @Test
    void adminCannotDisableSelf() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);

        mockMvc.perform(patch("/api/v1/users/{id}/enabled", admin.getId())
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    void adminCannotChangeOwnRole() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);

        mockMvc.perform(patch("/api/v1/users/{id}/role", admin.getId())
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"VIEWER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    void adminUpdatesRoleAndEnabledState() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);
        User target = TestFixtures.persistUser(userRepository, Role.VIEWER);

        mockMvc.perform(patch("/api/v1/users/{id}/role", target.getId())
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ENGINEER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ENGINEER"));

        mockMvc.perform(patch("/api/v1/users/{id}/enabled", target.getId())
                        .with(asUser(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
    }

    @Test
    void adminListsUsersPaged() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);

        mockMvc.perform(get("/api/v1/users")
                        .param("page", "0")
                        .param("size", "5")
                        .with(asUser(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(5))
                .andExpect(jsonPath("$.data.items").isArray());
    }

    private RequestPostProcessor asUser(User user) {
        return TestFixtures.as(new UserPrincipal(user.getId(), user.getUsername(), user.getRole()));
    }

    private String uniqueUsername(String prefix) {
        return prefix + "-" + TestFixtures.uniqueSuffix().toLowerCase();
    }

    private String createBody(String username, String email, String role) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "username", username,
                "email", email,
                "password", CREATION_PASSWORD,
                "displayName", "Created By Admin",
                "role", role));
    }
}
