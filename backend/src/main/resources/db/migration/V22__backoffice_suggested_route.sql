-- Suggested routes (RIA-115): an ordered list of hubs that starts at a hotel's hub and comes back to
-- the same hotel. hotel_id is the hotel the route starts from. The stops reference fleet's hubs and
-- the route its hotel in accounts (cross-module foreign keys, architecture section 6).
create table suggested_route (
    id           uuid primary key,
    name         varchar(80) not null,
    hotel_id     uuid        not null references hotel (id),
    published_at timestamptz not null,
    constraint ck_suggested_route_name check (length(trim(name)) > 0)
);

create table route_stop (
    route_id uuid    not null references suggested_route (id) on delete cascade,
    position integer not null,
    hub_id   uuid    not null references hub (id),
    primary key (route_id, position),
    constraint ck_route_stop_position check (position >= 0)
);

create index ix_route_stop_hub on route_stop (hub_id);
