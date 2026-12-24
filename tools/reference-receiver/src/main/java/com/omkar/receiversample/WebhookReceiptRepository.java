package com.omkar.receiversample;

import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface WebhookReceiptRepository extends Repository<WebhookReceipt, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO webhook_receipts (event_id)
            VALUES (:eventId)
            ON CONFLICT (event_id) DO NOTHING
            """, nativeQuery = true)
    int insertReceipt(@Param("eventId") UUID eventId);

    @Modifying
    @Query(value = """
            UPDATE webhook_counter
            SET effect_count = effect_count + 1
            WHERE id = 1
            """, nativeQuery = true)
    int incrementCounter();
}
