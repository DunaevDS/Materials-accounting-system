package ru.example.materials.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.outbox")
public record OutboxProperties(@DefaultValue("2000") @Positive long pollIntervalMs,
                               @DefaultValue("50") @Positive int batchSize) {}
