package ru.example.materials.security;

import java.time.Instant;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import ru.example.materials.config.JwtProperties;
import ru.example.materials.web.dto.TokenResponse;

/**
 * Выпуск JWT.
 */
@Service
public class JwtTokenService {
    private final JwtEncoder encoder;
    private final JwtProperties properties;

    public JwtTokenService(JwtEncoder encoder, JwtProperties properties) {
        this.encoder = encoder;
        this.properties = properties;
    }

    public TokenResponse issue(Authentication authentication) {
        Instant now = Instant.now();
        // В токен пишем роли без префикса ROLE_ (например, ADMIN).
        // При проверке токена префикс возвращает jwtAuthenticationConverter.
        var roles = authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_")).map(authority -> authority.substring(5)).toList();
        var claims = JwtClaimsSet.builder().issuer(properties.issuer()).subject(authentication.getName())
                .issuedAt(now).expiresAt(now.plus(properties.ttl())).claim("roles", roles).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new TokenResponse(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(),
                "Bearer", properties.ttl().toSeconds());
    }
}
