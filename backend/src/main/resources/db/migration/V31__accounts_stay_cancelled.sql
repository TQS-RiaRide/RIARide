-- accounts module: a stay can be cancelled before it starts, and its guest checked out early
-- (RIA-1147).
alter table stay drop constraint ck_stay_status;
alter table stay add constraint ck_stay_status
    check (status in ('ACTIVE', 'CHECKED_OUT', 'CANCELLED'));

-- A stay still lasts at least one night, except when the guest was checked out on the day they
-- checked in.
alter table stay add column checked_out_early boolean not null default false;
alter table stay drop constraint ck_stay_check_out_after_check_in;
alter table stay add constraint ck_stay_check_out_after_check_in
    check (check_out > check_in or (checked_out_early and check_out = check_in));
