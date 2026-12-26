package com.omkar.durablejobs.worker;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "durable-jobs.recovery")
public record RecoveryProperties(Duration sweepInterval, int batchSize) {
    public RecoveryProperties {
        Objects.requireNonNull(sweepInterval, "Recovery sweep interval is required");
        if (sweepInterval.isZero() || sweepInterval.isNegative()) {
            throw new IllegalArgumentException("Recovery sweep interval must be positive");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("Recovery batch size must be positive");
        }
    }
}

