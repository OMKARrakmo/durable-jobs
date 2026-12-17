package com.omkar.durablejobs.worker;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "durable-jobs.retry")
public record RetryProperties(int maxAttempts, Duration initialDelay, Duration maxDelay) {

    public RetryProperties {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("Retry max attempts must be at least 1");
        }
        Objects.requireNonNull(initialDelay, "Retry initial delay is required");
        if (initialDelay.isZero() || initialDelay.isNegative()) {
            throw new IllegalArgumentException("Retry initial delay must be positive");
        }
        Objects.requireNonNull(maxDelay, "Retry max delay is required");
        if (maxDelay.compareTo(initialDelay) < 0) {
            throw new IllegalArgumentException("Retry max delay must be at least the initial delay");
        }
    }
}
