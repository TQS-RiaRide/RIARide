-- The pass type and amounts quoted the first time a purchase key was used (review of #128), so a
-- retry with the same key charges the same amount after a price change. A row outlives the
-- pending pass it was quoted for: a payment whose outcome is unknown releases that pass, and the
-- retry builds it again from the quote. Its id is the pass id the key gives.
create table pass_purchase_quote (
    id            uuid primary key,
    pass_type     varchar(16) not null,
    price_cents   integer     not null,
    deposit_cents integer     not null,
    quoted_at     timestamptz not null,
    constraint ck_pass_purchase_quote_type check (pass_type in ('ONE_DAY', 'THREE_DAY', 'STAY')),
    constraint ck_pass_purchase_quote_amounts check (price_cents > 0 and deposit_cents > 0)
);
