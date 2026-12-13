-- backoffice module: a deleted suggested route is marked, not deleted (RIA-1149), so a re-applied
-- demo seed does not bring it back.
alter table suggested_route add column removed_at timestamptz;
