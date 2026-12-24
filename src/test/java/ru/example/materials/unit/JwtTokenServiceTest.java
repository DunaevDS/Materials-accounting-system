package ru.example.materials.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import ru.example.materials.config.JwtProperties;
import ru.example.materials.security.JwtTokenService;
import ru.example.materials.web.dto.TokenResponse;

@DisplayName("JwtTokenService: выпуск и проверка JWT")
class JwtTokenServiceTest {

    private static final String ISSUER = "materials-accounting-system-test";
    private static final Duration TTL = Duration.ofMinutes(15);

    private static final byte[] KEY_BYTES = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII);
    private static final SecretKey KEY = new SecretKeySpec(KEY_BYTES, "HmacSHA256");

    private JwtTokenService service;
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties(
                Base64.getEncoder().encodeToString(KEY_BYTES), ISSUER, TTL);
        JwtEncoder encoder = NimbusJwtEncoder.withSecretKey(KEY).build();
        service = new JwtTokenService(encoder, properties);

        var nimbus = NimbusJwtDecoder.withSecretKey(KEY).macAlgorithm(MacAlgorithm.HS256).build();
        nimbus.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        decoder = nimbus;
    }

    private static Authentication authentication(String username, String... roles) {
        List<SimpleGrantedAuthority> authorities = java.util.Arrays.stream(roles)
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        authorities.add(new SimpleGrantedAuthority("SCOPE_read"));
        return UsernamePasswordAuthenticationToken.authenticated(username, null, authorities);
    }

    @Test
    @DisplayName("Выпущенный токен декодируется, содержит subject, issuer, роли и TTL")
    void issuedTokenIsDecodable() {
        TokenResponse response = service.issue(authentication("requester", "REQUESTER", "APPROVER"));

        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(TTL.toSeconds());

        Jwt jwt = decoder.decode(response.accessToken());

        assertThat(jwt.getSubject()).isEqualTo("requester");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo(ISSUER);
        assertThat(jwt.getIssuedAt()).isNotNull();
        assertThat(jwt.getExpiresAt()).isEqualTo(jwt.getIssuedAt().plus(TTL));
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(TTL);
        assertThat(jwt.getClaimAsStringList("roles")).containsExactlyInAnyOrder("REQUESTER", "APPROVER");
    }

    @Test
    @DisplayName("В claim roles попадают только ROLE_* authorities без префикса ROLE_")
    void onlyRoleAuthoritiesAreMapped() {
        TokenResponse response = service.issue(authentication("approver", "APPROVER"));

        Jwt jwt = decoder.decode(response.accessToken());

        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("APPROVER");
        assertThat(jwt.getClaimAsStringList("roles")).doesNotContain("SCOPE_read");
    }

    @Test
    @DisplayName("Токен, подписанный другим ключом, не декодируется")
    void tokenSignedWithOtherKeyIsRejected() {
        SecretKey otherKey = new SecretKeySpec(
                "fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.US_ASCII), "HmacSHA256");
        JwtEncoder otherEncoder = NimbusJwtEncoder.withSecretKey(otherKey).build();
        JwtTokenService foreignService = new JwtTokenService(otherEncoder,
                new JwtProperties(Base64.getEncoder().encodeToString(otherKey.getEncoded()), ISSUER, TTL));

        String foreignToken = foreignService.issue(authentication("requester", "REQUESTER")).accessToken();

        assertThatThrownBy(() -> decoder.decode(foreignToken)).isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("Токен с чужим issuer не проходит валидацию")
    void tokenWithForeignIssuerIsRejected() {
        JwtProperties otherIssuerProperties = new JwtProperties(
                Base64.getEncoder().encodeToString(KEY_BYTES), "other-issuer", TTL);
        JwtTokenService otherIssuerService = new JwtTokenService(
                NimbusJwtEncoder.withSecretKey(KEY).build(), otherIssuerProperties);

        String token = otherIssuerService.issue(authentication("requester", "REQUESTER")).accessToken();

        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
    }
}
