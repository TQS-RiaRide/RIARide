-- maintenance module: the technician a ticket is assigned to and when (RIA-93). Both are null
-- until the first assignment, so tickets opened before this migration stay assigned to nobody.
-- technician_id is the Keycloak user id, the same type as guest.keycloak_id: technicians live in
-- Keycloak only (realm role TECHNICIAN), so there is no table to reference.

alter table maintenance_ticket
    add column technician_id varchar(36),
    add column assigned_at   timestamptz,
    -- A ticket is assigned to someone at some time, or to nobody.
    add constraint ck_maintenance_ticket_assignment
        check ((technician_id is null) = (assigned_at is null));

-- A technician's open tickets, earliest deadline first (GET /api/v1/tickets/assigned-to-me).
create index ix_maintenance_ticket_open_technician_sla_due_at
    on maintenance_ticket (technician_id, sla_due_at)
    where status = 'OPEN';
