package com.turbo.system.ecn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.turbo.system.ecn.entity.EcnAffectedItem;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.support.TestFixtures;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

class EcnCreationIntegrationTest extends AbstractEcnIntegrationTest {

    @Test
    void emptyItemsAreRejected() throws Exception {
        User engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        createCall(engineer, createBody("empty " + TestFixtures.uniqueSuffix(), List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void duplicatePartIdsAreRejected() throws Exception {
        User engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        long partId = part("TP-1000").getId();
        createCall(engineer, createBody("duplicate " + TestFixtures.uniqueSuffix(),
                List.of(item(partId, "MODIFY"), item(partId, "OBSOLETE"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    void unknownPartIsRejected() throws Exception {
        User engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        createCall(engineer, createBody("unknown part " + TestFixtures.uniqueSuffix(),
                List.of(item(99999999L, "ADD"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40403));
    }

    @Test
    void viewerCannotCreateEcn() throws Exception {
        User viewer = TestFixtures.persistUser(userRepository, Role.VIEWER);
        createCall(viewer, createBody("viewer " + TestFixtures.uniqueSuffix(),
                List.of(item(part("TP-1000").getId(), "MODIFY"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void detailExposesPartNumberAndTransitions() throws Exception {
        User engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        long ecnId = createEcnId(engineer, "detail " + TestFixtures.uniqueSuffix(),
                part("TP-1200").getId());

        mockMvc.perform(get("/api/v1/ecns/{id}", ecnId).with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].partNumber").value("TP-1200"))
                .andExpect(jsonPath("$.data.items[0].partName").value("Gearbox Housing"))
                .andExpect(jsonPath("$.data.items[0].changeType").value("MODIFY"))
                .andExpect(jsonPath("$.data.transitions.length()").value(0));
    }

    @Test
    void missingEcnReturnsNotFound() throws Exception {
        User engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        mockMvc.perform(get("/api/v1/ecns/{id}", 99999999L).with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40404));
    }

    @Test
    void updateReplacesItemsOnlyWhileDraft() throws Exception {
        User requester = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        User other = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        long tp1000 = part("TP-1000").getId();
        long tp1100 = part("TP-1100").getId();
        long tp1200 = part("TP-1200").getId();
        long ecnId = createEcnId(requester, "update " + TestFixtures.uniqueSuffix(), tp1000);

        updateCall(other, ecnId, "hijacked", "LOW", tp1100)
                .andExpect(status().isForbidden());

        String newTitle = "renamed " + TestFixtures.uniqueSuffix();
        JsonNode updated = dataOf(updateCall(requester, ecnId, newTitle, "URGENT", tp1100, tp1200)
                .andExpect(status().isOk())
                .andReturn());
        assertThat(updated.path("title").asText()).isEqualTo(newTitle);
        assertThat(updated.path("priority").asText()).isEqualTo("URGENT");
        assertThat(updated.path("items").size()).isEqualTo(2);
        assertThat(updated.path("items").get(0).path("partNumber").asText()).isEqualTo("TP-1100");
        assertThat(updated.path("items").get(1).path("partNumber").asText()).isEqualTo("TP-1200");

        assertThat(affectedItemRepository.findByEcnId(ecnId))
                .extracting(EcnAffectedItem::getPartId)
                .containsExactlyInAnyOrder(tp1100, tp1200);

        assertThat(ecnRepository.findById(ecnId).orElseThrow().getTitle()).isEqualTo(newTitle);
    }

    @Test
    void listFiltersByKeywordStateAndRequester() throws Exception {
        User alice = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        User bob = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        String keyword = "Q" + TestFixtures.uniqueSuffix();
        long first = createEcnId(alice, keyword + " alpha", part("TP-1000").getId());
        long second = createEcnId(alice, keyword + " beta", part("TP-1100").getId());
        createEcnId(bob, "unrelated " + TestFixtures.uniqueSuffix(), part("TP-1200").getId());

        MvcResult result = mockMvc.perform(get("/api/v1/ecns")
                        .param("keyword", keyword)
                        .param("state", "DRAFT")
                        .param("requesterId", alice.getId().toString())
                        .param("page", "0")
                        .param("size", "10")
                        .with(TestFixtures.asEngineer(alice)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode data = TestFixtures.json(result).path("data");
        assertThat(data.path("total").asLong()).isEqualTo(2);
        assertThat(data.path("items").size()).isEqualTo(2);
        assertThat(data.path("items").get(0).path("id").asLong()).isEqualTo(second);
        assertThat(data.path("items").get(1).path("id").asLong()).isEqualTo(first);
        for (JsonNode row : data.path("items")) {
            assertThat(row.path("title").asText()).contains(keyword);
            assertThat(row.path("state").asText()).isEqualTo("DRAFT");
            assertThat(row.path("requesterId").asLong()).isEqualTo(alice.getId());
            assertThat(row.path("code").asText()).startsWith("ECN-");
        }
    }

    @Test
    void listFiltersByPriority() throws Exception {
        User engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        String marker = "P" + TestFixtures.uniqueSuffix();
        Map<String, Object> body = createBody(marker, List.of(item(part("TP-1300").getId(), "MODIFY")));
        body.put("priority", "URGENT");
        createCall(engineer, body).andExpect(status().isCreated());

        MvcResult result = mockMvc.perform(get("/api/v1/ecns")
                        .param("keyword", marker)
                        .param("priority", "URGENT")
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(TestFixtures.json(result).path("data").path("total").asLong()).isEqualTo(1);
    }
}
