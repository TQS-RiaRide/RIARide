-- passes module: when the deposit refund was first asked of the provider (RIA-114). The provider
-- honours an idempotency key for about 24 hours, so retries stop 12 hours after this and the
-- refund is marked REFUND_FAILED for manual follow-up.
alter table pass add column deposit_refund_requested_at timestamp with time zone;
