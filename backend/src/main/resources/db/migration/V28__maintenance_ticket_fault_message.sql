-- maintenance module: a fault reported by a bike over MQTT opens one ticket per fault message
-- (RIA-97). fault_message_id is the messageId of the fault message: MQTT delivers at least once,
-- so the unique constraint makes a redelivery open no second ticket. V24: V23 is the highest
-- version on this branch; whichever merges second renumbers above the highest version on dev.
-- fault_code is the code the bike reported: a bike has at most one open telemetry ticket per code,
-- so the simulator's repeated faults do not fill the ticket list.

alter table maintenance_ticket
    add column fault_message_id uuid,
    add column fault_code varchar(20),
    add constraint uq_maintenance_ticket_fault_message_id unique (fault_message_id),
    drop constraint ck_maintenance_ticket_source,
    add constraint ck_maintenance_ticket_source check (source in ('OPERATOR', 'TELEMETRY')),
    -- A ticket has a fault message and a fault code exactly when it comes from telemetry.
    add constraint ck_maintenance_ticket_fault_message
        check ((source = 'TELEMETRY') = (fault_message_id is not null)
           and (source = 'TELEMETRY') = (fault_code is not null));

-- One open ticket per bike and fault code. Also serves the lookup before a ticket is opened.
create unique index uq_maintenance_ticket_open_fault
    on maintenance_ticket (vehicle_id, fault_code)
    where status = 'OPEN' and fault_code is not null;
