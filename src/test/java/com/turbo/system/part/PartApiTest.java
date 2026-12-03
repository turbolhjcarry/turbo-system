package com.turbo.system.part;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.turbo.system.common.security.UserPrincipal;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.support.AbstractIntegrationTest;
import com.turbo.system.support.TestFixtures;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class PartApiTest extends AbstractIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    private User engineer;
    private User viewer;

    @BeforeEach
    void setUp() {
        engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        viewer = TestFixtures.persistUser(userRepository, Role.VIEWER);
    }

    @Test
    void createThenReadByVariousLookups() throws Exception {
        String partNumber = "P-" + TestFixtures.uniqueSuffix();
        JsonNode created = createPart(partNumber);

        assertThat(created.path("partNumber").asText()).isEqualTo(partNumber);
        assertThat(created.path("lifecycleState").asText()).isEqualTo("DRAFT");
        assertThat(created.path("currentRevision").asText()).isEqualTo("A");
        assertThat(created.path("unit").asText()).isEqualTo("PCS");
        long id = created.path("id").asLong();

        MvcResult byId = mockMvc.perform(get("/api/v1/parts/{id}", id)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.partNumber").value(partNumber))
                .andReturn();
        assertThat(TestFixtures.json(byId).path("data").path("editable").asBoolean()).isTrue();

        MvcResult byNumber = mockMvc.perform(get("/api/v1/parts/by-number/{partNumber}", partNumber)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(TestFixtures.json(byNumber).path("data").path("id").asLong()).isEqualTo(id);

        MvcResult page = mockMvc.perform(get("/api/v1/parts")
                        .param("keyword", partNumber)
                        .param("state", "DRAFT")
                        .param("page", "0")
                        .param("size", "20")
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = TestFixtures.json(page).path("data").path("items");
        assertThat(items).hasSize(1);
        assertThat(items.get(0).path("id").asLong()).isEqualTo(id);

        mockMvc.perform(get("/api/v1/parts/{id}/revisions", id)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].revision").value("A"))
                .andExpect(jsonPath("$.data[0].state").value("DRAFT"));
    }

    @Test
    void duplicatePartNumberIsRejected() throws Exception {
        String partNumber = "P-" + TestFixtures.uniqueSuffix();
        createPart(partNumber);

        mockMvc.perform(post("/api/v1/parts")
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partBody(partNumber)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40904));
    }

    @Test
    void invalidTransitionIsRejected() throws Exception {
        long id = createPart("P-" + TestFixtures.uniqueSuffix()).path("id").asLong();

        mockMvc.perform(post("/api/v1/parts/{id}/transitions", id)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetState\":\"RELEASED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));
    }

    @Test
    void lifecycleTransitionAndRevisionFlow() throws Exception {
        long id = createPart("P-" + TestFixtures.uniqueSuffix()).path("id").asLong();

        mockMvc.perform(post("/api/v1/parts/{id}/transitions", id)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetState\":\"IN_WORK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lifecycleState").value("IN_WORK"));

        mockMvc.perform(post("/api/v1/parts/{id}/transitions", id)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetState\":\"RELEASED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lifecycleState").value("RELEASED"));

        mockMvc.perform(post("/api/v1/parts/{id}/revisions", id)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"changeReason\":\"update bracket\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.currentRevision").value("B"))
                .andExpect(jsonPath("$.data.lifecycleState").value("IN_WORK"));

        MvcResult history = mockMvc.perform(get("/api/v1/parts/{id}/revisions", id)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andReturn();
        JsonNode revisions = TestFixtures.json(history).path("data");
        assertThat(revisions.get(0).path("revision").asText()).isEqualTo("B");
        assertThat(revisions.get(0).path("state").asText()).isEqualTo("IN_WORK");
        assertThat(revisions.get(1).path("revision").asText()).isEqualTo("A");
        assertThat(revisions.get(1).path("state").asText()).isEqualTo("RELEASED");
        assertThat(revisions.get(1).path("releasedAt").asText()).isNotBlank();
    }

    @Test
    void updateRefreshesCachedDetail() throws Exception {
        long id = createPart("P-" + TestFixtures.uniqueSuffix()).path("id").asLong();

        mockMvc.perform(get("/api/v1/parts/{id}", id).with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/parts/{id}", id)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed Bracket\",\"category\":\"BRACKET\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Renamed Bracket"))
                .andExpect(jsonPath("$.data.category").value("BRACKET"));

        mockMvc.perform(get("/api/v1/parts/{id}", id).with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Renamed Bracket"));
    }

    @Test
    void updateReleasedPartIsRejected() throws Exception {
        long id = createPart("P-" + TestFixtures.uniqueSuffix()).path("id").asLong();
        transition(id, "IN_WORK");
        transition(id, "RELEASED");

        mockMvc.perform(put("/api/v1/parts/{id}", id)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Late Edit\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));
    }

    @Test
    void viewerCannotCreateOrUpdate() throws Exception {
        String partNumber = "P-" + TestFixtures.uniqueSuffix();

        mockMvc.perform(post("/api/v1/parts")
                        .with(TestFixtures.asEngineer(viewer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partBody(partNumber)))
                .andExpect(status().isForbidden());

        long id = createPart(partNumber).path("id").asLong();

        mockMvc.perform(put("/api/v1/parts/{id}", id)
                        .with(TestFixtures.as(viewerPrincipal()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Viewer Edit\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidPartNumberIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/parts")
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partBody("no spaces allowed")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void unknownPartReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/parts/{id}", 9_999_999L)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40403));
    }

    private UserPrincipal viewerPrincipal() {
        return new UserPrincipal(viewer.getId(), viewer.getUsername(), viewer.getRole());
    }

    private void transition(long id, String targetState) throws Exception {
        mockMvc.perform(post("/api/v1/parts/{id}/transitions", id)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetState\":\"" + targetState + "\"}"))
                .andExpect(status().isOk());
    }

    private JsonNode createPart(String partNumber) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/parts")
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partBody(partNumber)))
                .andExpect(status().isCreated())
                .andReturn();
        return TestFixtures.json(result).path("data");
    }

    private String partBody(String partNumber) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partNumber", partNumber);
        body.put("name", "Bracket " + partNumber);
        body.put("category", "BRACKET");
        body.put("description", "test part");
        return objectMapper.writeValueAsString(body);
    }
}
