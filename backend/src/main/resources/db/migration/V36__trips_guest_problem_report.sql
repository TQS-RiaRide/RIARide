-- A guest reports a problem with the bike of a trip in use or just ended (RIA-133): the ticket's
-- source GUEST, and the trip remembers the ticket, so a trip reports one problem at most.
alter table maintenance_ticket
    drop constraint ck_maintenance_ticket_source,
    add constraint ck_maintenance_ticket_source check (source in ('OPERATOR', 'TELEMETRY', 'GUEST'));

alter table trip
    add column problem_ticket_id uuid;
