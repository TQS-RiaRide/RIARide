-- trips module: the overtime due, fixed when the trip ends (RIA-114), so a later change to the
-- overtime settings changes neither its charge nor the deposit refund. Null for a trip not ended,
-- or ended before this column: its overtime is computed as before.
alter table trip add column overtime_cents bigint;
alter table trip add constraint ck_trip_overtime_cents
    check (overtime_cents is null or (status = 'ENDED' and overtime_cents >= 0));
