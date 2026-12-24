package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

@DisplayName("Валидация входных данных")
class ValidationIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("quantity=0 -> 400 с описанием нарушения по полю quantity")
    void zeroQuantityIsRejected() throws Exception {
        assertQuantityRejected("0");
    }

    @Test
    @DisplayName("quantity=-1 -> 400 с описанием нарушения по полю quantity")
    void negativeQuantityIsRejected() throws Exception {
        assertQuantityRejected("-1");
    }

    @Test
    @DisplayName("quantity с 5 знаками после запятой -> 400")
    void quantityWithTooManyFractionDigitsIsRejected() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");

        createWriteOff(requesterToken, "valid-scale-" + UUID.randomUUID(), materialId, "1.00001")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    @DisplayName("materialId=null -> 400 с описанием нарушения по полю materialId")
    void nullMaterialIdIsRejected() throws Exception {
        String requesterToken = login("requester");

        mockMvc.perform(post("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, requesterToken)
                        .header("Idempotency-Key", "valid-null-mat-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialId\":null,\"quantity\":1.0}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("materialId"));
    }

    @Test
    @DisplayName("Отсутствует Idempotency-Key -> 400")
    void missingIdempotencyKeyIsRejected() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");

        mockMvc.perform(post("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeOffBody(materialId, "1.0")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("Idempotency-Key короче 8 символов -> 400 с описанием нарушения")
    void tooShortIdempotencyKeyIsRejected() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");

        var result = mockMvc.perform(post("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, requesterToken)
                        .header("Idempotency-Key", "short")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeOffBody(materialId, "1.0")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn();

        String responseBody = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat((Iterable<?>) JsonPath.read(responseBody, "$.errors")).isNotEmpty();
        mockMvc.perform(post("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, requesterToken)
                        .header("Idempotency-Key", "bad key with spaces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeOffBody(materialId, "1.0")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("size=101 для списка материалов -> 400 с описанием нарушения")
    void tooLargePageSizeIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/materials").param("size", "101")
                        .header(HttpHeaders.AUTHORIZATION, login("requester")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    @DisplayName("size=0 и page=-1 -> 400")
    void invalidPagingIsRejected() throws Exception {
        String token = login("requester");

        mockMvc.perform(get("/api/v1/materials").param("size", "0")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/materials").param("page", "-1")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Некорректный JSON -> 400")
    void malformedJsonIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, login("requester"))
                        .header("Idempotency-Key", "valid-malformed-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-a-json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("Неизвестный статус в фильтре списка -> 400")
    void unknownStatusFilterIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/write-offs").param("status", "UNKNOWN")
                        .header(HttpHeaders.AUTHORIZATION, login("approver")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Дробный materialId (1.9) -> 400 и строка write_offs не создаётся")
    void fractionalMaterialIdIsRejected() throws Exception {
        String requesterToken = login("requester");
        String key = "valid-float-" + UUID.randomUUID();

        mockMvc.perform(post("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, requesterToken)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialId\":1.9,\"quantity\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        assertThat(countWriteOffsByKey(key)).isZero();
        Long total = jdbc.queryForObject("SELECT count(*) FROM write_offs", Long.class);
        assertThat(total).as("ни одна строка write_offs не должна появиться").isZero();
    }

    @Test
    @DisplayName("Дробный materialId (1.0) не должен маскироваться под целое -> 400")
    void integralFloatMaterialIdIsRejected() throws Exception {
        String requesterToken = login("requester");
        String key = "valid-float-int-" + UUID.randomUUID();

        mockMvc.perform(post("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, requesterToken)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialId\":1.0,\"quantity\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        assertThat(countWriteOffsByKey(key)).isZero();
    }

    @Test
    @DisplayName("page=10001 для write-offs -> 400")
    void tooLargePageIsRejectedForWriteOffs() throws Exception {
        mockMvc.perform(get("/api/v1/write-offs").param("page", "10001").param("size", "20")
                        .header(HttpHeaders.AUTHORIZATION, login("approver")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    @DisplayName("page=10001 для materials -> 400")
    void tooLargePageIsRejectedForMaterials() throws Exception {
        mockMvc.perform(get("/api/v1/materials").param("page", "10001").param("size", "20")
                        .header(HttpHeaders.AUTHORIZATION, login("requester")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    @DisplayName("Граничное значение page=10000 допустимо -> 200 с пустой страницей")
    void maxPageBoundaryIsAccepted() throws Exception {
        mockMvc.perform(get("/api/v1/write-offs").param("page", "10000").param("size", "20")
                        .header(HttpHeaders.AUTHORIZATION, login("approver")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(10000))
                .andExpect(jsonPath("$.content").isEmpty());

        mockMvc.perform(get("/api/v1/materials").param("page", "10000").param("size", "20")
                        .header(HttpHeaders.AUTHORIZATION, login("approver")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(10000))
                .andExpect(jsonPath("$.content").isEmpty());
    }

    private void assertQuantityRejected(String quantity) throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");

        createWriteOff(requesterToken, "valid-qty-" + UUID.randomUUID(), materialId, quantity)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("quantity"));
    }
}
