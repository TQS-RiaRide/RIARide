-- Removes the data of the k6 book-and-start load test (load/book-and-start.js), and everything a
-- run left on it: payments, trips, reservations and maintenance tickets. Synthetic and fictional.
--
-- Never applied by Flyway, and never to production. infra/deploy/loadtest-data.sh (staging) and
-- infra/loadtest/loadtest-data-local.sh (local stack) run it alone to clean up after a run, and
-- before seed.sql, in the same transaction, to reset the data before each run. LoadtestSeedIT
-- checks that it removes only these rows.
--
-- Loadtest rows are recognised by vehicle.code like 'LT-%', hub.name like 'Load test hub %' and
-- guest.email like 'loadtest.%@example.test'. Deletes run in foreign-key order.

create temporary table loadtest_pass as
    select p.id from pass p join guest g on g.id = p.guest_id
    where g.email like 'loadtest.%@example.test';

create temporary table loadtest_vehicle as
    select id from vehicle where code like 'LT-%';

delete from payment where pass_id in (select id from loadtest_pass);

delete from trip
where pass_id in (select id from loadtest_pass) or vehicle_id in (select id from loadtest_vehicle);

delete from reservation
where pass_id in (select id from loadtest_pass) or vehicle_id in (select id from loadtest_vehicle);

delete from maintenance_ticket where vehicle_id in (select id from loadtest_vehicle);

delete from pass where id in (select id from loadtest_pass);

delete from guest where email like 'loadtest.%@example.test';

delete from stay where stay_code like 'LDTST%';

delete from vehicle where id in (select id from loadtest_vehicle);

delete from hub where name like 'Load test hub %';

drop table loadtest_pass;
drop table loadtest_vehicle;
