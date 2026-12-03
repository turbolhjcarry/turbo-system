package com.turbo.system.ecn;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.turbo.system.ecn.repository.EcnAffectedItemRepository;
import com.turbo.system.ecn.repository.EcnRepository;
import com.turbo.system.ecn.repository.EcnTransitionRepository;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.part.entity.Part;
import com.turbo.system.part.repository.PartRepository;
import com.turbo.system.support.AbstractIntegrationTest;
import com.turbo.system.support.TestFixtures;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

public abstract class AbstractEcnIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected PartRepository partRepository;

    @Autowired
    protected EcnRepository ecnRepository;

    @Autowired
    protected EcnAffectedItemRepository affectedItemRepository;

    @Autowired
    protected EcnTransitionRepository transitionRepository;

    protected Part part(String partNumber) {
        return partRepository.findByPartNumber(partNumber).orElseThrow();
    }

    protected static Map<String, Object> item(long partId, String changeType) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("partId", partId);
        item.put("changeType", changeType);
        item.put("note", "note-" + partId);
        return item;
    }

    protected static List<Map<String, Object>> items(Long... partIds) {
        return Arrays.stream(partIds).map(id -> item(id, "MODIFY")).toList();
    }

    protected Map<String, Object> createBody(String title, List<Map<String, Object>> items) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "description");
        body.put("priority", "HIGH");
        body.put("items", items);
        return body;
    }

    protected ResultActions createCall(User user, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/v1/ecns")
                .with(TestFixtures.asEngineer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    protected MvcResult createEcn(User user, String title, Long... partIds) throws Exception {
        return createCall(user, createBody(title, items(partIds)))
                .andExpect(status().isCreated())
                .andReturn();
    }

    protected long createEcnId(User user, String title, Long... partIds) throws Exception {
        return idOf(createEcn(user, title, partIds));
    }

    protected long idOf(MvcResult result) throws Exception {
        return TestFixtures.json(result).path("data").path("id").asLong();
    }

    protected JsonNode dataOf(MvcResult result) throws Exception {
        return TestFixtures.json(result).path("data");
    }

    protected ResultActions transitionCall(User user, long ecnId, String event, Long assigneeId, String remark)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("event", event);
        if (assigneeId != null) {
            body.put("assigneeId", assigneeId);
        }
        if (remark != null) {
            body.put("remark", remark);
        }
        return mockMvc.perform(post("/api/v1/ecns/{id}/transitions", ecnId)
                .with(TestFixtures.asEngineer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    protected ResultActions updateCall(User user, long ecnId, String title, String priority, Long... partIds)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "updated description");
        body.put("priority", priority);
        body.put("items", items(partIds));
        return mockMvc.perform(put("/api/v1/ecns/{id}", ecnId)
                .with(TestFixtures.asEngineer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }
}
