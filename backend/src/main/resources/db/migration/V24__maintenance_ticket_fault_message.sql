-- maintenance module: a fault reported by a bike over MQTT opens one ticket per fault message
-- (RIA-97). fault_message_id is the messageId of the fault message: MQTT delivers at least once,
-- so the unique constraint makes a redelivery open no second ticket. V24: V23 is the highest
-- version on this branch; whichever merges second renumbers above the highest version on dev.

alter table maintenance_ticket
    add column fault_message_id uuid,
    add constraint uq_maintenance_ticket_fault_message_id unique (fault_message_id),
    drop constraint ck_maintenance_ticket_source,
    add constraint ck_maintenance_ticket_source check (source in ('OPERATOR', 'TELEMETRY')),
    -- A ticket has a fault message exactly when it comes from telemetry.
    add constraint ck_maintenance_ticket_fault_message
        check ((source = 'TELEMETRY') = (fault_message_id is not null));
