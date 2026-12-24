package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

@DisplayName("Конкурентные сценарии: идемпотентность и атомарность остатка")
class ConcurrencyIT extends AbstractIntegrationTest {

    private static final int PARALLELISM = 8;

    private ExecutorService pool;

    @AfterEach
    void shutdownPool() {
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    private ExecutorService pool() {
        pool = Executors.newFixedThreadPool(PARALLELISM);
        return pool;
    }

    @Test
    @DisplayName("8 параллельных POST с одним Idempotency-Key -> один 201 и семь 200, одна строка в БД")
    void parallelSameKeyProducesSingleWriteOff() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");
        String key = "conc-key-" + UUID.randomUUID();

        ExecutorService pool = pool();
        CountDownLatch ready = new CountDownLatch(PARALLELISM);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();

        for (int i = 0; i < PARALLELISM; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return createWriteOff(requesterToken, key, materialId, "1.0000").andReturn();
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        int created = 0;
        int replayed = 0;
        List<Integer> otherStatuses = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        List<String> bodies = new ArrayList<>();

        for (Future<MvcResult> future : futures) {
            MvcResult result = future.get(60, TimeUnit.SECONDS);
            int status = result.getResponse().getStatus();
            String responseBody = body(result);
            bodies.add(status + " " + responseBody.substring(0, Math.min(120, responseBody.length())));
            if (status == 201) {
                created++;
                ids.add(jsonLong(result, "$.id"));
            } else if (status == 200) {
                replayed++;
                assertThat(result.getResponse().getHeader("Idempotent-Replay")).isEqualTo("true");
                ids.add(jsonLong(result, "$.id"));
            } else {
                otherStatuses.add(status);
            }
        }

        assertThat(otherStatuses).as("неожиданные ответы: %s", bodies).isEmpty();
        assertThat(created).as("ровно один 201: %s", bodies).isEqualTo(1);
        assertThat(replayed).as("остальные 200: %s", bodies).isEqualTo(PARALLELISM - 1);
        assertThat(ids).as("все ответы про одно списание: %s", bodies).hasSize(1);

        assertThat(countWriteOffsByKey(key)).isEqualTo(1);
        long writeOffId = ids.iterator().next();
        assertThat(countOutboxEvents(writeOffId, "WRITE_OFF_CREATED")).isEqualTo(1);
        assertThat(balanceOf("MAT-001")).isEqualByComparingTo("1000.0000");
    }

    @Test
    @DisplayName("Два параллельных approve не могут увести остаток в минус: один 200 и один 409, остаток 40")
    void parallelApproveCannotOverdraw() throws Exception {
        String requesterToken = login("requester");
        String approverToken = login("approver");
        setBalance("MAT-002", "100.0000");
        long materialId = materialId("MAT-002");

        MvcResult first = createWriteOff(requesterToken, "conc-a-" + UUID.randomUUID(), materialId, "60.0")
                .andExpect(status().isCreated()).andReturn();
        MvcResult second = createWriteOff(requesterToken, "conc-b-" + UUID.randomUUID(), materialId, "60.0")
                .andExpect(status().isCreated()).andReturn();
        long firstId = jsonLong(first, "$.id");
        long secondId = jsonLong(second, "$.id");

        ExecutorService pool = pool();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        for (long id : List.of(firstId, secondId)) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return approve(approverToken, id).andReturn();
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        List<Integer> statuses = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        for (Future<MvcResult> future : futures) {
            MvcResult result = future.get(60, TimeUnit.SECONDS);
            statuses.add(result.getResponse().getStatus());
            String responseBody = body(result);
            bodies.add(result.getResponse().getStatus() + " "
                    + responseBody.substring(0, Math.min(160, responseBody.length())));
        }

        assertThat(statuses).as("ответы: %s", bodies).containsExactlyInAnyOrder(200, 409);
        assertThat(balanceOf("MAT-002")).as("остаток после конкурентных approve: %s", bodies)
                .isEqualByComparingTo("40.0000");

        Long approvedCount = jdbc.queryForObject(
                "SELECT count(*) FROM write_offs WHERE id IN (?, ?) AND status = 'APPROVED'",
                Long.class, firstId, secondId);
        assertThat(approvedCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Параллельные complete одного списания: ровно один 200 и один 409")
    void parallelCompleteProducesSingleSuccess() throws Exception {
        String requesterToken = login("requester");
        String approverToken = login("approver");
        long materialId = materialId("MAT-002");

        MvcResult created = createWriteOff(requesterToken, "conc-complete-" + UUID.randomUUID(), materialId, "3.0")
                .andExpect(status().isCreated()).andReturn();
        long writeOffId = jsonLong(created, "$.id");
        approve(approverToken, writeOffId).andExpect(status().isOk());

        ExecutorService pool = pool();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return complete(approverToken, writeOffId).andReturn();
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        List<Integer> statuses = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        for (Future<MvcResult> future : futures) {
            MvcResult result = future.get(60, TimeUnit.SECONDS);
            statuses.add(result.getResponse().getStatus());
            String responseBody = body(result);
            bodies.add(result.getResponse().getStatus() + " "
                    + responseBody.substring(0, Math.min(160, responseBody.length())));
        }

        assertThat(statuses).as("ответы: %s", bodies).containsExactlyInAnyOrder(200, 409);
        assertThat(balanceOf("MAT-002")).isEqualByComparingTo("497.0000");
    }
}
