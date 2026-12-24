package ru.example.materials.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MvcResult;
import ru.example.materials.config.JwtProperties;

@DisplayName("Auth: логин, аутентификация и авторизация")
class AuthIT extends AbstractIntegrationTest {

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private JwtProperties jwtProperties;

    private String sign(JwtClaimsSet claims) {
        return jwtEncoder
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    @Test
    @DisplayName("Успешный логин возвращает accessToken и tokenType Bearer")
    void successfulLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"requester\",\"password\":\"password\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn();

        String token = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8),
                "$.accessToken");
        assertThat(token).isNotBlank();
        assertThat(token.split("\\.")).hasSize(3);
    }

    @Test
    @DisplayName("Неверный пароль -> 401 с WWW-Authenticate")
    void wrongPasswordReturnsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"requester\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("Неизвестный пользователь -> 401")
    void unknownUserReturnsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/v1/materials без токена -> 401 problem+json")
    void materialsWithoutTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/materials"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @Test
    @DisplayName("Requester не может создавать материалы -> 403")
    void requesterCannotCreateMaterial() throws Exception {
        String requesterToken = login("requester");

        mockMvc.perform(post("/api/v1/materials")
                        .header(HttpHeaders.AUTHORIZATION, requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"MAT-900\",\"name\":\"New material\",\"unit\":\"kg\","
                                + "\"balance\":10,\"unitPrice\":5}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("Requester не может согласовывать списание -> 403")
    void requesterCannotApprove() throws Exception {
        String requesterToken = login("requester");
        long materialId = materialId("MAT-001");
        MvcResult created = createWriteOff(requesterToken, "auth-it-" + java.util.UUID.randomUUID(),
                materialId, "1.0").andExpect(status().isCreated()).andReturn();
        long writeOffId = jsonLong(created, "$.id");

        approve(requesterToken, writeOffId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("Подписанный токен БЕЗ claim exp -> 401")
    void tokenWithoutExpirationIsRejected() throws Exception {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.issuer())
                .subject("requester")
                .issuedAt(now)
                .claim("roles", List.of("REQUESTER"))
                .build();

        mockMvc.perform(get("/api/v1/materials")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sign(claims)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @Test
    @DisplayName("Токен БЕЗ exp не даёт доступа и к write-offs")
    void tokenWithoutExpirationIsRejectedForWriteOffs() throws Exception {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.issuer())
                .subject("approver")
                .issuedAt(now)
                .claim("roles", List.of("APPROVER"))
                .build();

        mockMvc.perform(get("/api/v1/write-offs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sign(claims)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Токен с неверным issuer -> 401")
    void tokenWithForeignIssuerIsRejected() throws Exception {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("evil-issuer")
                .subject("requester")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim("roles", List.of("REQUESTER"))
                .build();

        mockMvc.perform(get("/api/v1/materials")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sign(claims)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Контроль: тот же набор claims, но с exp, принимается (200)")
    void tokenWithCorrectClaimsAndExpirationIsAccepted() throws Exception {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.issuer())
                .subject("requester")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim("roles", List.of("REQUESTER"))
                .build();

        mockMvc.perform(get("/api/v1/materials")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sign(claims)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    @DisplayName("Admin видит материалы, список доступен аутентифицированному пользователю")
    void authenticatedUserCanReadMaterials() throws Exception {        mockMvc.perform(get("/api/v1/materials")
                        .header(HttpHeaders.AUTHORIZATION, login("approver")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].code").value(org.hamcrest.Matchers.containsInAnyOrder(
                        "MAT-001", "MAT-002", "MAT-003")));
    }
}
