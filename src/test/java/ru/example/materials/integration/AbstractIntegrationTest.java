package ru.example.materials.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Базовый класс интеграционных тестов: PostgreSQL 16 в Testcontainers,
 * Spring-контекст, реальные коммиты.
 * H2 не используется: нужны реальные блокировки, SKIP LOCKED и ограничения PostgreSQL.
 * Без @Transactional на тестах: гонки и видимость данных из других соединений иначе не проверить.
 */
@SpringBootTest(properties = {
        // Фоновую публикацию outbox отключаем на время тестов:
        // тесты сами вызывают её в нужный момент, чтобы проверять результат по шагам.
        "app.outbox.poll-interval-ms=3600000",
        "spring.flyway.locations=classpath:db/migration,classpath:db/demo",
        "app.security.jwt.secret=dGVzdC1qd3Qtc2VjcmV0LWZvci1pbnRlZ3JhdGlvbi10ZXN0cy0xMjM0NTY3OA=="
})
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

    // Один контейнер PostgreSQL и один Spring-контекст на все интеграционные тесты:
    // так тесты идут быстрее и работают с настоящей БД, а не с имитацией.
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = startPostgres();

    private static PostgreSQLContainer startPostgres() {
        var container = new PostgreSQLContainer(
                DockerImageName.parse("postgres:16-alpine").asCompatibleSubstituteFor("postgres"));
        container.start();
        return container;
    }

    protected static final String SEED_PASSWORD = "password";
    protected static final String SEED_PASSWORD_HASH =
            "{bcrypt}$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    /**
     * Очищает бизнес-данные и пересоздаёт фиксированные материалы.
     */
    @BeforeEach
    void resetDatabase() {
        // Тесты фиксируют изменения в БД (без отката транзакции),
        // поэтому перед каждым тестом чистим таблицы вручную.
        jdbc.execute("DELETE FROM outbox_events");
        jdbc.execute("DELETE FROM write_offs");
        jdbc.execute("DELETE FROM materials");
        jdbc.execute("DELETE FROM app_users WHERE username NOT IN ('admin', 'approver', 'requester')");

        insertMaterial("MAT-001", "Steel sheet", "kg", "1000.0000", "120.5000");
        insertMaterial("MAT-002", "Paint RAL500", "l", "500.0000", "9.9000");
        insertMaterial("MAT-003", "Cable 3x2.5", "m", "250.0000", "85.0000");
    }

    protected long insertMaterial(String code, String name, String unit, String balance, String unitPrice) {
        Long id = jdbc.queryForObject("""
                INSERT INTO materials (code, name, unit, balance, unit_price)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Long.class, code, name, unit, new BigDecimal(balance), new BigDecimal(unitPrice));
        return requireId(id, "material " + code);
    }

    protected long materialId(String code) {
        Long id = jdbc.queryForObject("SELECT id FROM materials WHERE code = ?", Long.class, code);
        return requireId(id, "material " + code);
    }

    protected BigDecimal balanceOf(String code) {
        return jdbc.queryForObject("SELECT balance FROM materials WHERE code = ?", BigDecimal.class, code);
    }

    protected void setBalance(String code, String balance) {
        jdbc.update("UPDATE materials SET balance = ? WHERE code = ?", new BigDecimal(balance), code);
    }

    protected long countWriteOffsByKey(String idempotencyKey) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM write_offs WHERE idempotency_key = ?",
                Long.class, idempotencyKey);
        return count == null ? -1 : count;
    }

    protected long countOutboxEvents(long aggregateId, String eventType) {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = ?",
                Long.class, aggregateId, eventType);
        return count == null ? -1 : count;
    }

    /** Логин через реальный REST-эндпоинт, возвращает значение заголовка Authorization. */
    protected String login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, SEED_PASSWORD)))
                .andReturn();
        if (result.getResponse().getStatus() != 200) {
            throw new IllegalStateException("login failed for " + username + ": "
                    + result.getResponse().getStatus() + " " + body(result));
        }
        return "Bearer " + JsonPath.<String>read(body(result), "$.accessToken");
    }

    protected ResultActions createWriteOff(String authorization, String idempotencyKey, long materialId,
                                           String quantity) throws Exception {
        return mockMvc.perform(post("/api/v1/write-offs")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(writeOffBody(materialId, quantity)));
    }

    protected ResultActions approve(String authorization, long writeOffId) throws Exception {
        return mockMvc.perform(post("/api/v1/write-offs/{id}/approve", writeOffId)
                .header(HttpHeaders.AUTHORIZATION, authorization));
    }

    protected ResultActions complete(String authorization, long writeOffId) throws Exception {
        return mockMvc.perform(post("/api/v1/write-offs/{id}/complete", writeOffId)
                .header(HttpHeaders.AUTHORIZATION, authorization));
    }

    protected static String writeOffBody(long materialId, String quantity) {
        return "{\"materialId\":" + materialId + ",\"quantity\":" + quantity + "}";
    }

    protected static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    protected static long jsonLong(MvcResult result, String path) throws Exception {
        Number value = JsonPath.read(body(result), path);
        return value.longValue();
    }

    protected static String jsonString(MvcResult result, String path) throws Exception {
        return JsonPath.read(body(result), path);
    }

    private static long requireId(Long id, String what) {
        if (id == null) {
            throw new IllegalStateException("не удалось получить id для " + what);
        }
        return id;
    }
}
