package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

@DisplayName("Идемпотентность создания списания")
class IdempotencyIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("Повтор с тем же ключом и телом -> 200, Idempotent-Replay: true, тот же id")
    void repeatedRequestReturnsSameWriteOff() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");
        String key = "idem-" + UUID.randomUUID();

        MvcResult first = createWriteOff(requesterToken, key, materialId, "2.5")
                .andExpect(status().isCreated())
                .andReturn();
        long firstId = jsonLong(first, "$.id");

        MvcResult second = createWriteOff(requesterToken, key, materialId, "2.5")
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(firstId))
                .andExpect(jsonPath("$.status").value("NEW"))
                .andReturn();

        assertThat(jsonLong(second, "$.id")).isEqualTo(firstId);
        assertThat(countWriteOffsByKey(key)).isEqualTo(1);
        assertThat(countOutboxEvents(firstId, "WRITE_OFF_CREATED")).isEqualTo(1);
    }

    @Test
    @DisplayName("Эквивалентная запись quantity (2.5 и 2.5000) считается тем же запросом")
    void equivalentQuantityScaleIsTreatedAsSameRequest() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-002");
        String key = "idem-scale-" + UUID.randomUUID();

        MvcResult first = createWriteOff(requesterToken, key, materialId, "2.5")
                .andExpect(status().isCreated())
                .andReturn();

        createWriteOff(requesterToken, key, materialId, "2.5000")
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(jsonLong(first, "$.id")));

        assertThat(countWriteOffsByKey(key)).isEqualTo(1);
    }

    @Test
    @DisplayName("Тот же ключ с другим телом -> 422")
    void sameKeyWithDifferentBodyReturnsUnprocessable() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");
        String key = "idem-conflict-" + UUID.randomUUID();

        createWriteOff(requesterToken, key, materialId, "1.0").andExpect(status().isCreated());

        createWriteOff(requesterToken, key, materialId, "2.0")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSE"));

        assertThat(countWriteOffsByKey(key)).isEqualTo(1);
    }

    @Test
    @DisplayName("Тот же ключ с другим материалом -> 422")
    void sameKeyWithDifferentMaterialReturnsUnprocessable() throws Exception {
        String requesterToken = login("requester");
        String key = "idem-other-material-" + UUID.randomUUID();

        createWriteOff(requesterToken, key, materialId("MAT-001"), "1.0").andExpect(status().isCreated());

        createWriteOff(requesterToken, key, materialId("MAT-003"), "1.0")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSE"));

        assertThat(countWriteOffsByKey(key)).isEqualTo(1);
    }

    @Test
    @DisplayName("Ключ, использованный другим пользователем с тем же телом, -> 422")
    void sameKeyUsedByAnotherRequesterReturnsUnprocessable() throws Exception {
        String requesterToken = login("requester");
        createRequester2();
        String otherToken = login("requester2");
        long materialId = materialId("MAT-001");
        String key = "idem-owner-" + UUID.randomUUID();

        createWriteOff(requesterToken, key, materialId, "1.0").andExpect(status().isCreated());

        createWriteOff(otherToken, key, materialId, "1.0")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSE"));

        assertThat(countWriteOffsByKey(key)).isEqualTo(1);
    }

    @Test
    @DisplayName("Граница: Idempotency-Key из 8 символов принимается")
    void eightCharacterIdempotencyKeyIsAccepted() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");
        String key = "abc12345";

        assertThat(key).hasSize(8);

        createWriteOff(requesterToken, key, materialId, "1.0")
                .andExpect(status().isCreated());

        assertThat(countWriteOffsByKey(key)).isEqualTo(1);
    }

    @Test
    @DisplayName("Граница: Idempotency-Key из 7 символов отклоняется -> 400, строка не создаётся")
    void sevenCharacterIdempotencyKeyIsRejected() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");
        String key = "abc1234";

        assertThat(key).hasSize(7);

        createWriteOff(requesterToken, key, materialId, "1.0")
                .andExpect(status().isBadRequest());

        assertThat(countWriteOffsByKey(key)).isZero();
    }

    @Test
    @DisplayName("Граница: Idempotency-Key из 128 символов принимается, из 129 -> 400")
    void maxLengthIdempotencyKeyBoundary() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");
        String maxKey = "k".repeat(128);
        String tooLongKey = "k".repeat(129);

        createWriteOff(requesterToken, maxKey, materialId, "1.0")
                .andExpect(status().isCreated());

        createWriteOff(requesterToken, tooLongKey, materialId, "1.0")
                .andExpect(status().isBadRequest());

        assertThat(countWriteOffsByKey(maxKey)).isEqualTo(1);
        assertThat(countWriteOffsByKey(tooLongKey)).isZero();
    }

    private void createRequester2() {        Long userId = jdbc.queryForObject(
                "INSERT INTO app_users (username, password_hash) VALUES (?, ?) RETURNING id",
                Long.class, "requester2", SEED_PASSWORD_HASH);
        jdbc.update("INSERT INTO app_user_roles (user_id, role) VALUES (?, 'REQUESTER')", userId);
    }
}
