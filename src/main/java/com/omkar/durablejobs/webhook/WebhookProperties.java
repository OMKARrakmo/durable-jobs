package com.omkar.durablejobs.webhook;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "durable-jobs.webhook")
public record WebhookProperties(URI receiverUrl, Duration connectTimeout, Duration exchangeTimeout) {

    public WebhookProperties {
        Objects.requireNonNull(receiverUrl, "Webhook receiver URL is required");
        if (!"http".equalsIgnoreCase(receiverUrl.getScheme())
                && !"https".equalsIgnoreCase(receiverUrl.getScheme())) {
            throw new IllegalArgumentException("Webhook receiver URL must use HTTP or HTTPS");
        }
        if (receiverUrl.getHost() == null) {
            throw new IllegalArgumentException("Webhook receiver URL must include a host");
        }
        requirePositive(connectTimeout, "Webhook connect timeout");
        requirePositive(exchangeTimeout, "Webhook exchange timeout");
    }

    private static void requirePositive(Duration timeout, String name) {
        Objects.requireNonNull(timeout, name + " is required");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
