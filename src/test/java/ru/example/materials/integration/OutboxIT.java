package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import ru.example.materials.outbox.OutboxRelay;

@DisplayName("Transactional outbox: запись событий и работа relay")
class OutboxIT extends AbstractIntegrationTest {

    @Autowired
    private OutboxRelay relay;

    @Test
    @DisplayName("Создание списания пишет WRITE_OFF_CREATED в той же транзакции, relay помечает published_at")
    void createdEventIsStoredAndPublished() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");

        MvcResult created = createWriteOff(requesterToken, "outbox-create-" + UUID.randomUUID(), materialId, "1.5")
                .andExpect(status().isCreated()).andReturn();
        long writeOffId = jsonLong(created, "$.id");

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT aggregate_type, aggregate_id, event_type, payload, published_at, attempts
                FROM outbox_events WHERE event_type = 'WRITE_OFF_CREATED' AND aggregate_id = ?
                """, writeOffId);

        assertThat(row.get("aggregate_type")).isEqualTo("WriteOff");
        assertThat(((Number) row.get("aggregate_id")).longValue()).isEqualTo(writeOffId);
        assertThat(row.get("event_type")).isEqualTo("WRITE_OFF_CREATED");
        assertThat(row.get("published_at")).isNull();
        assertThat(((Number) row.get("attempts")).intValue()).isZero();
        assertThat(String.valueOf(row.get("payload")))
                .contains("\"writeOffId\":" + writeOffId)
                .contains("\"status\":\"NEW\"")
                .contains("\"actor\":\"requester\"");

        relay.publishBatch();

        Long unpublished = jdbc.queryForObject("""
                SELECT count(*) FROM outbox_events
                WHERE event_type = 'WRITE_OFF_CREATED' AND aggregate_id = ? AND published_at IS NULL
                """, Long.class, writeOffId);
        assertThat(unpublished).isZero();
        Long published = jdbc.queryForObject("""
                SELECT count(*) FROM outbox_events
                WHERE event_type = 'WRITE_OFF_CREATED' AND aggregate_id = ? AND published_at IS NOT NULL
                """, Long.class, writeOffId);
        assertThat(published).isEqualTo(1);

        Long stillPublished = jdbc.queryForObject("""
                SELECT count(*) FROM outbox_events
                WHERE event_type = 'WRITE_OFF_CREATED' AND aggregate_id = ? AND published_at IS NOT NULL
                """, Long.class, writeOffId);
        relay.publishBatch();
        Long afterSecondRelay = jdbc.queryForObject("""
                SELECT count(*) FROM outbox_events
                WHERE event_type = 'WRITE_OFF_CREATED' AND aggregate_id = ? AND published_at IS NOT NULL
                """, Long.class, writeOffId);
        assertThat(afterSecondRelay).isEqualTo(stillPublished);
    }

    @Test
    @DisplayName("Approve пишет WRITE_OFF_APPROVED, complete пишет WRITE_OFF_COMPLETED")
    void approveAndCompleteAppendEvents() throws Exception {
        String requesterToken = login("requester");
        String approverToken = login("approver");
        long materialId = materialId("MAT-001");

        MvcResult created = createWriteOff(requesterToken, "outbox-flow-" + UUID.randomUUID(), materialId, "2.0")
                .andExpect(status().isCreated()).andReturn();
        long writeOffId = jsonLong(created, "$.id");

        approve(approverToken, writeOffId).andExpect(status().isOk());
        assertThat(countOutboxEvents(writeOffId, "WRITE_OFF_APPROVED")).isEqualTo(1);

        complete(approverToken, writeOffId).andExpect(status().isOk());
        assertThat(countOutboxEvents(writeOffId, "WRITE_OFF_COMPLETED")).isEqualTo(1);

        List<String> eventTypes = jdbc.queryForList("""
                SELECT event_type FROM outbox_events WHERE aggregate_id = ? ORDER BY id
                """, String.class, writeOffId);
        assertThat(eventTypes).containsExactly(
                "WRITE_OFF_CREATED", "WRITE_OFF_APPROVED", "WRITE_OFF_COMPLETED");

        relay.publishBatch();

        Long pending = jdbc.queryForObject("""
                SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND published_at IS NULL
                """, Long.class, writeOffId);
        assertThat(pending).isZero();
    }

    @Test
    @DisplayName("При неуспешном approve (недостаток остатка) событие WRITE_OFF_APPROVED не появляется")
    void failedApproveDoesNotAppendEvent() throws Exception {
        String requesterToken = login("requester");
        String approverToken = login("approver");
        setBalance("MAT-003", "5.0000");
        long materialId = materialId("MAT-003");

        MvcResult created = createWriteOff(requesterToken, "outbox-fail-" + UUID.randomUUID(), materialId, "10.0")
                .andExpect(status().isCreated()).andReturn();
        long writeOffId = jsonLong(created, "$.id");

        approve(approverToken, writeOffId).andExpect(status().isConflict());

        assertThat(countOutboxEvents(writeOffId, "WRITE_OFF_APPROVED")).isZero();
        assertThat(countOutboxEvents(writeOffId, "WRITE_OFF_COMPLETED")).isZero();
        assertThat(countOutboxEvents(writeOffId, "WRITE_OFF_CREATED")).isEqualTo(1);

        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ?", Long.class, writeOffId);
        assertThat(total).isEqualTo(1);
    }
}
