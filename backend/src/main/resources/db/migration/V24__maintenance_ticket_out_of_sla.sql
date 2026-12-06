-- maintenance module: a ticket still open when its SLA deadline is reached is out of SLA, from the
-- exact moment of the deadline (RIA-95). out_of_sla_at is when the platform marked it: SlaBreachJob
-- marks the open tickets, and closing a ticket at or after its deadline marks it at the close. It is
-- set once and null for a ticket resolved in time.

alter table maintenance_ticket
    add column out_of_sla_at timestamptz;

-- Tickets already closed at or after their deadline were out of SLA when they were resolved. The
-- open ones are marked by the job's first run.
update maintenance_ticket
set out_of_sla_at = resolved_at
where status = 'CLOSED'
  and resolved_at >= sla_due_at;

alter table maintenance_ticket
    -- Never marked before its deadline.
    add constraint ck_maintenance_ticket_out_of_sla_after_due
        check (out_of_sla_at is null or out_of_sla_at >= sla_due_at),
    -- A closed ticket was marked by the time it was resolved, at the latest.
    add constraint ck_maintenance_ticket_out_of_sla_by_resolution
        check (out_of_sla_at is null or resolved_at is null or out_of_sla_at <= resolved_at);

-- The tickets SlaBreachJob looks at: open, not yet marked, by deadline.
create index ix_maintenance_ticket_sla_watch
    on maintenance_ticket (sla_due_at)
    where status = 'OPEN' and out_of_sla_at is null;
