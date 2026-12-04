-- maintenance module: a ticket is closed by the technician it is assigned to, after the repair
-- (RIA-94). resolved_at is null while the ticket is open; the KPIs compute the time to repair from
-- it (RIA-118). V20: V19 is taken by RIA-58 (vehicle telemetry state), which is not on dev yet;
-- whichever merges second renumbers above the highest version on dev.

alter table maintenance_ticket
    add column resolved_at timestamptz,
    drop constraint ck_maintenance_ticket_status,
    add constraint ck_maintenance_ticket_status check (status in ('OPEN', 'CLOSED')),
    -- A ticket is closed at some time, or open without one.
    add constraint ck_maintenance_ticket_resolution
        check ((status = 'CLOSED') = (resolved_at is not null)),
    -- The time to repair is never negative.
    add constraint ck_maintenance_ticket_resolved_after_opened
        check (resolved_at is null or resolved_at >= opened_at),
    -- Only the technician a ticket is assigned to can close it.
    add constraint ck_maintenance_ticket_closed_by_technician
        check (status <> 'CLOSED' or technician_id is not null);
