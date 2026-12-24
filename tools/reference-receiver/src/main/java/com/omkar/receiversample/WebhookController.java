package com.omkar.receiversample;

import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WebhookController {
    private static final Pattern UUID_PATTERN =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}",
                    Pattern.CASE_INSENSITIVE);

    private final WebhookReceiptService receiptService;

    public WebhookController(WebhookReceiptService receiptService) {
        this.receiptService = receiptService;
    }

    @PostMapping("/webhook")
    public ResponseEntity<?> receive(@RequestHeader(name = "Idempotency-Key", required = false) String key) {
        if (key == null || !UUID_PATTERN.matcher(key).matches()) {
            return ResponseEntity.badRequest().body(Map.of("status", 400, "message", "Invalid request"));
        }

        receiptService.receiveOnce(UUID.fromString(key));
        return ResponseEntity.noContent().build();
    }
}
