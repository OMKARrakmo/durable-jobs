package com.omkar.receiversample;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "webhook_receipts")
public class WebhookReceipt {
    @Id
    @Column(name = "event_id")
    private UUID eventId;

    protected WebhookReceipt() {
    }
}
