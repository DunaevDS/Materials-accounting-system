package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

@DisplayName("Недостаточный остаток при согласовании")
class InsufficientBalanceIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("Списание больше остатка: approve -> 409, статус NEW, остаток не изменён")
    void approveWithInsufficientBalanceIsRejected() throws Exception {
        String requesterToken = login("requester");
        String approverToken = login("approver");
        setBalance("MAT-003", "5.0000");
        long materialId = materialId("MAT-003");

        MvcResult created = createWriteOff(requesterToken, "insufficient-" + UUID.randomUUID(), materialId, "10.0")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEW"))
                .andReturn();
        long writeOffId = jsonLong(created, "$.id");

        approve(approverToken, writeOffId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));

        mockMvc.perform(get("/api/v1/write-offs/{id}", writeOffId)
                        .header(HttpHeaders.AUTHORIZATION, approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.approvedBy").doesNotExist());
        assertThat(balanceOf("MAT-003")).isEqualByComparingTo("5.0000");
        assertThat(countOutboxEvents(writeOffId, "WRITE_OFF_APPROVED")).isZero();
        assertThat(countOutboxEvents(writeOffId, "WRITE_OFF_COMPLETED")).isZero();
    }

    @Test
    @DisplayName("Списание ровно равное остатку разрешено, остаток становится 0")
    void approveExactlyBalanceIsAllowed() throws Exception {
        String requesterToken = login("requester");
        String approverToken = login("approver");
        setBalance("MAT-003", "5.0000");
        long materialId = materialId("MAT-003");

        MvcResult created = createWriteOff(requesterToken, "exact-" + UUID.randomUUID(), materialId, "5.0")
                .andExpect(status().isCreated())
                .andReturn();
        long writeOffId = jsonLong(created, "$.id");

        approve(approverToken, writeOffId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        assertThat(balanceOf("MAT-003")).isEqualByComparingTo("0.0000");
    }

    @Test
    @DisplayName("После неудачного approve повторный (при появлении остатка) проходит")
    void retryApproveAfterBalanceReplenished() throws Exception {
        String requesterToken = login("requester");
        String approverToken = login("approver");
        setBalance("MAT-003", "1.0000");
        long materialId = materialId("MAT-003");

        MvcResult created = createWriteOff(requesterToken, "replenish-" + UUID.randomUUID(), materialId, "4.0")
                .andExpect(status().isCreated())
                .andReturn();
        long writeOffId = jsonLong(created, "$.id");

        approve(approverToken, writeOffId).andExpect(status().isConflict());

        setBalance("MAT-003", "10.0000");

        approve(approverToken, writeOffId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(balanceOf("MAT-003")).isEqualByComparingTo("6.0000");
    }
}
