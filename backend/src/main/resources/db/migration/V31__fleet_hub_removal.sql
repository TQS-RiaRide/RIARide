-- fleet module: a removed hub is marked, not deleted (RIA-1149), so the trips, reservations and
-- KPIs that reference it keep it, and a re-applied demo seed does not bring it back.
alter table hub add column removed_at timestamptz;

-- Names stay unique among the hubs of the network; a removed hub's name can be used again.
alter table hub drop constraint uq_hub_name;
create unique index uq_hub_name on hub (name) where removed_at is null;
