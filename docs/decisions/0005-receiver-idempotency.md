# 0005 Receiver idempotency by job UUID

**Status** Accepted and implemented for the local reference receiver.

**Context** A receiver can commit an effect before the sender gets a response. Under [ADR 0003](0003-execution-transaction-boundaries.md) and [ADR 0002](0002-execution-timing-and-history.md), timeouts or crashes can cause repeat deliveries of the same job.

**Options** Use the attempt ID as the key (changes on every retry), check for a receipt before applying the effect (races under concurrency), or use the job UUID as a PostgreSQL primary key and write the receipt and effect in one transaction.

**Decision** Send the stable job UUID in `Idempotency-Key` on every attempt. In the reference receiver, `webhook_receipts.event_id` is the primary key. `WebhookReceiptService.receiveOnce` runs `INSERT ... ON CONFLICT (event_id) DO NOTHING` and increments `webhook_counter.effect_count` in the same transaction only when the insert affects one row. Concurrent duplicates block on PostgreSQL's transaction lock until the first finishes: commit yields zero inserted rows; rollback lets the waiter insert and apply the effect.

**Consequences** Guarantees at most one committed effect per job UUID in the reference receiver database while the receipt is retained. Separate submissions generate new UUIDs and can each apply an effect. Other receivers must handle repeat deliveries themselves.

**Verification** HTTP and PostgreSQL deduplication checks are recorded in [VERIFICATION.md](../VERIFICATION.md#receiver-idempotency). See also the [webhook contract](../API.md#webhook-delivery) and [receiver flow](../ARCHITECTURE.md#reference-receiver).
