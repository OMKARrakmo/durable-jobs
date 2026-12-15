package com.omkar.durablejobs.webhook;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.stereotype.Component;

@Component
public class WebhookClient {
    private final WebhookProperties properties;
    private final HttpClient httpClient;

    public WebhookClient(WebhookProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public boolean deliver(String storedJson) {
        HttpRequest request = HttpRequest.newBuilder(properties.receiverUrl())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(storedJson, StandardCharsets.UTF_8))
                .build();

        var responseFuture = httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        try {
            // Bound the whole response, including a body that stalls after headers arrive.
            HttpResponse<Void> response = responseFuture.get(
                    properties.readTimeout().toNanos(), TimeUnit.NANOSECONDS);
            return response.statusCode() >= 200 && response.statusCode() < 300;
        } catch (TimeoutException | ExecutionException exception) {
            responseFuture.cancel(true);
            return false;
        } catch (InterruptedException exception) {
            responseFuture.cancel(true);
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
