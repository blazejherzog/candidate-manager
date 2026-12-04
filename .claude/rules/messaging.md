---
paths:
  - "cm-shared/src/main/java/com/candidate_manager/shared/**"
  - "**/*Listener.java"
  - "**/*Event.java"
  - "**/src/main/resources/application*.yaml"
  - "cm-app/src/test/java/com/candidate_manager/messaging/**"
---

# Messaging

- Publishing: `EventPublisher.publish()` only inserts into `outbox_event` and requires an active
  transaction (`Propagation.MANDATORY`). `OutboxRelay` sends pending rows to RabbitMQ in batches
  (`FOR UPDATE SKIP LOCKED`), waits for a publisher confirm per message and marks the row as published.
  Delivery is at-least-once.
- Order: rows are sent by `sequence_number` (insertion order), which is stable within one transaction.
  Across concurrent transactions it is not commit order, so consumers must not rely on global ordering.
- Consuming: every consumer has its own queue bound to the producer's exchange and its own
  `@RabbitListener`, which wraps the effect in `IdempotentConsumer.runOnce(eventId, consumer, effect)`.
  It inserts `(event_id, consumer)` into `processed_event` (`ON CONFLICT DO NOTHING`) and runs the effect
  in the same transaction only if the row was inserted. The consumer name is the queue name.
- Naming: one topic exchange per producing module (`cm.<module>`, e.g. `cm.auth`), routing key
  `<module>.<event>` (e.g. `auth.candidate-registered`), one queue per consumer
  `<consumer-module>.<event>` (e.g. `cm-candidate.candidate-registered`), configured in `rabbitmq.queues`.
- Events exchanged between modules (contracts) live in `cm-shared` (`com.candidate_manager.shared.event`),
  because domain modules must not depend on each other. Their `toString()` must not expose personal data.
- Event contract: `DomainEvent` carries `eventId` and `occurredAt`; exchange and routing key are not part
  of the payload. Changes must be backward compatible (only add fields; consumers ignore unknown ones).
  A breaking change means a new event type.
- Queues, exchanges and bindings are a `Declarables` bean declared on the first broker connection, so the
  application starts without RabbitMQ and listeners connect once the broker is available.
- An exchange is declared only together with a queue bound to it. An event without any consumer would go to a missing
  exchange and block the whole outbox, so add a new producing exchange together with its first consumer.
- Every configured queue gets a dead-letter queue `<queue>.dlq` (via exchange `cm.dlx`); messages
  matching no binding go to `cm.unroutable.queue` (alternate exchange `cm.unroutable`).
- RabbitMQ cannot change arguments of an existing queue/exchange (`PRECONDITION_FAILED`). After changing
  them, delete the queue/exchange in the local broker once (management UI: http://localhost:15672).
  Queues removed from the configuration (e.g. `candidate.created.queue`, `candidate.exchange`) are not
  deleted automatically either; remove them there.
- Monitoring: `MessagingMonitor` runs every minute (`messaging.monitor.*`, disabled in tests, which call `check()`).
  It reads the message count of every `<queue>.dlq` and of `cm.unroutable.queue` with a passive queue declaration
  (`BrokerQueueInspector`), and the age of the oldest unpublished `outbox_event` row. A missing queue, a broker outage
  or a database failure is logged at WARN and never stops the check; `spring.rabbitmq.connection-timeout` (5 s)
  keeps a hanging broker from blocking the shared scheduler thread for long. Micrometer gauges:
  `messaging.dead.letter.messages` (tag `queue`), `messaging.unroutable.messages` and
  `messaging.outbox.oldest.pending.age` (seconds); an unreadable value is `NaN`. Actuator still exposes only health,
  so the gauges are there for a metrics exporter added later.
- Alerts: a non-empty dead-letter or unroutable queue, or a pending outbox row older than
  `messaging.alerts.outbox-age-threshold` (5 min), raises an `OperationsAlert` keyed by the queue name or `outbox`.
  `OperationsAlertThrottle` claims the key with one atomic upsert into `operations_alert`
  (`ON CONFLICT (alert_key) DO UPDATE ... WHERE last_raised_at <= now - repeat-interval`), so each key fires at most
  once per `messaging.alerts.repeat-interval` (1 h) even with several instances, as long as their clocks are in sync
  (NTP), because each instance compares its own clock with the stored `last_raised_at`; only the instance whose statement
  affected a row logs at ERROR and sends the e-mail. The e-mail (Polish, plain text) goes to
  `messaging.alerts.recipient` (`OPERATIONS_ALERT_EMAIL`, optional: without it only the log is written) through the
  same `JavaMailSender` and sender (`email-notifications.from`) as notifications, outside any transaction and not
  through the notification delivery queue. A failed send is logged and not retried; the next one comes after the
  repeat interval if the problem persists.
- Redelivery: `POST /api/admin/dead-letters/{queue}/redelivery` (`ADMIN`) moves up to `messaging.redelivery.batch-size`
  (100) messages from `<queue>.dlq` to `<queue>`: `basicGet` without auto-ack, republish with the original properties
  and body to the default exchange with the original queue name as routing key, wait for the publisher confirm, then
  ack. The publish is `mandatory` with a `ReturnListener`: a message returned as unroutable (the target queue was
  deleted meanwhile), a nack or a failed or timed-out confirm returns the message to the dead-letter queue (nack with
  requeue, or the broker requeues it when the channel closes) and stops the batch. The answer then carries
  `stoppedByBrokerFailure: true`, or is 503 when nothing was moved. Unknown names answer 404 with a fixed detail
  (never echoing the path); a dead-letter or original queue missing in the broker answers 404 with its own detail; a
  broker outage answers 503. A crash between the confirm and the ack, and a confirm that timed out although the broker
  did route the message, leave the message in both queues, so it is processed twice; this is accepted because every
  consumer is idempotent (`IdempotentConsumer`). The original `x-death` headers are
  kept, so a message failing again shows its full history. Redelivering before fixing the cause only sends the
  messages back to the dead-letter queue after the listener retries.
- Unroutable messages are only listed (`GET /api/admin/dead-letters`, `redeliverable: false`) and alerted on: they have
  no original queue. Fix the bindings (`rabbitmq.queues`) and inspect or move them in the RabbitMQ management UI.
- Retention: `MessagingRetention` deletes published `outbox_event` rows after 7 days and `processed_event`
  rows after 30 days (`messaging.retention.*`). The `processed_event` TTL must stay far longer than any
  possible redelivery, otherwise a late duplicate is processed again.
