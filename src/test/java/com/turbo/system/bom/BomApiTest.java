package com.turbo.system.bom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.support.AbstractIntegrationTest;
import com.turbo.system.support.TestFixtures;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class BomApiTest extends AbstractIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    private User engineer;

    @BeforeEach
    void setUp() {
        engineer = TestFixtures.persistUser(userRepository, Role.ENGINEER);
    }

    @Test
    void demoAssemblyTreeHasExpectedDepthAndLeaves() throws Exception {
        long assembly = demoId("TP-1000");

        MvcResult result = mockMvc.perform(get("/api/v1/parts/{id}/bom/tree", assembly)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.partNumber").value("TP-1000"))
                .andReturn();

        JsonNode root = TestFixtures.json(result).path("data");
        assertThat(root.path("quantity").decimalValue()).isEqualByComparingTo("1");
        assertThat(root.path("children")).hasSize(2);

        JsonNode housing = childByNumber(root, "TP-1200");
        assertThat(housing.path("quantity").decimalValue()).isEqualByComparingTo("1");
        assertThat(housing.path("children")).hasSize(2);

        JsonNode bearing = childByNumber(housing, "TP-1300");
        assertThat(bearing.path("quantity").decimalValue()).isEqualByComparingTo("2");
        assertThat(bearing.path("children")).isEmpty();

        JsonNode bolt = childByNumber(housing, "TP-1400");
        assertThat(bolt.path("quantity").decimalValue()).isEqualByComparingTo("4");
        assertThat(bolt.path("children")).isEmpty();

        JsonNode controller = childByNumber(root, "TP-1100");
        assertThat(controller.path("children")).hasSize(1);
        assertThat(childByNumber(controller, "TP-1300").path("quantity").decimalValue())
                .isEqualByComparingTo("1");

        mockMvc.perform(get("/api/v1/parts/{id}/bom/tree", assembly)
                        .param("maxDepth", "1")
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.children").isEmpty());
    }

    @Test
    void demoAssemblyFlattenRollsUpQuantities() throws Exception {
        long assembly = demoId("TP-1000");

        MvcResult result = mockMvc.perform(get("/api/v1/parts/{id}/bom/flatten", assembly)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode rows = TestFixtures.json(result).path("data");
        assertThat(rows).hasSize(4);

        assertThat(rowByNumber(rows, "TP-1300").path("totalQuantity").decimalValue())
                .isEqualByComparingTo("3");
        assertThat(rowByNumber(rows, "TP-1400").path("totalQuantity").decimalValue())
                .isEqualByComparingTo("4");

        List<String> numbers = new ArrayList<>();
        rows.forEach(row -> numbers.add(row.path("partNumber").asText()));
        assertThat(numbers).isSorted();
    }

    @Test
    void whereUsedFindsDirectAndRecursiveParents() throws Exception {
        long bearing = demoId("TP-1300");

        MvcResult direct = mockMvc.perform(get("/api/v1/parts/{id}/where-used", bearing)
                        .param("recursive", "false")
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode directRows = TestFixtures.json(direct).path("data");
        assertThat(directRows).hasSize(2);
        assertThat(parentNumbers(directRows)).containsExactly("TP-1100", "TP-1200");

        MvcResult recursive = mockMvc.perform(get("/api/v1/parts/{id}/where-used", bearing)
                        .param("recursive", "true")
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode recursiveRows = TestFixtures.json(recursive).path("data");
        assertThat(parentNumbers(recursiveRows)).containsExactly("TP-1100", "TP-1200", "TP-1000");
        assertThat(recursiveRows.get(0).path("depth").asInt()).isEqualTo(1);
        assertThat(recursiveRows.get(1).path("depth").asInt()).isEqualTo(1);
        assertThat(recursiveRows.get(2).path("depth").asInt()).isEqualTo(2);
        assertThat(recursiveRows.get(2).path("parentPartNumber").asText()).isEqualTo("TP-1000");
    }

    @Test
    void threeLevelChainIsCreatedAndRolledUp() throws Exception {
        String topNumber = "P-" + TestFixtures.uniqueSuffix();
        String middleNumber = "P-" + TestFixtures.uniqueSuffix();
        String leafPartNumber = "P-" + TestFixtures.uniqueSuffix();
        long top = createPart(topNumber);
        long middle = createPart(middleNumber);
        long leaf = createPart(leafPartNumber);

        addLine(top, middle, "2");
        addLine(middle, leaf, "3");

        MvcResult flatten = mockMvc.perform(get("/api/v1/parts/{id}/bom/flatten", top)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode rows = TestFixtures.json(flatten).path("data");
        assertThat(rows).hasSize(2);
        assertThat(rowByNumber(rows, leafPartNumber).path("totalQuantity").decimalValue())
                .isEqualByComparingTo("6");
        assertThat(rowByNumber(rows, middleNumber).path("totalQuantity").decimalValue())
                .isEqualByComparingTo("2");

        MvcResult tree = mockMvc.perform(get("/api/v1/parts/{id}/bom/tree", top)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = TestFixtures.json(tree).path("data");
        JsonNode middleNode = root.path("children").get(0);
        assertThat(middleNode.path("partId").asLong()).isEqualTo(middle);
        assertThat(middleNode.path("children").get(0).path("partId").asLong()).isEqualTo(leaf);
        assertThat(middleNode.path("children").get(0).path("quantity").decimalValue())
                .isEqualByComparingTo("3");

        MvcResult whereUsed = mockMvc.perform(get("/api/v1/parts/{id}/where-used", leaf)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode parents = TestFixtures.json(whereUsed).path("data");
        assertThat(parents).hasSize(2);
        assertThat(parents.get(0).path("parentPartId").asLong()).isEqualTo(middle);
        assertThat(parents.get(0).path("depth").asInt()).isEqualTo(1);
        assertThat(parents.get(1).path("parentPartId").asLong()).isEqualTo(top);
        assertThat(parents.get(1).path("depth").asInt()).isEqualTo(2);
    }

    @Test
    void duplicateRelationshipIsRejected() throws Exception {
        long parent = createPart("P-" + TestFixtures.uniqueSuffix());
        long child = createPart("P-" + TestFixtures.uniqueSuffix());
        addLine(parent, child, "1");

        mockMvc.perform(post("/api/v1/parts/{parentId}/bom", parent)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(child, "2")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40905));
    }

    @Test
    void indirectCycleIsRejected() throws Exception {
        long partA = createPart("P-" + TestFixtures.uniqueSuffix());
        long partB = createPart("P-" + TestFixtures.uniqueSuffix());
        long partC = createPart("P-" + TestFixtures.uniqueSuffix());

        addLine(partA, partB, "1");
        addLine(partB, partC, "1");

        mockMvc.perform(post("/api/v1/parts/{parentId}/bom", partC)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(partA, "1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40906));
    }

    @Test
    void selfReferenceIsRejected() throws Exception {
        long part = createPart("P-" + TestFixtures.uniqueSuffix());

        mockMvc.perform(post("/api/v1/parts/{parentId}/bom", part)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(part, "1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40906));
    }

    @Test
    void bomLineIsUpdatedAndDeleted() throws Exception {
        long parent = createPart("P-" + TestFixtures.uniqueSuffix());
        long child = createPart("P-" + TestFixtures.uniqueSuffix());
        JsonNode line = addLine(parent, child, "2");
        long lineId = line.path("id").asLong();

        MvcResult updated = mockMvc.perform(put("/api/v1/bom-lines/{id}", lineId)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":5,\"findNumber\":30,\"referenceDesignator\":\"R1,R2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.findNumber").value(30))
                .andExpect(jsonPath("$.data.referenceDesignator").value("R1,R2"))
                .andReturn();
        JsonNode updatedLine = TestFixtures.json(updated).path("data");
        assertThat(updatedLine.path("quantity").decimalValue()).isEqualByComparingTo("5");

        MvcResult flatten = mockMvc.perform(get("/api/v1/parts/{id}/bom/flatten", parent)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode rows = TestFixtures.json(flatten).path("data");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).path("totalQuantity").decimalValue()).isEqualByComparingTo("5");

        mockMvc.perform(delete("/api/v1/bom-lines/{id}", lineId)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/v1/bom-lines/{id}", lineId)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40405));

        mockMvc.perform(get("/api/v1/parts/{id}/bom/flatten", parent)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void unknownPartAndUnknownLineAreRejected() throws Exception {
        long existing = createPart("P-" + TestFixtures.uniqueSuffix());

        mockMvc.perform(post("/api/v1/parts/{parentId}/bom", 9_999_998L)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(existing, "1")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40403));

        mockMvc.perform(post("/api/v1/parts/{parentId}/bom", existing)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(9_999_998L, "1")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40403));

        mockMvc.perform(put("/api/v1/bom-lines/{id}", 9_999_997L)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40405));
    }

    @Test
    void nonPositiveQuantityAndBadDepthAreRejected() throws Exception {
        long parent = createPart("P-" + TestFixtures.uniqueSuffix());
        long child = createPart("P-" + TestFixtures.uniqueSuffix());

        mockMvc.perform(post("/api/v1/parts/{parentId}/bom", parent)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(child, "0")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(get("/api/v1/parts/{id}/bom/tree", parent)
                        .param("maxDepth", "0")
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(get("/api/v1/parts/{id}/bom/flatten", parent)
                        .param("maxDepth", "21")
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void viewerCannotModifyBom() throws Exception {
        User viewer = TestFixtures.persistUser(userRepository, Role.VIEWER);
        long parent = createPart("P-" + TestFixtures.uniqueSuffix());
        long child = createPart("P-" + TestFixtures.uniqueSuffix());

        mockMvc.perform(post("/api/v1/parts/{parentId}/bom", parent)
                        .with(TestFixtures.asEngineer(viewer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(child, "1")))
                .andExpect(status().isForbidden());
    }

    private long demoId(String partNumber) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/parts/by-number/{partNumber}", partNumber)
                        .with(TestFixtures.asEngineer(engineer)))
                .andExpect(status().isOk())
                .andReturn();
        return TestFixtures.json(result).path("data").path("id").asLong();
    }

    private long createPart(String partNumber) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partNumber", partNumber);
        body.put("name", "Part " + partNumber);
        body.put("category", "COMPONENT");
        body.put("unit", "PCS");
        MvcResult result = mockMvc.perform(post("/api/v1/parts")
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return TestFixtures.json(result).path("data").path("id").asLong();
    }

    private JsonNode addLine(long parentId, long childId, String quantity) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/parts/{parentId}/bom", parentId)
                        .with(TestFixtures.asEngineer(engineer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(childId, quantity)))
                .andExpect(status().isCreated())
                .andReturn();
        return TestFixtures.json(result).path("data");
    }

    private String lineBody(long childId, String quantity) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("childPartId", childId);
        body.put("quantity", new BigDecimal(quantity));
        return objectMapper.writeValueAsString(body);
    }

    private JsonNode childByNumber(JsonNode node, String partNumber) {
        for (JsonNode child : node.path("children")) {
            if (partNumber.equals(child.path("partNumber").asText())) {
                return child;
            }
        }
        throw new AssertionError("child not found: " + partNumber);
    }

    private JsonNode rowByNumber(JsonNode rows, String partNumber) {
        for (JsonNode row : rows) {
            if (partNumber.equals(row.path("partNumber").asText())) {
                return row;
            }
        }
        throw new AssertionError("row not found: " + partNumber);
    }

    private List<String> parentNumbers(JsonNode rows) {
        List<String> numbers = new ArrayList<>();
        rows.forEach(row -> numbers.add(row.path("parentPartNumber").asText()));
        return numbers;
    }
}
