-- maintenance module: the technician may write what was repaired when closing a ticket (RIA-1145).

alter table maintenance_ticket
    add column resolution_note varchar(500),
    -- Only a closed ticket has a resolution note.
    add constraint ck_maintenance_ticket_note_when_closed
        check (resolution_note is null or status = 'CLOSED');
