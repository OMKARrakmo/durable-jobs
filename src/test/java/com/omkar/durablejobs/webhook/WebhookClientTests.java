package com.omkar.durablejobs.webhook;

import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;


import com.omkar.durablejobs.job.entity.JobAttemptOutcome;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.omkar.durablejobs.job.entity.JobAttemptOutcome.RETRYABLE_FAILURE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WebhookClientTests {

    @ParameterizedTest
    @CsvSource({
            "204, SUCCEEDED",
            "503, RETRYABLE_FAILURE",
            "400, PERMANENT_FAILURE"
    })
    void returnsOutcomeAndStatusForCompletedHttpResponse(int status, JobAttemptOutcome expected) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // The receiver runs on another thread, so these safely share what it received.
        AtomicReference<String> receivedPayload = new AtomicReference<>();
        AtomicReference<String> receivedMethod = new AtomicReference<>();
        AtomicReference<String> receivedContentType = new AtomicReference<>();
        server.createContext("/webhook", exchange -> {
            try (exchange) {
                receivedPayload.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                receivedMethod.set(exchange.getRequestMethod());
                receivedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                exchange.sendResponseHeaders(status, -1);
            }
        });
        server.start();
        try {
            URI receiver = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/webhook");
            WebhookProperties properties = new WebhookProperties(receiver,
                    Duration.ofSeconds(1), Duration.ofSeconds(5));
            WebhookClient realClient = new WebhookClient(properties);
            String payload = "{\"event\":\"café\"}";

            DeliveryResult result = realClient.deliver(payload);

            assertEquals(expected, result.outcome());
            assertEquals(Integer.valueOf(status), result.httpStatus());
            assertEquals(status == 204 ? null : "HTTP_STATUS", result.reasonCode());
            assertEquals(payload, receivedPayload.get());
            assertEquals("POST", receivedMethod.get());
            assertEquals("application/json", receivedContentType.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void returnsRetryableTimeoutWhenHeadersArriveButResponseBodyDoesNotFinish() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // Confirm headers arrived, then hold the body open until the test releases it.
        // This checks the full-response deadline without relying on Thread.sleep.
        CountDownLatch headersSent = new CountDownLatch(1);
        CountDownLatch releaseBody = new CountDownLatch(1);
        server.createContext("/webhook", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                exchange.sendResponseHeaders(200, 2);
                exchange.getResponseBody().write('a');
                exchange.getResponseBody().flush();
                headersSent.countDown();
                try {
                    releaseBody.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
                exchange.getResponseBody().write('b');
            }
        });
        server.start();
        try (HttpClient httpClient = HttpClient.newHttpClient()) {
            try {
                URI receiver = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/webhook");
                WebhookProperties properties = new WebhookProperties(receiver,
                        Duration.ofSeconds(1), Duration.ofSeconds(2));
                WebhookClient realClient = new WebhookClient(properties, httpClient);

                DeliveryResult result = realClient.deliver("{}");

                assertEquals(0L, headersSent.getCount());
                assertEquals(RETRYABLE_FAILURE, result.outcome());
                assertNull(result.httpStatus());
                assertEquals("EXCHANGE_TIMEOUT", result.reasonCode());
            } finally {
                releaseBody.countDown();
                server.stop(0);
            }
        }
    }

    @Test
    void returnsRetryableFailureWhenConnectionFails() {
        HttpClient httpClient = mock(HttpClient.class);
        CompletableFuture<HttpResponse<Void>> responseFuture =
                CompletableFuture.failedFuture(new ConnectException("Connection refused"));
        when(httpClient.<Void>sendAsync(any(HttpRequest.class), any())).thenReturn(responseFuture);
        WebhookProperties properties = new WebhookProperties(URI.create("http://127.0.0.1:8081/webhook"),
                Duration.ofSeconds(1), Duration.ofSeconds(2));
        WebhookClient client = new WebhookClient(properties, httpClient);

        DeliveryResult result = client.deliver("{}");

        assertEquals(RETRYABLE_FAILURE, result.outcome());
        assertNull(result.httpStatus());
        assertEquals("CONNECTION_FAILED", result.reasonCode());
    }
}
