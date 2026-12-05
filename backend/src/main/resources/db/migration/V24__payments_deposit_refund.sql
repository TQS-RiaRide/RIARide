-- payments module: the deposit refunded at the end of a pass (RIA-114, BR5). A refund the provider
-- refused for good is kept as FAILED, without a provider reference, for manual follow-up.
alter table payment drop constraint ck_payment_kind;
alter table payment add constraint ck_payment_kind
    check (kind in ('PURCHASE', 'OVERTIME', 'DEPOSIT_REFUND'));
