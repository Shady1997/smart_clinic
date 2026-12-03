# ADR-022: Real-time delivery and paid urgent chat

## Real-time
- STOMP over WebSocket at `/ws` with Spring's in-memory broker and **per-user queues only** (`/user/queue/chat`, `/user/queue/notifications`).
- `RealtimeAuthInterceptor`: CONNECT requires a valid **access** token (challenge tokens are refused); SUBSCRIBE is allowed only to `/user/queue/**`; SEND is refused — all writes go through the REST API, where permissions, validation and auditing live.
- Pushed payloads are small change signals (ids, status, muted flag). Clients refetch through the API, so the socket can never leak data the API wouldn't return. Delivery is best-effort; the database is the source of truth, and clients refetch on reconnect plus slow polling as a fallback.
- Scaling out: replace the simple broker with a STOMP broker relay (e.g. RabbitMQ's STOMP plugin) so pushes reach users connected to any instance.

## Urgent chat
- A session has exactly two participants: the doctor (through the clinic workspace, and only while an active doctor member) and the patient (through their own account and an active clinic connection). Other doctors in the same clinic can't read it.
- Lifecycle: `PENDING_PAYMENT` → (verified payment) `ACTIVE` → `CLOSED` (doctor or patient) or `EXPIRED` (delayed job at `openedAt + maxDurationHours`). Unpaid requests are `CANCELLED` with the payment.
- **Refund policy:** if the doctor never replied, expiry or blocking refunds the patient automatically. Late payment for a chat that can no longer open (e.g. blocked meanwhile) is refunded.
- **Mute** only suppresses the doctor's bell notification and sound; messages are always stored, delivered and counted as unread (blueprint scenario 5).
- **Notifications** are sent only for the first unread message, not every message. The patient's email for a reply is generic ("the doctor replied — open Smart Clinic"); message content never leaves the system by email.
- **Blocks** are separate records (auditable, enforced without an open session). Blocked patients get the same generic "not available" message as when chat is off.
- **Attachments**: photos and PDFs up to 10 MB, type detected from bytes, scanned before storage, streamed only to the two participants with `nosniff` and `no-store`.
- The country's emergency number is shown on every chat screen and in the request dialog. Chat is explicitly not for emergencies.
