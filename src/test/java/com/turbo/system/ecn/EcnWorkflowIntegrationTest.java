package com.turbo.system.ecn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.support.TestFixtures;
import java.time.Year;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class EcnWorkflowIntegrationTest extends AbstractEcnIntegrationTest {

    @Test
    void fullLifecycleFollowsStateMachine() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);
        User engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        User reviewer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        String title = "drive unit change " + TestFixtures.uniqueSuffix();

        JsonNode created = dataOf(createEcn(engineer, title, part("TP-1000").getId()));
        long ecnId = created.path("id").asLong();
        String code = created.path("code").asText();

        assertThat(code).matches("ECN-" + Year.now(ZoneOffset.UTC).getValue() + "-\\d{4}");
        assertThat(created.path("state").asText()).isEqualTo("DRAFT");
        assertThat(created.path("priority").asText()).isEqualTo("HIGH");
        assertThat(created.path("requesterId").asLong()).isEqualTo(engineer.getId());
        assertThat(created.path("requesterName").asText()).isEqualTo(engineer.getUsername());
        assertThat(created.path("items").size()).isEqualTo(1);
        assertThat(created.path("items").get(0).path("partNumber").asText()).isEqualTo("TP-1000");
        assertThat(created.path("items").get(0).path("partName").asText()).isNotBlank();
        assertThat(created.path("transitions").size()).isZero();
        assertThat(created.hasNonNull("submittedAt")).isFalse();

        JsonNode second = dataOf(createEcn(admin, "second " + TestFixtures.uniqueSuffix(),
                part("TP-1100").getId()));
        long firstSeq = Long.parseLong(code.substring(code.lastIndexOf('-') + 1));
        String secondCode = second.path("code").asText();
        long secondSeq = Long.parseLong(secondCode.substring(secondCode.lastIndexOf('-') + 1));
        assertThat(secondSeq).isEqualTo(firstSeq + 1);

        JsonNode submitted = dataOf(transitionCall(engineer, ecnId, "SUBMIT", null, null)
                .andExpect(status().isOk())
                .andReturn());
        assertThat(submitted.path("state").asText()).isEqualTo("SUBMITTED");
        assertThat(submitted.hasNonNull("submittedAt")).isTrue();
        assertThat(submitted.hasNonNull("decidedAt")).isFalse();

        JsonNode reviewing = dataOf(transitionCall(admin, ecnId, "ASSIGN_REVIEW", reviewer.getId(),
                "please review").andExpect(status().isOk()).andReturn());
        assertThat(reviewing.path("state").asText()).isEqualTo("REVIEWING");
        assertThat(reviewing.path("assigneeId").asLong()).isEqualTo(reviewer.getId());
        assertThat(reviewing.path("assigneeName").asText()).isEqualTo(reviewer.getDisplayName());

        JsonNode approved = dataOf(transitionCall(reviewer, ecnId, "APPROVE", null, "looks good")
                .andExpect(status().isOk()).andReturn());
        assertThat(approved.path("state").asText()).isEqualTo("APPROVED");
        assertThat(approved.hasNonNull("decidedAt")).isTrue();
        assertThat(approved.hasNonNull("implementedAt")).isFalse();

        JsonNode implemented = dataOf(transitionCall(engineer, ecnId, "IMPLEMENT", null, "rolled out")
                .andExpect(status().isOk()).andReturn());
        assertThat(implemented.path("state").asText()).isEqualTo("IMPLEMENTED");
        assertThat(implemented.hasNonNull("implementedAt")).isTrue();
        assertThat(implemented.path("items").size()).isEqualTo(1);

        mockMvc.perform(get("/api/v1/ecns/{id}", ecnId).with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(code))
                .andExpect(jsonPath("$.data.state").value("IMPLEMENTED"))
                .andExpect(jsonPath("$.data.transitions.length()").value(4))
                .andExpect(jsonPath("$.data.transitions[0].event").value("SUBMIT"))
                .andExpect(jsonPath("$.data.transitions[0].fromState").value("DRAFT"))
                .andExpect(jsonPath("$.data.transitions[0].toState").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.transitions[0].actor").value(engineer.getUsername()))
                .andExpect(jsonPath("$.data.transitions[1].event").value("ASSIGN_REVIEW"))
                .andExpect(jsonPath("$.data.transitions[1].actor").value(admin.getUsername()))
                .andExpect(jsonPath("$.data.transitions[1].remark").value("please review"))
                .andExpect(jsonPath("$.data.transitions[2].event").value("APPROVE"))
                .andExpect(jsonPath("$.data.transitions[2].fromState").value("REVIEWING"))
                .andExpect(jsonPath("$.data.transitions[3].event").value("IMPLEMENT"))
                .andExpect(jsonPath("$.data.transitions[3].fromState").value("APPROVED"))
                .andExpect(jsonPath("$.data.transitions[3].toState").value("IMPLEMENTED"));

        assertThat(ecnRepository.findById(ecnId).orElseThrow().getImplementedAt()).isNotNull();
    }

    @Test
    void illegalTransitionsAreRejected() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);
        long ecnId = createEcnId(admin, "illegal transition " + TestFixtures.uniqueSuffix(),
                part("TP-1100").getId());

        transitionCall(admin, ecnId, "APPROVE", null, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907))
                .andExpect(jsonPath("$.message", containsString("DRAFT")))
                .andExpect(jsonPath("$.message", containsString("APPROVE")));

        transitionCall(admin, ecnId, "IMPLEMENT", null, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));

        transitionCall(admin, ecnId, "SUBMIT", null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("SUBMITTED"));

        transitionCall(admin, ecnId, "IMPLEMENT", null, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907))
                .andExpect(jsonPath("$.message", containsString("SUBMITTED")))
                .andExpect(jsonPath("$.message", containsString("IMPLEMENT")));

        transitionCall(admin, ecnId, "ASSIGN_REVIEW", null, null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        transitionCall(admin, ecnId, "ASSIGN_REVIEW", 99999999L, null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        User disabled = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        disabled.setEnabled(false);
        userRepository.saveAndFlush(disabled);

        transitionCall(admin, ecnId, "ASSIGN_REVIEW", disabled.getId(), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        mockMvc.perform(get("/api/v1/ecns/{id}", ecnId).with(TestFixtures.asEngineer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.transitions.length()").value(1));
    }

    @Test
    void updateIsRejectedOutsideDraft() throws Exception {
        User requester = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        long partId = part("TP-1000").getId();
        long ecnId = createEcnId(requester, "non draft update " + TestFixtures.uniqueSuffix(), partId);

        transitionCall(requester, ecnId, "SUBMIT", null, null).andExpect(status().isOk());

        updateCall(requester, ecnId, "too late", "LOW", partId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));

        assertThat(ecnRepository.findById(ecnId).orElseThrow().getTitle())
                .startsWith("non draft update ");
    }

    @Test
    void permissionsAreEnforcedAndRejectedCanBeReopened() throws Exception {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);
        User requester = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        User reviewer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
        User outsider = TestFixtures.persistUser(userRepository, Role.ENGINEER);

        long ecnId = createEcnId(requester, "permissions " + TestFixtures.uniqueSuffix(),
                part("TP-1200").getId());

        transitionCall(outsider, ecnId, "SUBMIT", null, null)
                .andExpect(status().isForbidden());

        transitionCall(requester, ecnId, "SUBMIT", null, null)
                .andExpect(status().isOk());

        transitionCall(outsider, ecnId, "ASSIGN_REVIEW", reviewer.getId(), null)
                .andExpect(status().isForbidden());

        transitionCall(admin, ecnId, "ASSIGN_REVIEW", reviewer.getId(), "review please")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assigneeId").value(reviewer.getId().intValue()));

        transitionCall(outsider, ecnId, "APPROVE", null, null)
                .andExpect(status().isForbidden());

        transitionCall(reviewer, ecnId, "APPROVE", null, "lgtm")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("APPROVED"));

        long rejected = createEcnId(requester, "reopen " + TestFixtures.uniqueSuffix(),
                part("TP-1300").getId());
        transitionCall(requester, rejected, "SUBMIT", null, null).andExpect(status().isOk());
        transitionCall(admin, rejected, "ASSIGN_REVIEW", reviewer.getId(), null).andExpect(status().isOk());
        transitionCall(reviewer, rejected, "REJECT", null, "missing test evidence")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("REJECTED"));

        transitionCall(reviewer, rejected, "REOPEN", null, null)
                .andExpect(status().isForbidden());

        transitionCall(requester, rejected, "REOPEN", null, "fix and resubmit")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("DRAFT"));

        mockMvc.perform(get("/api/v1/ecns/{id}", rejected).with(TestFixtures.asEngineer(requester)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.transitions.length()").value(4))
                .andExpect(jsonPath("$.data.transitions[2].event").value("REJECT"))
                .andExpect(jsonPath("$.data.transitions[2].toState").value("REJECTED"))
                .andExpect(jsonPath("$.data.transitions[3].event").value("REOPEN"))
                .andExpect(jsonPath("$.data.transitions[3].fromState").value("REJECTED"))
                .andExpect(jsonPath("$.data.transitions[3].toState").value("DRAFT"))
                .andExpect(jsonPath("$.data.transitions[3].actor").value(requester.getUsername()))
                .andExpect(jsonPath("$.data.transitions[3].remark").value("fix and resubmit"));
    }
}
