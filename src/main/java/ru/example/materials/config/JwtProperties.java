package ru.example.materials.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.security.jwt")
public record JwtProperties(String secret, String issuer, Duration ttl) {
    public JwtProperties {
        if (secret == null || secret.isBlank() || issuer == null || issuer.isBlank() || ttl == null
                || ttl.toSeconds() <= 0) {
            throw new IllegalArgumentException("Нужны secret, issuer и TTL не менее одной секунды");
        }
    }

    @Override public String toString() { return "JwtProperties[issuer=" + issuer + ", ttl=" + ttl + "]"; }
}
