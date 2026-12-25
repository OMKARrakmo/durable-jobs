package com.omkar.durablejobs.worker;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "durable-jobs.worker")
public record WorkerLeaseProperties(Duration leaseDuration) {
    public WorkerLeaseProperties {
        Objects.requireNonNull(leaseDuration, "Worker lease duration is required");
        if (leaseDuration.isZero() || leaseDuration.isNegative()) {
            throw new IllegalArgumentException("Worker lease duration must be positive");
        }
    }
}
