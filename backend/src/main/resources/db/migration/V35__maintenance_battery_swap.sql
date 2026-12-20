-- maintenance module: battery swap from a battery ticket (RIA-3822).
-- Operators can now open a battery ticket (fault_code = 'BATTERY') alongside telemetry battery
-- faults. fault_message_id remains tied to telemetry tickets. battery_swapped records that the
-- technician swapped the battery when closing a battery ticket.

alter table maintenance_ticket
    drop constraint ck_maintenance_ticket_fault_message,
    add constraint ck_maintenance_ticket_fault_message
        check ((source = 'TELEMETRY') = (fault_message_id is not null)
           and (source <> 'TELEMETRY' or fault_code is not null)),
    add column battery_swapped boolean not null default false,
    add constraint ck_maintenance_ticket_battery_swapped_closed
        check (not battery_swapped or status = 'CLOSED'),
    add constraint ck_maintenance_ticket_battery_swapped_type
        check (not battery_swapped or fault_code = 'BATTERY');

drop index uq_maintenance_ticket_open_fault;

-- Deduplication of repeated telemetry faults stays enforced on telemetry tickets.
create unique index uq_maintenance_ticket_open_fault
    on maintenance_ticket (vehicle_id, fault_code)
    where status = 'OPEN' and source = 'TELEMETRY' and fault_code is not null;
