-- maintenance module: a ticket opened for a bike a guest has just used is linked to that trip and
-- its pass, and a technician can attribute the damage to the guest when closing it (RIA-114).
-- No foreign keys: maintenance does not read the trips or passes modules' tables.
alter table maintenance_ticket
    add column trip_id uuid,
    add column pass_id uuid,
    add column damage_attributed boolean not null default false,
    add constraint ck_maintenance_ticket_damage_needs_pass
        check (not damage_attributed or pass_id is not null);

-- The deposit job asks whether an open ticket is still linked to a pass.
create index ix_maintenance_ticket_open_pass_id on maintenance_ticket (pass_id)
    where status = 'OPEN' and pass_id is not null;
