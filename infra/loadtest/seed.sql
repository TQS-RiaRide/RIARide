-- Data of the k6 book-and-start load test (load/book-and-start.js; QA Manual 5.4), separate from
-- the demo data (RIA-124). Synthetic and fictional: one guest, stay, stay pass and e-bike per
-- virtual user, 50 in all, on five hubs of their own.
--
-- Never applied by Flyway, and never to production. infra/deploy/loadtest-data.sh (staging) and
-- infra/loadtest/loadtest-data-local.sh (local stack) run remove.sql then this file in one
-- transaction before each run, then create the Keycloak users loadtest.001 to loadtest.050 and
-- replace the placeholder keycloak_id with their ids. LoadtestSeedIT checks the result.
--
-- Virtual user n is guest loadtest.NNN, rides bike LT-NNN, which starts at hub ((n - 1) % 5) + 1.
-- The hubs are tourist spots, so the load test's trips stay out of the hotel KPIs (RIA-122), and
-- each holds every bike (BR10). Ids are fixed (md5 of a name), so load/lib/workload.js knows the
-- hubs. Times are relative to when it runs: the stays end two days from now.

insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
select md5('riaride-loadtest:hub:' || n)::uuid, 'Load test hub ' || n, 'TOURIST_SPOT', null,
       40.640 + (n - 1) * 0.0025, -8.66 - (n - 1) * 0.01, 50
from generate_series(1, 5) n;

-- Full battery and docked, so every bike can be booked (BR12).
insert into vehicle (id, code, type, status, hub_id, battery_pct, deactivated_by_operator)
select md5('riaride-loadtest:vehicle:' || n)::uuid, 'LT-' || lpad(n::text, 3, '0'), 'E_BIKE',
       'AVAILABLE', md5('riaride-loadtest:hub:' || ((n - 1) % 5 + 1))::uuid, 100, false
from generate_series(1, 50) n;

-- Stay codes LDTST plus three digits of n in the stay code alphabet (no I, O, 0 or 1).
insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
select md5('riaride-loadtest:stay:' || n)::uuid, '00000000-0000-0000-0000-000000000001',
       'Load Test ' || lpad(n::text, 3, '0'),
       'LDTST' || substr(a, n / 1024 % 32 + 1, 1) || substr(a, n / 32 % 32 + 1, 1)
               || substr(a, n % 32 + 1, 1),
       current_date, current_date + 2, 'ACTIVE'
from generate_series(1, 50) n, (values ('ABCDEFGHJKLMNPQRSTUVWXYZ23456789')) alphabet(a);

-- keycloak_id is a placeholder until the Keycloak user exists.
insert into guest (id, keycloak_id, stay_id, email, locale)
select md5('riaride-loadtest:guest:' || n)::uuid, 'loadtest-guest-' || lpad(n::text, 3, '0'),
       md5('riaride-loadtest:stay:' || n)::uuid,
       'loadtest.' || lpad(n::text, 3, '0') || '@example.test', 'en'
from generate_series(1, 50) n;

-- A stay pass bought at the base price (BR3), not yet activated (BR4), ending with the stay at the
-- end of the check-out day in Vila Ria (BR2).
insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents, deposit_status,
                  stay_ends_at)
select md5('riaride-loadtest:pass:' || n)::uuid, md5('riaride-loadtest:guest:' || n)::uuid,
       'STAY', 'INACTIVE', pp.price_cents, pp.deposit_cents, 'HELD',
       (current_date + 3)::timestamp at time zone 'Europe/Lisbon'
from generate_series(1, 50) n, pass_price pp
where pp.pass_type = 'STAY';
