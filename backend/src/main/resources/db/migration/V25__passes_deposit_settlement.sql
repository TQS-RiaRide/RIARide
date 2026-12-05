-- passes module: the deposit settled at the end of a pass (RIA-114, BR5). REFUNDED gives back the
-- deposit less any overtime left unpaid, WITHHELD keeps all of it, and REFUND_FAILED marks a refund
-- the provider refused for good. deposit_refunded_cents is the amount given back, set once settled.
alter table pass drop constraint ck_pass_deposit_status;
alter table pass add constraint ck_pass_deposit_status
    check (deposit_status in ('HELD', 'REFUNDED', 'WITHHELD', 'REFUND_FAILED'));

alter table pass add column deposit_refunded_cents integer;
alter table pass add constraint ck_pass_deposit_refunded
    check (deposit_refunded_cents is null or deposit_refunded_cents between 0 and deposit_cents);

-- The closed passes whose deposit is still held, which DepositRefundJob reads every minute.
create index ix_pass_deposit_held on pass (status) where deposit_status = 'HELD';
