# ADR-027: Subscriptions, limits and access on expiry

## Model
- **Plans** are platform configuration (`resources/billing/plans.json`): per-currency prices (minor units, VAT-exclusive) per cycle, limits (clinics, doctors, other staff, AI requests per month) and features (AI, urgent chat, follow-ups). Prices shown in the organization's currency when available, otherwise USD. The shipped prices and VAT rates are placeholders.
- **Subscription** — one per organization. Status: TRIALING → ACTIVE ⇄ PAST_DUE → EXPIRED. Every new organization gets a 14-day trial (organizations created earlier get one on first access).
- **Paid in advance per period, no stored cards.** Each period is paid through the normal checkout (Paymob/Stripe/sandbox) with the verified-webhook rules of ADR-021. Card tokenisation for automatic renewal can be added per provider later.

## Changes and money
- Same plan and cycle → renewal: the new period starts when the current one ends (early renewal stacks).
- More expensive (per month) or different currency → change now: a fresh period starts at payment and unused time on the current plan is credited (`price × remaining / total`, rounded down).
- Cheaper → scheduled for the next renewal; nothing charged now. A plan is refused if current usage exceeds its limits.
- VAT is added per country (rounded half-up) and shown on a numbered invoice (`INV-YYYY-NNNNNN`). Invoices are created OPEN at checkout, become PAID on verified payment, VOID if the payment fails or expires. Official e-invoicing (Egypt ETA, KSA ZATCA) is not integrated.

## Lifecycle
Reminder 7 days before the period ends → at period end, if not renewed: PAST_DUE with a 7-day grace period (everything still works) → EXPIRED. "Don't renew" expires at period end without grace. All steps are delayed jobs that check they still apply (a renewal moves the period end, so stale jobs do nothing).

## Enforcement
- **Limits**: clinic creation; invitations (active members + pending invitations, doctors and other staff counted separately); AI requests per calendar month (atomic counter, refused requests aren't counted). Follow-up questions fall back to the doctor when the AI quota is used up.
- **Features**: urgent chat (doctors can't enable it; patients see "not available"), follow-ups, AI.
- **On expiry, medical records are never locked away** (`SubscriptionGuard`): every read, search and export keeps working, and finishing/communicating stays allowed — finalizing visits and prescriptions, recording results, answering follow-up escalations and messages, replying in open paid chats, handling booked appointments, consents, organization security settings. Patient-portal, sign-in, notification, billing and payment endpoints are never blocked. Other writes (new patients, visits, uploads, AI, invitations, new clinics) return 402 until renewal, which restores everything immediately.
