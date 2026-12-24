package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

@DisplayName("Видимость списаний: requester видит только свои, approver — все")
class VisibilityIT extends AbstractIntegrationTest {

    private long firstWriteOffId;
    private long secondWriteOffId;

    @BeforeEach
    void createRequester2() {
        Long userId = jdbc.queryForObject(
                "INSERT INTO app_users (username, password_hash) VALUES (?, ?) RETURNING id",
                Long.class, "requester2", SEED_PASSWORD_HASH);
        jdbc.update("INSERT INTO app_user_roles (user_id, role) VALUES (?, 'REQUESTER')", userId);
    }

    private void prepareTwoWriteOffs() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");

        MvcResult first = createWriteOff(requesterToken, "vis-1-" + UUID.randomUUID(), materialId, "1.0")
                .andExpect(status().isCreated()).andReturn();
        MvcResult second = createWriteOff(requesterToken, "vis-2-" + UUID.randomUUID(), materialId, "2.0")
                .andExpect(status().isCreated()).andReturn();

        firstWriteOffId = jsonLong(first, "$.id");
        secondWriteOffId = jsonLong(second, "$.id");
    }

    @Test
    @DisplayName("Requester видит в списке только свои списания")
    void requesterSeesOnlyOwnWriteOffs() throws Exception {
        prepareTwoWriteOffs();

        MvcResult list = mockMvc.perform(get("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, login("requester")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andReturn();

        List<Number> ids = com.jayway.jsonpath.JsonPath.read(body(list), "$.content[*].id");
        assertThat(ids).extracting(Number::longValue)
                .containsExactlyInAnyOrder(firstWriteOffId, secondWriteOffId)
                .doesNotContain(999_999L);
    }

    @Test
    @DisplayName("Другой requester не видит чужих списаний и получает 404 на чужой id")
    void otherRequesterCannotSeeForeignWriteOffs() throws Exception {
        prepareTwoWriteOffs();
        String otherToken = login("requester2");

        mockMvc.perform(get("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content").isEmpty());

        mockMvc.perform(get("/api/v1/write-offs/{id}", firstWriteOffId)
                        .header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("Appover видит оба чужих списания и может прочитать каждое по id")
    void approverSeesAllWriteOffs() throws Exception {
        prepareTwoWriteOffs();
        String approverToken = login("approver");

        MvcResult list = mockMvc.perform(get("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andReturn();

        List<Number> ids = com.jayway.jsonpath.JsonPath.read(body(list), "$.content[*].id");
        assertThat(ids).extracting(Number::longValue)
                .containsExactlyInAnyOrder(firstWriteOffId, secondWriteOffId);

        mockMvc.perform(get("/api/v1/write-offs/{id}", secondWriteOffId)
                        .header(HttpHeaders.AUTHORIZATION, approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(secondWriteOffId))
                .andExpect(jsonPath("$.requester").value("requester"));
    }

    @Test
    @DisplayName("Фильтр по статусу учитывает права: requester ищет только среди своих")
    void statusFilterRespectsVisibility() throws Exception {
        prepareTwoWriteOffs();
        approve(login("approver"), firstWriteOffId).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/write-offs").param("status", "APPROVED")
                        .header(HttpHeaders.AUTHORIZATION, login("requester")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(firstWriteOffId));

        mockMvc.perform(get("/api/v1/write-offs").param("status", "NEW")
                        .header(HttpHeaders.AUTHORIZATION, login("requester")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(secondWriteOffId));

        mockMvc.perform(get("/api/v1/write-offs").param("status", "APPROVED")
                        .header(HttpHeaders.AUTHORIZATION, login("requester2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
