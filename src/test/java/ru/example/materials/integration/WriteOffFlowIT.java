package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

@DisplayName("Полный жизненный цикл списания: NEW -> APPROVED -> DONE")
class WriteOffFlowIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("Создание, согласование и завершение списания с изменением остатка ровно один раз")
    void fullWriteOffFlow() throws Exception {
        String requesterToken = login("requester");
        String approverToken = login("approver");
        long materialId = materialId("MAT-001");
        assertThat(balanceOf("MAT-001")).isEqualByComparingTo("1000.0000");

        String createKey = "flow-create-" + UUID.randomUUID();
        MvcResult created = createWriteOff(requesterToken, createKey, materialId, "2.5000")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.requester").value("requester"))
                .andExpect(jsonPath("$.materialCode").value("MAT-001"))
                .andExpect(jsonPath("$.quantity").value(2.5))
                .andExpect(jsonPath("$.unitPrice").value(120.5))
                .andExpect(jsonPath("$.totalCost").value(301.25))
                .andExpect(jsonPath("$.approvedBy").doesNotExist())
                .andReturn();
        long writeOffId = jsonLong(created, "$.id");
        assertThat(body(created)).contains("\"quantity\":2.5000", "\"unitPrice\":120.5000",
                "\"totalCost\":301.2500");

        assertThat(balanceOf("MAT-001")).isEqualByComparingTo("1000.0000");

        MvcResult approved = approve(approverToken, writeOffId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedBy").value("approver"))
                .andReturn();
        assertThat(body(approved)).contains("\"totalCost\":301.2500");
        assertThat(balanceOf("MAT-001")).isEqualByComparingTo("997.5000");

        approveAndCompleteBalanceCheck(approverToken, writeOffId);

        complete(approverToken, writeOffId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"))
                .andExpect(jsonPath("$.from").value("DONE"))
                .andExpect(jsonPath("$.to").value("DONE"));

        approve(approverToken, writeOffId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"))
                .andExpect(jsonPath("$.from").value("DONE"))
                .andExpect(jsonPath("$.to").value("APPROVED"));

        assertThat(balanceOf("MAT-001")).isEqualByComparingTo("997.5000");

        mockMvc.perform(get("/api/v1/write-offs/{id}", writeOffId)
                        .header(HttpHeaders.AUTHORIZATION, requesterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.approvedBy").value("approver"));
    }

    private void approveAndCompleteBalanceCheck(String approverToken, long writeOffId) throws Exception {
        complete(approverToken, writeOffId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
        assertThat(balanceOf("MAT-001")).isEqualByComparingTo("997.5000");
    }

    @Test
    @DisplayName("totalCost считается с округлением HALF_UP до 4 знаков")
    void totalCostIsRoundedToFourDigits() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-002");

        MvcResult created = createWriteOff(requesterToken, "flow-round-" + UUID.randomUUID(), materialId, "0.3333")
                .andExpect(status().isCreated())
                .andReturn();

        assertThat(body(created)).contains("\"totalCost\":3.2997");
        BigDecimal totalCost = new BigDecimal(
                com.jayway.jsonpath.JsonPath
                        .<Object>read(body(created), "$.totalCost").toString());
        assertThat(totalCost).isEqualByComparingTo("3.2997");
    }

    @Test
    @DisplayName("Списание несуществующего материала -> 404")
    void createForUnknownMaterialReturnsNotFound() throws Exception {
        createWriteOff(login("requester"), "flow-404-" + UUID.randomUUID(), 999_999L, "1.0")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
}
