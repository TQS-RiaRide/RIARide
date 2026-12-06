-- fleet module: a bike an operator deactivated (RIA-91) stays in maintenance when its last ticket
-- is closed (RIA-94); only the operator activates it again (architecture, section 5, Faults).
alter table vehicle add column deactivated_by_operator boolean not null default false;

-- Only a bike in maintenance is held out of service by the operator.
alter table vehicle add constraint ck_vehicle_deactivated_by_operator
    check (not deactivated_by_operator or status = 'MAINTENANCE');
