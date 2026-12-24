# 0005 Receiver idempotency by job UUID

**Status** Accepted and implemented for the local reference receiver.

## Context

A receiver can commit an effect before the sender receives a response. Under the [sender transaction design](0003-m2-execution-transaction-boundaries.md) and [retry policy](0002-m3-execution-timing-and-history.md), an exchange timeout can lead to another delivery of that job.

## Options

- Use the attempt ID as the key. Each retry has a different attempt ID, so the receiver would treat it as a new delivery.
- Check for a receipt before applying the effect. Concurrent requests can both observe the missing receipt unless the insert is protected by a database constraint.
- Use the job UUID and let a PostgreSQL unique key arbitrate the insert. Keep the receipt and the effect in the same transaction.

## Decision

Use the job UUID as the `Idempotency-Key` for every delivery attempt. In the reference receiver, `webhook_receipts.event_id` is the primary key. `WebhookReceiptService.receiveOnce` relies on `INSERT ... ON CONFLICT (event_id) DO NOTHING` and increments the counter only when the insert affects one row.

When requests race for the same key, PostgreSQL can hold the second insert until the first transaction finishes. If the first commits, the second insert affects zero rows. If the first rolls back, its receipt and any counter change roll back together, and the waiting request can insert and apply the effect.

## Consequences

The reference receiver guarantees at most one committed counter increment per job UUID in its PostgreSQL database while the receipt is retained. The guarantee covers the effect in that database transaction. A separate submission creates a new UUID and can apply its own effect. Worker crash recovery remains a separate decision.

See the [webhook contract](../API.md#webhook-delivery), [receiver flow](../ARCHITECTURE.md#reference-receiver), and [verification evidence](../../CURRENT.md#manual-verification).
