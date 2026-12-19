-- fleet module: allow E_SCOOTER alongside E_BIKE (RIA-3823, BR14).
alter table vehicle drop constraint ck_vehicle_type;
alter table vehicle
    add constraint ck_vehicle_type check (type in ('E_BIKE', 'E_SCOOTER'));

-- passes module: per-hotel allowed vehicle types (RIA-3823, BR14).
create table hotel_vehicle_type_rule (
    hotel_id   uuid        primary key references hotel (id),
    updated_at timestamptz not null,
    version    bigint      not null default 0
);

create table hotel_allowed_vehicle_type (
    hotel_id     uuid        not null references hotel_vehicle_type_rule (hotel_id) on delete cascade,
    vehicle_type varchar(16) not null,
    primary key (hotel_id, vehicle_type),
    constraint ck_hotel_allowed_vehicle_type check (vehicle_type in ('E_BIKE', 'E_SCOOTER'))
);

-- Seed all reference hotels with every type allowed by default so existing behaviour is unchanged.
insert into hotel_vehicle_type_rule (hotel_id, updated_at)
select id, timestamptz '1970-01-01 00:00:00+00' from hotel;

insert into hotel_allowed_vehicle_type (hotel_id, vehicle_type)
select h.id, t.vehicle_type
from hotel h
cross join (values ('E_BIKE'), ('E_SCOOTER')) as t(vehicle_type);
