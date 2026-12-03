package com.turbo.system.audit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.identity.entity.User;
import com.turbo.system.support.AbstractIntegrationTest;
import com.turbo.system.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AuditLogControllerTest extends AbstractIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    void adminCanQueryAuditLogs() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);

        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(TestFixtures.asEngineer(admin))
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items").isArray());
    }

    @Test
    void viewerIsForbidden() throws Exception {
        User viewer = TestFixtures.persistUser(userRepository, Role.VIEWER);

        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(TestFixtures.asEngineer(viewer)))
                .andExpect(status().isForbidden());
    }
}
