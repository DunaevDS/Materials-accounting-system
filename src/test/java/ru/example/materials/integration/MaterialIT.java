package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.net.URI;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

@DisplayName("GET /api/v1/materials/{id} и создание материала")
class MaterialIT extends AbstractIntegrationTest {

    private static final String CREATE_BODY = """
            {"code":"MAT-777","name":"Bolt M8","unit":"pcs","balance":12.5,"unitPrice":3.25}
            """;

    @Test
    @DisplayName("POST /materials (admin) -> 201 и Location указывает на существующий ресурс")
    void createdMaterialIsAvailableByLocation() throws Exception {
        String adminToken = login("admin");

        MvcResult created = mockMvc.perform(post("/api/v1/materials")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value("MAT-777"))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();

        long id = jsonLong(created, "$.id");
        String location = created.getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).isNotNull();
        assertThat(URI.create(location).getPath()).isEqualTo("/api/v1/materials/" + id);

        mockMvc.perform(get(URI.create(location).getPath())
                        .header(HttpHeaders.AUTHORIZATION, login("approver")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.code").value("MAT-777"))
                .andExpect(jsonPath("$.name").value("Bolt M8"))
                .andExpect(jsonPath("$.unit").value("pcs"))
                .andExpect(jsonPath("$.balance").value(12.5))
                .andExpect(jsonPath("$.unitPrice").value(3.25))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn();

        MvcResult fetched = mockMvc.perform(get(URI.create(location).getPath())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(fetched)).contains("\"balance\":12.5000", "\"unitPrice\":3.2500");
        assertThat(jdbc.queryForObject(
                "SELECT balance FROM materials WHERE id = ?", BigDecimal.class, id))
                .isEqualByComparingTo("12.5");
    }

    @Test
    @DisplayName("GET /materials/{id} для seed-материала -> 200 с ожидаемыми полями")
    void existingMaterialIsReturned() throws Exception {
        long id = materialId("MAT-002");

        mockMvc.perform(get("/api/v1/materials/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, login("requester")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.code").value("MAT-002"))
                .andExpect(jsonPath("$.unitPrice").value(9.9));
    }

    @Test
    @DisplayName("GET /materials/{id} несуществующего материала -> 404 RESOURCE_NOT_FOUND")
    void unknownMaterialReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/materials/{id}", 999_999L)
                        .header(HttpHeaders.AUTHORIZATION, login("requester")))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("GET /materials/{id} без токена -> 401")
    void materialByIdRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/materials/{id}", materialId("MAT-001")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("Создание материала с дублирующимся code -> 409")
    void duplicateMaterialCodeConflicts() throws Exception {
        mockMvc.perform(post("/api/v1/materials")
                        .header(HttpHeaders.AUTHORIZATION, login("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"MAT-001\",\"name\":\"Dup\",\"unit\":\"kg\","
                                + "\"balance\":1,\"unitPrice\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DATA_INTEGRITY_VIOLATION"));
    }

    @Test
    @DisplayName("Только admin может создавать материалы: approver -> 403")
    void approverCannotCreateMaterial() throws Exception {
        mockMvc.perform(post("/api/v1/materials")
                        .header(HttpHeaders.AUTHORIZATION, login("approver"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
}
