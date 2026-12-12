-- fleet module: the vehicle's latest telemetry state besides the battery (RIA-58).

-- The last reading applied, so a redelivered message (QoS 1) is ignored.
alter table vehicle add column last_telemetry_message_id uuid;

alter table vehicle add column lock_state varchar(16)
    constraint ck_vehicle_lock_state check (lock_state in ('LOCKED', 'UNLOCKED'));

-- The hub the simulator reports; not hub_id, which bookings and trips own (BR10). No foreign key:
-- the simulator may report a hub the platform does not know.
alter table vehicle add column reported_hub_id uuid;

alter table vehicle add column latitude double precision
    constraint ck_vehicle_latitude check (latitude between -90 and 90);
alter table vehicle add column longitude double precision
    constraint ck_vehicle_longitude check (longitude between -180 and 180);
