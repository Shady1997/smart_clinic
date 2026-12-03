# ADR-021: Payment providers, webhooks and prepaid bookings

## Providers
- `PaymentGateway` adapters: **Paymob** (Egypt, Intention API + Unified Checkout), **Stripe** (Checkout Sessions via REST, no SDK), **Sandbox** (development/demo; its checkout page is part of the web app). Card details are only ever entered on the provider's page; we store no card data.
- The provider is chosen per clinic country and currency (`CountryProfile.paymentProviders`, e.g. EG → Paymob then Stripe) from the adapters that are enabled. Sandbox is the fallback only when enabled (dev).
- **Fawry** (cash payment by reference code at outlets) is the next adapter for Egypt; the interface already supports it.

## Trust rules
1. A payment becomes `PAID` only from a **verified** provider event or a server-side status query — never from the browser returning to our site.
2. Signatures: Stripe `Stripe-Signature` (HMAC-SHA256 of `t.payload`, 5-minute tolerance, constant-time compare); Paymob HMAC-SHA512 over the documented transaction fields in fixed order; Sandbox HMAC-SHA256 of the body.
3. **Replay/duplicate protection:** each event is stored once under `provider|eventId` (unique); repeats return 200 and change nothing.
4. Event amount and currency must equal what we requested (Stripe's 3-decimal rounding is the only tolerated difference); mismatches are audited and ignored.
5. All state changes are conditional atomic updates (forward-only), so concurrent webhooks can't double-apply.
6. Payment creation accepts an `Idempotency-Key`; the same key from the same payer returns the same payment. Stripe calls also send provider idempotency keys.

## Amounts
Integer minor units with the currency's precision (EGP 2; KWD, BHD, JOD, OMR 3). Formatting is done in the UI with `Intl.NumberFormat`.

## Prepaid online bookings
- Doctor schedule: `consultationFeeMinor`, `requirePrepayment`, `refundCutoffHours`.
- Portal booking with prepayment creates the appointment as `PENDING_PAYMENT` (the slot key is taken, so nobody else can book it) and a checkout; a delayed job expires the payment after 15 minutes (after one last status check with the provider) and releases the slot.
- Paid → `BOOKED` + confirmation notification. Paid after expiry → the slot is retaken if still free, otherwise refunded automatically.
- Cancellation: by the clinic → full refund; by the patient at least `refundCutoffHours` ahead → full refund; later → no automatic refund (staff can refund manually). Failed automatic refunds are audited for follow-up.

## Before go-live with real providers
- Run complete sandbox flows with Paymob and Stripe test accounts, including refunds and webhook retries. Confirm Paymob's current field names, HMAC field order and the `special_reference` → `merchant_order_id` mapping against their documentation; providers revise these occasionally.
- Webhook URLs must be public HTTPS: `/api/v1/payments/webhooks/{paymob|stripe}`. Local development can use the Stripe CLI (`stripe listen --forward-to`) or rely on the return-page reconciliation.
- Merchant eligibility, settlement, VAT invoices and receipts are per country and need finance/legal sign-off.
