package com.omkar.receiversample;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Slf4j
public class WebhookController {
    private static final Pattern UUID_PATTERN =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}",
                    Pattern.CASE_INSENSITIVE);

    private final WebhookReceiptService receiptService;
    private final Duration responseDelay;

    public WebhookController(WebhookReceiptService receiptService,
                             @Value("${reference-receiver.demo.response-delay}") Duration responseDelay) {
        this.receiptService = receiptService;
        this.responseDelay = responseDelay;
    }

    @PostMapping("/webhook")
    public ResponseEntity<?> receive(@RequestHeader(name = "Idempotency-Key", required = false) String key)
            throws InterruptedException {
        if (key == null || !UUID_PATTERN.matcher(key).matches()) {
            return ResponseEntity.badRequest().body(Map.of("status", 400, "message", "Invalid request"));
        }

        UUID eventId = UUID.fromString(key);
        boolean applied = receiptService.receiveOnce(eventId);
        log.info("Webhook eventId={} effect={}", eventId, applied ? "applied" : "already-present");
        if (applied && responseDelay.isPositive()) {
            Thread.sleep(responseDelay);
        }
        return ResponseEntity.noContent().build();
    }
}
