package com.omkar.durablejobs.webhook;

import java.net.ConnectException;
import java.net.ProtocolException;
import java.net.SocketException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateException;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.SSLException;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import static com.omkar.durablejobs.common.enums.JobAttemptOutcome.PERMANENT_FAILURE;
import static com.omkar.durablejobs.common.enums.JobAttemptOutcome.RETRYABLE_FAILURE;
import static com.omkar.durablejobs.common.enums.JobAttemptOutcome.SUCCEEDED;

@Component
public class WebhookClient {
    private final WebhookProperties properties;
    private final HttpClient httpClient;

    @Autowired
    public WebhookClient(WebhookProperties properties) {
        this(properties, HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build());
    }


    // Package-private constructor for testing.
    WebhookClient(WebhookProperties properties, HttpClient httpClient) {
        this.properties = properties;
        this.httpClient = httpClient;
    }

    public DeliveryResult deliver(UUID jobId, String storedJson) {
        HttpRequest request = HttpRequest.newBuilder(properties.receiverUrl())
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", jobId.toString())
                .POST(HttpRequest.BodyPublishers.ofString(storedJson, StandardCharsets.UTF_8))
                .build();

        var responseFuture = httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        try {
            // Bound the whole response, including a body that stalls after headers arrive.
            HttpResponse<Void> response = responseFuture.get(
                    properties.exchangeTimeout().toNanos(), TimeUnit.NANOSECONDS);
            return classifyResponse(response.statusCode());
        } catch (TimeoutException exception) {
            responseFuture.cancel(true);
            return transportFailure(RETRYABLE_FAILURE, "EXCHANGE_TIMEOUT");
        } catch (ExecutionException exception) {
            responseFuture.cancel(true);
            return classifyFailure(exception.getCause());
        } catch (InterruptedException exception) {
            responseFuture.cancel(true);
            Thread.currentThread().interrupt();
            return transportFailure(PERMANENT_FAILURE, "INTERRUPTED");
        }
    }

    private DeliveryResult classifyResponse(int status) {
        if (status >= 200 && status < 300) {
            return new DeliveryResult(SUCCEEDED, status, null);
        }
        JobAttemptOutcome outcome = switch (status) {
            case 408, 429, 500, 502, 503, 504 -> RETRYABLE_FAILURE;
            default -> PERMANENT_FAILURE;
        };
        return new DeliveryResult(outcome, status, "HTTP_STATUS");
    }

    private DeliveryResult classifyFailure(Throwable failure) {
        while (failure instanceof CompletionException || failure instanceof ExecutionException) {
            failure = failure.getCause();
        }
        // Programming errors are not receiver outcomes, even when a future wraps them.
        if (failure instanceof RuntimeException exception) {
            throw exception;
        }
        if (failure instanceof Error error) {
            throw error;
        }

        String retryReason = null;
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SSLException || cause instanceof CertificateException) {
                return transportFailure(PERMANENT_FAILURE, "TLS_ERROR");
            }
            if (cause instanceof ProtocolException) {
                return transportFailure(PERMANENT_FAILURE, "PROTOCOL_ERROR");
            }

            // Keep checking for TLS/protocol errors even after finding a retryable cause.
            if (retryReason != null) {
                continue;
            }
            retryReason = switch (cause) {
                case HttpConnectTimeoutException httpConnectTimeoutException -> "CONNECT_TIMEOUT";
                case HttpTimeoutException httpTimeoutException -> "EXCHANGE_TIMEOUT";
                case ConnectException connectException -> "CONNECTION_FAILED";
                // The JDK has no public exception subtype specifically for connection resets.
                case SocketException socketException when (
                        "Connection reset".equalsIgnoreCase(socketException.getMessage())
                        || "Connection reset by peer".equalsIgnoreCase(socketException.getMessage())) ->
                        "CONNECTION_RESET";
                default -> null;
            };
        }
        if (retryReason != null) {
            return transportFailure(RETRYABLE_FAILURE, retryReason);
        }
        return transportFailure(PERMANENT_FAILURE, "DELIVERY_FAILED");
    }

    private DeliveryResult transportFailure(JobAttemptOutcome outcome, String reasonCode) {
        return new DeliveryResult(outcome, null, reasonCode);
    }
}
