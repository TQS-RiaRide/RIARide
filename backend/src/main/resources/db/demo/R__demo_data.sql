-- Representative demo data (RIA-124), loaded only with the Spring profile `demo`
-- (application-demo.yml adds classpath:db/demo to the Flyway locations). Synthetic and fictional:
-- Vila Ria, the Marés hotels and RodaLeve are invented, and so are every name and stay code.
--
-- A repeatable migration: Flyway applies it after the versioned ones, and again whenever this file
-- changes, and DemoDataRefresher applies it on every start and once a day (RIA-1144). Every insert
-- skips rows that already exist, so applying it again adds only what is new (a month that has just
-- ended); the only updates extend the demo stays and guest.demo's pass before they end.
-- It is meant for an empty database (docker compose down -v); times are relative to when it runs.
--
-- The hub ids and vehicle codes match the simulator's fleet (simulator/src/riaride_simulator/
-- fleet.json), so its telemetry reaches these bikes; DemoDataIT checks that they stay in step.
-- Keycloak ids are not known here: the guest and the technician use placeholders that
-- infra/keycloak/create-dev-users.sh replaces with the ids of guest.demo and technician.rodaleve.

-- Hubs: the three hotels and five tourist spots. Mercado do Peixe is full (BR10) and Salinas de
-- Vila Ria almost empty, for the fleet dashboard.
insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity) values
    ('ded64655-0ca3-5c5c-9dd8-c641407a63c5', 'Marés Centro', 'HOTEL', '00000000-0000-0000-0000-000000000001', 40.6443, -8.6455, 10),
    ('3249f7af-8922-558b-be13-7de56e9b83d4', 'Marés Praia', 'HOTEL', '00000000-0000-0000-0000-000000000002', 40.6405, -8.7538, 10),
    ('b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 'Marés Salinas', 'HOTEL', '00000000-0000-0000-0000-000000000003', 40.651, -8.682, 8),
    ('a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 'Centro Histórico', 'TOURIST_SPOT', null, 40.6412, -8.6538, 8),
    ('ffe00f04-7df3-5623-ad22-945760eec5f0', 'Farol da Ria', 'TOURIST_SPOT', null, 40.643, -8.748, 6),
    ('9d167da8-b70c-52fd-9bf1-e93b581f6a95', 'Cais dos Moliceiros', 'TOURIST_SPOT', null, 40.6418, -8.651, 6),
    ('f3d87655-7120-5c90-9cf7-bac3066fbe62', 'Salinas de Vila Ria', 'TOURIST_SPOT', null, 40.648, -8.67, 6),
    ('e0157338-c6df-56c5-8def-cf005eb0c803', 'Mercado do Peixe', 'TOURIST_SPOT', null, 40.644, -8.656, 4)
on conflict do nothing;

-- 45 e-bikes: available ones at every battery level, some below 20 % that cannot be booked (BR12),
-- four in maintenance (three with an open ticket, one deactivated by the operator) and two retired.
-- All registered two months ago, so they count in the whole of last month's KPIs (RIA-122).
insert into vehicle (id, code, type, status, hub_id, battery_pct, deactivated_by_operator, created_at) values
    ('39675f11-49b0-5ff4-84c8-7825f9b5ea12', 'EB-101', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 92, false, date_trunc('month', now()) - interval '2 months'),
    ('c43938be-9d64-55f5-874f-c79c1c6b7152', 'EB-106', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 21, false, date_trunc('month', now()) - interval '2 months'),
    ('05b3ead0-b73e-5b72-ba91-5429b6de52e2', 'EB-111', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 12, false, date_trunc('month', now()) - interval '2 months'),
    ('d18de0be-9e5d-5a27-b1c9-2ec279f79ac1', 'EB-102', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 78, false, date_trunc('month', now()) - interval '2 months'),
    ('189dc3b5-d1cb-5139-b5bd-f17b0211f5f9', 'EB-107', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 19, false, date_trunc('month', now()) - interval '2 months'),
    ('b4eaddcf-38bb-5b3a-81d7-ee4fa787589b', 'EB-112', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 99, false, date_trunc('month', now()) - interval '2 months'),
    ('9225b07f-939f-51fe-9649-e32590dca82f', 'EB-103', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 64, false, date_trunc('month', now()) - interval '2 months'),
    ('29954331-59b7-5352-aa28-39ea0b99e338', 'EB-108', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 88, false, date_trunc('month', now()) - interval '2 months'),
    ('e1dc0903-905b-5b98-86f0-32a78440ca81', 'EB-104', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 45, false, date_trunc('month', now()) - interval '2 months'),
    ('e3ac5e44-cf17-5484-92c8-a7519de49591', 'EB-109', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 70, false, date_trunc('month', now()) - interval '2 months'),
    ('42d2bd0a-8108-5a8d-a140-843f6faf2769', 'EB-105', 'E_BIKE', 'AVAILABLE', 'ffe00f04-7df3-5623-ad22-945760eec5f0', 30, false, date_trunc('month', now()) - interval '2 months'),
    ('1513ddcc-c32f-59e9-b1db-d4f7ff3ab4e3', 'EB-110', 'E_BIKE', 'AVAILABLE', 'ffe00f04-7df3-5623-ad22-945760eec5f0', 55, false, date_trunc('month', now()) - interval '2 months'),
    ('16e1dd0f-44fc-5e00-a139-9ff70aea00c5', 'EB-113', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 84, false, date_trunc('month', now()) - interval '2 months'),
    ('c983da9d-9550-5c95-a085-1e4df1b4f67b', 'EB-114', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 67, false, date_trunc('month', now()) - interval '2 months'),
    ('ac4e9dae-7321-5534-b1b3-0ae9bfd8ae8e', 'EB-115', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 95, false, date_trunc('month', now()) - interval '2 months'),
    ('3c6b3573-6dc8-5007-8615-ff60d529bee1', 'EB-116', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 40, false, date_trunc('month', now()) - interval '2 months'),
    ('5e78d103-c685-5a81-8052-f9b21fc63ee9', 'EB-117', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 18, false, date_trunc('month', now()) - interval '2 months'),
    ('42b3d452-a328-5538-b040-7fba196e2f8a', 'EB-118', 'E_BIKE', 'MAINTENANCE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 73, false, date_trunc('month', now()) - interval '2 months'),
    ('038a91e7-fad8-56d2-8411-525274f1e7dc', 'EB-119', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 90, false, date_trunc('month', now()) - interval '2 months'),
    ('b0d55c4c-c62f-5a49-b6ee-1c5065f95875', 'EB-120', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 58, false, date_trunc('month', now()) - interval '2 months'),
    ('82d1c0bc-768f-5260-a41f-eca5574f5199', 'EB-121', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 33, false, date_trunc('month', now()) - interval '2 months'),
    ('198467af-50e6-59f9-827b-6cbdef341e9e', 'EB-122', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 81, false, date_trunc('month', now()) - interval '2 months'),
    ('641393db-1896-580f-ad2c-b2b13b4c035c', 'EB-123', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 26, false, date_trunc('month', now()) - interval '2 months'),
    ('46b86689-f669-5608-923a-9ed4066969db', 'EB-124', 'E_BIKE', 'MAINTENANCE', '3249f7af-8922-558b-be13-7de56e9b83d4', 62, false, date_trunc('month', now()) - interval '2 months'),
    ('4684eea8-d970-5308-b4d9-8ca266af0c82', 'EB-125', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 77, false, date_trunc('month', now()) - interval '2 months'),
    ('eaf15555-5881-5ad4-ac99-f05c1e4dbd41', 'EB-126', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 49, false, date_trunc('month', now()) - interval '2 months'),
    ('1aaf7c72-b52d-507d-8116-30d431ef2713', 'EB-127', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 91, false, date_trunc('month', now()) - interval '2 months'),
    ('b252803e-57c0-5668-9ede-cea349f96034', 'EB-128', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 15, false, date_trunc('month', now()) - interval '2 months'),
    ('747edc8e-1fa5-5e03-bc29-b784a03c61d9', 'EB-129', 'E_BIKE', 'MAINTENANCE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 80, true, date_trunc('month', now()) - interval '2 months'),
    ('f5d8034d-335c-5ad1-a4ba-4b3b257c0db1', 'EB-130', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 86, false, date_trunc('month', now()) - interval '2 months'),
    ('567fe3a6-7645-572f-8474-1f4dc070e6c3', 'EB-131', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 52, false, date_trunc('month', now()) - interval '2 months'),
    ('308774d8-0eae-5b61-be04-53d2baa3ed8e', 'EB-132', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 68, false, date_trunc('month', now()) - interval '2 months'),
    ('e3d87f9d-91ee-5a3d-a6a2-e9b9b9c3209d', 'EB-133', 'E_BIKE', 'MAINTENANCE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 57, false, date_trunc('month', now()) - interval '2 months'),
    ('cf543fb7-e810-5f0c-b7b0-77bf9df00870', 'EB-134', 'E_BIKE', 'AVAILABLE', 'ffe00f04-7df3-5623-ad22-945760eec5f0', 74, false, date_trunc('month', now()) - interval '2 months'),
    ('82907741-7c2b-584c-b5f7-6a209408dd4f', 'EB-135', 'E_BIKE', 'AVAILABLE', 'ffe00f04-7df3-5623-ad22-945760eec5f0', 22, false, date_trunc('month', now()) - interval '2 months'),
    ('b4b87608-7454-549f-8b52-1d3bedb25904', 'EB-136', 'E_BIKE', 'AVAILABLE', '9d167da8-b70c-52fd-9bf1-e93b581f6a95', 93, false, date_trunc('month', now()) - interval '2 months'),
    ('c0269d29-3745-5744-9a16-bd9eeaa05dc6', 'EB-137', 'E_BIKE', 'AVAILABLE', '9d167da8-b70c-52fd-9bf1-e93b581f6a95', 61, false, date_trunc('month', now()) - interval '2 months'),
    ('2124509f-7f77-5769-afab-ad79aa247a86', 'EB-138', 'E_BIKE', 'AVAILABLE', '9d167da8-b70c-52fd-9bf1-e93b581f6a95', 47, false, date_trunc('month', now()) - interval '2 months'),
    ('cd844e5f-7a07-5dca-bc91-e2088575708c', 'EB-139', 'E_BIKE', 'AVAILABLE', 'f3d87655-7120-5c90-9cf7-bac3066fbe62', 35, false, date_trunc('month', now()) - interval '2 months'),
    ('be6f29d9-1b43-5dca-a207-506fab5215a2', 'EB-140', 'E_BIKE', 'AVAILABLE', 'e0157338-c6df-56c5-8def-cf005eb0c803', 88, false, date_trunc('month', now()) - interval '2 months'),
    ('644bec73-d0da-5425-b27f-c43af4d95655', 'EB-141', 'E_BIKE', 'AVAILABLE', 'e0157338-c6df-56c5-8def-cf005eb0c803', 71, false, date_trunc('month', now()) - interval '2 months'),
    ('fa0d0114-97b0-5a3e-a6db-82d522c0b255', 'EB-142', 'E_BIKE', 'AVAILABLE', 'e0157338-c6df-56c5-8def-cf005eb0c803', 64, false, date_trunc('month', now()) - interval '2 months'),
    ('feb1ceef-839e-5246-9e9b-ece87b662937', 'EB-143', 'E_BIKE', 'AVAILABLE', 'e0157338-c6df-56c5-8def-cf005eb0c803', 97, false, date_trunc('month', now()) - interval '2 months'),
    ('6bf01baf-f4c3-52a6-8766-05b38a4eeb03', 'EB-144', 'E_BIKE', 'RETIRED', null, null, false, date_trunc('month', now()) - interval '2 months'),
    ('2ec0f78d-4b35-5253-aec8-a39367966657', 'EB-145', 'E_BIKE', 'RETIRED', null, null, false, date_trunc('month', now()) - interval '2 months')
on conflict do nothing;

-- Open tickets, each due 24 hours after it was opened (RIA-92): one past its deadline and assigned
-- to nobody, two assigned to the RodaLeve technician.
insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at, sla_due_at,
                                technician_id, assigned_at) values
    ('af71696f-34d8-573c-95ea-b251f415e3af', '42b3d452-a328-5538-b040-7fba196e2f8a', 'OPERATOR', 'OPEN', 'The rear brake squeaks and takes longer to stop.', now() - interval '5 hours', now() - interval '5 hours' + interval '24 hours', 'demo-technician', now() - interval '5 hours' + interval '30 minutes'),
    ('1bd54605-d111-5a83-af39-48a759b9d25f', '46b86689-f669-5608-923a-9ed4066969db', 'OPERATOR', 'OPEN', 'Flat front tyre.', now() - interval '26 hours', now() - interval '26 hours' + interval '24 hours', null, null),
    ('c55400c4-01b3-56fd-b46d-fc0b6fdefb9d', 'e3d87f9d-91ee-5a3d-a6a2-e9b9b9c3209d', 'OPERATOR', 'OPEN', 'The display does not turn on.', now() - interval '1 hours', now() - interval '1 hours' + interval '24 hours', 'demo-technician', now() - interval '1 hours' + interval '30 minutes')
on conflict do nothing;

-- Closed tickets over the last week, for the time to repair: one resolved after its deadline.
insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at, sla_due_at,
                                technician_id, assigned_at, resolved_at) values
    ('8e54e90e-07ec-5f0b-bdf1-0ff4d767beed', 'd18de0be-9e5d-5a27-b1c9-2ec279f79ac1', 'OPERATOR', 'CLOSED', 'Chain keeps slipping.', now() - interval '6 days', now() - interval '6 days' + interval '24 hours', 'demo-technician', now() - interval '6 days' + interval '1 hour', now() - interval '6 days' + interval '5 hours'),
    ('7af331fa-ea65-529c-a153-eebfe8a64836', 'e1dc0903-905b-5b98-86f0-32a78440ca81', 'OPERATOR', 'CLOSED', 'Loose handlebar.', now() - interval '5 days', now() - interval '5 days' + interval '24 hours', 'demo-technician', now() - interval '5 days' + interval '1 hour', now() - interval '5 days' + interval '20 hours'),
    ('48bcae8f-6359-5bf9-940b-bbcba9908b5b', '16e1dd0f-44fc-5e00-a139-9ff70aea00c5', 'OPERATOR', 'CLOSED', 'Front light does not work.', now() - interval '4 days', now() - interval '4 days' + interval '24 hours', 'demo-technician', now() - interval '4 days' + interval '1 hour', now() - interval '4 days' + interval '3 hours'),
    ('d59ba604-cb90-5edc-a164-4253aadb19a0', 'b0d55c4c-c62f-5a49-b6ee-1c5065f95875', 'OPERATOR', 'CLOSED', 'Battery does not charge to full.', now() - interval '3 days', now() - interval '3 days' + interval '24 hours', 'demo-technician', now() - interval '3 days' + interval '1 hour', now() - interval '3 days' + interval '30 hours'),
    ('fa8aec59-427d-5270-a94a-7f4d2cfb54e0', 'eaf15555-5881-5ad4-ac99-f05c1e4dbd41', 'OPERATOR', 'CLOSED', 'Saddle clamp broken.', now() - interval '2 days', now() - interval '2 days' + interval '24 hours', 'demo-technician', now() - interval '2 days' + interval '1 hour', now() - interval '2 days' + interval '8 hours'),
    ('2863ef46-09db-52a6-b107-0f55605e7629', 'b4b87608-7454-549f-8b52-1d3bedb25904', 'OPERATOR', 'CLOSED', 'Bell missing.', now() - interval '1 days', now() - interval '1 days' + interval '24 hours', 'demo-technician', now() - interval '1 days' + interval '1 hour', now() - interval '1 days' + interval '2 hours')
on conflict do nothing;

-- Stays at the three hotels. DMGUEST5 is guest.demo's; the other active codes are free for signing
-- up during a demo. They last about two weeks and are extended below before they end; DMCENTR6 has
-- ended.
insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status) values
    ('256f122b-670b-5868-85ea-8b773dfb260c', '00000000-0000-0000-0000-000000000002', 'Tomás Ferreira', 'DMGUEST5', current_date + -1, current_date + 14, 'ACTIVE'),
    ('6eebacb0-979a-5388-9b71-b37c208d0142', '00000000-0000-0000-0000-000000000001', 'Sophie Laurent', 'DMCENTR2', current_date + 0, current_date + 14, 'ACTIVE'),
    ('6e0dafbe-eb10-5f02-8e8f-f96e0635b752', '00000000-0000-0000-0000-000000000002', 'Lena Fischer', 'DMPRAYA3', current_date + -2, current_date + 13, 'ACTIVE'),
    ('6c779d2e-854f-50ce-8e33-e9c89a4584b7', '00000000-0000-0000-0000-000000000003', 'Rita Almeida', 'DMSALNS4', current_date + 0, current_date + 12, 'ACTIVE'),
    ('08cfcc2f-301d-5356-8eb6-98baa793cf01', '00000000-0000-0000-0000-000000000001', 'Hans Becker', 'DMCENTR6', current_date + -10, current_date + -6, 'CHECKED_OUT')
on conflict do nothing;

update stay set check_out = current_date + 14
where status = 'ACTIVE' and check_out <= current_date + 7
  and id in ('256f122b-670b-5868-85ea-8b773dfb260c', '6eebacb0-979a-5388-9b71-b37c208d0142',
             '6e0dafbe-eb10-5f02-8e8f-f96e0635b752', '6c779d2e-854f-50ce-8e33-e9c89a4584b7');

-- guest.demo, linked to stay DMGUEST5 at Marés Praia. create-dev-users.sh sets its Keycloak id.
insert into guest (id, keycloak_id, stay_id, email, locale) values
    ('0b05babb-f6a4-583d-9ce9-7c22931f7de9', 'demo-guest', '256f122b-670b-5868-85ea-8b773dfb260c', 'guest.demo@example.test', 'pt')
on conflict do nothing;

-- Suggested routes (RIA-115), each starting and ending at its hotel.
insert into suggested_route (id, name, hotel_id, published_at) values
    ('a3dff3c9-5219-5ba3-abce-0f066b7c5281', 'Arte Nova e Moliceiros', '00000000-0000-0000-0000-000000000001', now() - interval '2 days'),
    ('ce1898dc-39d1-5722-b285-51d1c096de90', 'Salinas ao pôr do sol', '00000000-0000-0000-0000-000000000002', now() - interval '1 days'),
    ('5a00b22f-ab2a-5f08-a598-821069e3e3d5', 'Volta das Salinas', '00000000-0000-0000-0000-000000000003', now() - interval '3 days')
on conflict do nothing;

-- Only for a route with no stops yet, so applying the seed again never adds stops back to a route
-- a manager has shortened (RIA-1149).
insert into route_stop (route_id, position, hub_id)
select seed.route_id::uuid, seed.position, seed.hub_id::uuid
from (values
    ('a3dff3c9-5219-5ba3-abce-0f066b7c5281', 0, 'ded64655-0ca3-5c5c-9dd8-c641407a63c5'),
    ('a3dff3c9-5219-5ba3-abce-0f066b7c5281', 1, 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9'),
    ('a3dff3c9-5219-5ba3-abce-0f066b7c5281', 2, '9d167da8-b70c-52fd-9bf1-e93b581f6a95'),
    ('a3dff3c9-5219-5ba3-abce-0f066b7c5281', 3, 'e0157338-c6df-56c5-8def-cf005eb0c803'),
    ('a3dff3c9-5219-5ba3-abce-0f066b7c5281', 4, 'ded64655-0ca3-5c5c-9dd8-c641407a63c5'),
    ('ce1898dc-39d1-5722-b285-51d1c096de90', 0, '3249f7af-8922-558b-be13-7de56e9b83d4'),
    ('ce1898dc-39d1-5722-b285-51d1c096de90', 1, 'ffe00f04-7df3-5623-ad22-945760eec5f0'),
    ('ce1898dc-39d1-5722-b285-51d1c096de90', 2, 'f3d87655-7120-5c90-9cf7-bac3066fbe62'),
    ('ce1898dc-39d1-5722-b285-51d1c096de90', 3, '3249f7af-8922-558b-be13-7de56e9b83d4'),
    ('5a00b22f-ab2a-5f08-a598-821069e3e3d5', 0, 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe'),
    ('5a00b22f-ab2a-5f08-a598-821069e3e3d5', 1, 'f3d87655-7120-5c90-9cf7-bac3066fbe62'),
    ('5a00b22f-ab2a-5f08-a598-821069e3e3d5', 2, 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9'),
    ('5a00b22f-ab2a-5f08-a598-821069e3e3d5', 3, 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe')
) as seed (route_id, position, hub_id)
where not exists (select 1 from route_stop s where s.route_id = seed.route_id::uuid)
on conflict do nothing;

-- ---------------------------------------------------------------------------------------------
-- Part 2: passes, trips and payments, for the guest's dashboard (RIA-117, RIA-118), the deposit
-- (RIA-114) and last month's KPIs (RIA-122). Ids come from md5 of a fixed name, with the month in
-- last month's rows, so they are the same on every run in a month and `on conflict do nothing`
-- keeps applying the seed again harmless.
-- Times are in Vila Ria (Europe/Lisbon). Prices and deposits are read from pass_price.
-- ---------------------------------------------------------------------------------------------

-- Last month in Vila Ria: its first day, its length, its tag in the ids (YYYYMM) and its number, for
-- the stay codes. DemoDataIT sets riaride.demo_now to see a later month.
drop table if exists demo_period;
create temp table demo_period as
select m.start::date as first_day,
       extract(day from m.start + interval '1 month' - interval '1 day')::int as days,
       to_char(m.start, 'YYYYMM') as tag,
       (extract(year from m.start) * 12 + extract(month from m.start))::int as month_number
from (select date_trunc('month', coalesce(nullif(current_setting('riaride.demo_now', true), '')::timestamptz,
                                          now()) at time zone 'Europe/Lisbon')
             - interval '1 month' as start) m;

-- Closed tickets last month, six per hotel on bikes docked at the hotel's hub, for availability
-- against the SLA and time to repair (RIA-122): one in six closed after its 24-hour deadline.
insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at, sla_due_at,
                                technician_id, assigned_at, resolved_at)
select md5('riaride-demo:ticket:' || p.tag || ':' || n)::uuid, b.id, 'OPERATOR', 'CLOSED',
       (array['Brake pads worn.', 'Gear cable stretched.', 'Puncture in the rear tyre.',
              'Kickstand loose.', 'Display shows a battery error.', 'Bell missing.'])[(n - 1) % 6 + 1],
       t.opened_at, t.opened_at + interval '24 hours',
       -- The technician of the first open ticket above, which create-dev-users.sh may have linked.
       coalesce((select technician_id from maintenance_ticket
                 where id = 'af71696f-34d8-573c-95ea-b251f415e3af'), 'demo-technician'),
       t.opened_at + interval '30 minutes',
       t.opened_at + (array[3, 5, 8, 20, 30, 2])[(n - 1) / 3 % 6 + 1] * interval '1 hour'
from generate_series(1, 18) as n
cross join demo_period p
cross join lateral (
    select ((p.first_day + (n - 1) * interval '36 hours' + interval '9 hours')
                at time zone 'Europe/Lisbon') as opened_at) t
join (select v.id, row_number() over (partition by h.hotel_id order by v.code) as nth,
             dense_rank() over (order by h.hotel_id) as hotel
      from vehicle v join hub h on h.id = v.hub_id
      where h.kind = 'HOTEL' and v.code like 'EB-1%') b
  on b.hotel = (n - 1) % 3 + 1 and b.nth = (n - 1) / 3 % 2 + 1
-- A stack loaded before the ids carried the month (RIA-1144) holds these tickets under older ids:
-- the same bike and the same opening time mean the same ticket (RIA-3832).
where not exists (select 1 from maintenance_ticket old
                  where old.vehicle_id = b.id and old.opened_at = t.opened_at)
on conflict do nothing;

-- Last month's guests: 45 stays of three nights, 15 per hotel, now checked out. Their guests have
-- no Keycloak account (the placeholder ids never match one): they exist for the trip history.
drop table if exists demo_past_stay;
create temp table demo_past_stay as
select i,
       p.tag,
       p.month_number,
       md5('riaride-demo:stay:' || p.tag || ':' || i)::uuid as stay_id,
       md5('riaride-demo:guest:' || p.tag || ':' || i)::uuid as guest_id,
       md5('riaride-demo:pass:' || p.tag || ':' || i)::uuid as pass_id,
       ('00000000-0000-0000-0000-00000000000' || ((i - 1) % 3 + 1))::uuid as hotel_id,
       (array['ded64655-0ca3-5c5c-9dd8-c641407a63c5', '3249f7af-8922-558b-be13-7de56e9b83d4',
              'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe'])[(i - 1) % 3 + 1]::uuid as hotel_hub,
       (array['STAY', 'ONE_DAY', 'THREE_DAY'])[i % 3 + 1] as pass_type,
       p.first_day + ((i - 1) * 7) % (p.days - 3) as check_in
from generate_series(1, 45) as i
cross join demo_period p
-- A stack loaded before the ids carried the month (RIA-1144) already holds this month's guests
-- under the older ids: they, their passes, trips and payments are not added again (RIA-3832).
where not exists (select 1 from guest g join stay st on st.id = g.stay_id
                  where g.id = md5('riaride-demo:guest:' || i)::uuid
                    and st.check_in >= p.first_day and st.check_in < p.first_day + p.days);

-- Their stay codes use the domain's alphabet (StayCode): DH, the month, P and the guest, in base 32.
insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
select stay_id, hotel_id,
       (array['Ana', 'Pierre', 'Mia', 'João', 'Emma', 'Luca', 'Inês', 'Oliver', 'Clara'])[(i - 1) % 9 + 1]
           || ' ' ||
       (array['Costa', 'Martin', 'Weber', 'Lopes', 'Rossi', 'Smith', 'Duarte', 'Novak', 'Silva'])[(i * 4) % 9 + 1],
       'DH' || substr(a.chars, month_number / 1024 % 32 + 1, 1)
            || substr(a.chars, month_number / 32 % 32 + 1, 1)
            || substr(a.chars, month_number % 32 + 1, 1)
            || 'P' || substr(a.chars, i / 32 + 1, 1) || substr(a.chars, i % 32 + 1, 1),
       check_in, check_in + 3, 'CHECKED_OUT'
from demo_past_stay
cross join (select 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789' as chars) a
on conflict do nothing;

insert into guest (id, keycloak_id, stay_id, email, locale)
select guest_id, 'demo-past-guest-' || tag || '-' || i, stay_id,
       'guest.past' || i || '.' || tag || '@example.test',
       case when i % 2 = 0 then 'pt' else 'en' end
from demo_past_stay
on conflict do nothing;

-- Three trips per pass, at 09:00, 13:30 and 18:00 in Vila Ria: on the first three days of the stay,
-- or all on the first day for a 1-day pass (BR2). Out from the hotel, back to it, and out again in
-- the evening; only trips that start at a hotel's hub count for its KPIs. Durations repeat every ten
-- trips; two in ten go past the 3 hours (BR7: 2.00 EUR per started 15 minutes after 180 minutes).
-- The bike is the k-th of the 43 that are not retired in the seed, so no bike is on two trips at once.
drop table if exists demo_past_trip;
create temp table demo_past_trip as
select t.*, b.id as vehicle_id, b.code as vehicle_code,
       greatest(0, ceil((t.minutes - 180) / 15.0))::bigint * 200 as overtime_cents
from (
    select s.i, s.tag, j, (s.i - 1) * 3 + j as k, s.pass_id, s.guest_id,
           md5('riaride-demo:trip:' || s.tag || ':' || ((s.i - 1) * 3 + j))::uuid as trip_id,
           md5('riaride-demo:reservation:' || s.tag || ':' || ((s.i - 1) * 3 + j))::uuid
               as reservation_id,
           case j when 2 then tourist.hub else s.hotel_hub end as start_hub,
           case j when 2 then s.hotel_hub
                  else (array['a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 'ffe00f04-7df3-5623-ad22-945760eec5f0',
                              '9d167da8-b70c-52fd-9bf1-e93b581f6a95', 'f3d87655-7120-5c90-9cf7-bac3066fbe62',
                              'e0157338-c6df-56c5-8def-cf005eb0c803'])[(s.i + j) % 5 + 1]::uuid end as end_hub,
           ((s.check_in + case s.pass_type when 'ONE_DAY' then 0 else j - 1 end)
               + (array[time '09:00', time '13:30', time '18:00'])[j]) at time zone 'Europe/Lisbon'
               as started_at,
           (array[50, 45, 70, 95, 120, 200, 60, 85, 110, 245])[((s.i - 1) * 3 + j) % 10 + 1] as minutes
    from demo_past_stay s
    cross join generate_series(1, 3) as j
    cross join lateral (
        select (array['a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 'ffe00f04-7df3-5623-ad22-945760eec5f0',
                      '9d167da8-b70c-52fd-9bf1-e93b581f6a95', 'f3d87655-7120-5c90-9cf7-bac3066fbe62',
                      'e0157338-c6df-56c5-8def-cf005eb0c803'])[(s.i + 1) % 5 + 1]::uuid as hub) tourist
) t
join (select id, code, row_number() over (order by code) - 1 as nth
      from vehicle where code between 'EB-101' and 'EB-143') b
  on b.nth = t.k % 43;

-- Closed passes. Each was activated by its first trip (BR4) and ended with its time or its stay
-- (BR2, BR9). The deposit was refunded at the end (RIA-114): in full, less the overtime a declined
-- card left unpaid (guest 2), or not at all for guest 13, whose refund the provider refused, left
-- for manual follow-up.
insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents, deposit_status,
                  activated_at, expires_at, stay_ends_at, created_at, deposit_refunded_cents,
                  deposit_refund_requested_at)
select s.pass_id, s.guest_id, s.pass_type, 'CLOSED', p.price_cents, p.deposit_cents,
       case when s.i = 13 then 'REFUND_FAILED' else 'REFUNDED' end,
       f.first_trip, e.expires_at, e.stay_ends_at,
       (s.check_in + time '08:30') at time zone 'Europe/Lisbon',
       case when s.i = 13 then 0 else p.deposit_cents - u.unpaid end,
       e.expires_at + interval '2 minutes'
from demo_past_stay s
join pass_price p on p.pass_type = s.pass_type
cross join lateral (select min(started_at) as first_trip from demo_past_trip t where t.i = s.i) f
cross join lateral (
    select coalesce(sum(t.overtime_cents), 0) as unpaid
    from demo_past_trip t where t.i = s.i and t.k = 5) u
cross join lateral (
    select ((s.check_in + 4)::timestamp at time zone 'Europe/Lisbon') as stay_ends_at) st
cross join lateral (
    select st.stay_ends_at,
           case s.pass_type
               when 'ONE_DAY' then least(f.first_trip + interval '24 hours', st.stay_ends_at)
               when 'THREE_DAY' then least(f.first_trip + interval '72 hours', st.stay_ends_at)
               else st.stay_ends_at end as expires_at) e
on conflict do nothing;

insert into reservation (id, pass_id, vehicle_id, vehicle_code, hub_id, status, created_at, expires_at)
select reservation_id, pass_id, vehicle_id, vehicle_code, start_hub, 'USED',
       started_at - interval '4 minutes', started_at + interval '11 minutes'
from demo_past_trip
on conflict do nothing;

insert into trip (id, guest_id, pass_id, reservation_id, vehicle_id, vehicle_code, hub_id, status,
                  requested_at, started_at, ended_at, end_hub_id, overtime_cents)
select trip_id, guest_id, pass_id, reservation_id, vehicle_id, vehicle_code, start_hub, 'ENDED',
       started_at - interval '2 seconds', started_at, started_at + minutes * interval '1 minute',
       end_hub, overtime_cents
from demo_past_trip
on conflict do nothing;

-- Payments: each purchase charged the price and the deposit together (BR3); each overtime charged
-- at the end of its trip, with trip 5's card declined; each deposit refunded with the key the
-- refund job uses, so the ledger answers for it.
insert into payment (id, pass_id, kind, amount_cents, status, provider_ref, idempotency_key, created_at)
select md5('riaride-demo:purchase:' || s.tag || ':' || s.i)::uuid, s.pass_id, 'PURCHASE',
       p.price_cents + p.deposit_cents, 'SUCCEEDED',
       'pi_demo_' || left(md5('riaride-demo:purchase-ref:' || s.tag || ':' || s.i), 24),
       md5('riaride-demo:purchase-key:' || s.tag || ':' || s.i)::uuid::text,
       (s.check_in + time '08:30') at time zone 'Europe/Lisbon'
from demo_past_stay s join pass_price p on p.pass_type = s.pass_type
on conflict do nothing;

insert into payment (id, pass_id, kind, amount_cents, status, provider_ref, idempotency_key, created_at)
select md5('riaride-demo:overtime:' || tag || ':' || k)::uuid, pass_id, 'OVERTIME', overtime_cents,
       case when k = 5 then 'FAILED' else 'SUCCEEDED' end,
       case when k = 5 then null else 'pi_demo_' || left(md5('riaride-demo:overtime-ref:' || tag || ':' || k), 24) end,
       'trip-' || trip_id || ':overtime',
       started_at + minutes * interval '1 minute' + interval '1 minute'
from demo_past_trip
where overtime_cents > 0
on conflict do nothing;

insert into payment (id, pass_id, kind, amount_cents, status, provider_ref, idempotency_key, created_at)
select md5('riaride-demo:deposit:' || s.tag || ':' || s.i)::uuid, s.pass_id, 'DEPOSIT_REFUND',
       case when s.i = 13 then p.deposit_cents else p.deposit_refunded_cents end,
       case when s.i = 13 then 'FAILED' else 'SUCCEEDED' end,
       case when s.i = 13 then null else 're_demo_' || left(md5('riaride-demo:deposit-ref:' || s.tag || ':' || s.i), 24) end,
       'pass-' || s.pass_id || ':deposit',
       p.deposit_refund_requested_at
from demo_past_stay s join pass p on p.id = s.pass_id
on conflict do nothing;

drop table demo_past_trip;
drop table demo_past_stay;
drop table demo_period;

-- guest.demo's stay pass at Marés Praia, bought and activated yesterday, valid until the end of the
-- stay (BR2, BR9), with its deposit held. Two trips yesterday: a short one to Farol da Ria and one
-- back that went 20 minutes past the 3 hours, whose two blocks (4.00 EUR) were charged (RIA-118).
insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents, deposit_status,
                  activated_at, expires_at, stay_ends_at, created_at)
select md5('riaride-demo:pass:guest.demo')::uuid, '0b05babb-f6a4-583d-9ce9-7c22931f7de9', 'STAY', 'ACTIVE',
       p.price_cents, p.deposit_cents, 'HELD',
       (d.yesterday + time '10:00') at time zone 'Europe/Lisbon',
       ((s.check_out + 1)::timestamp at time zone 'Europe/Lisbon'),
       ((s.check_out + 1)::timestamp at time zone 'Europe/Lisbon'),
       (d.yesterday + time '09:40') at time zone 'Europe/Lisbon'
from pass_price p
cross join (select (now() at time zone 'Europe/Lisbon')::date - 1 as yesterday) d
join stay s on s.id = '256f122b-670b-5868-85ea-8b773dfb260c'
where p.pass_type = 'STAY'
on conflict do nothing;

-- The pass lasts as long as the stay, which may have been extended above (BR2, BR9).
update pass p set expires_at = e.ends_at, stay_ends_at = e.ends_at
from (select ((check_out + 1)::timestamp at time zone 'Europe/Lisbon') as ends_at
      from stay where id = '256f122b-670b-5868-85ea-8b773dfb260c') e
where p.id = md5('riaride-demo:pass:guest.demo')::uuid and p.status = 'ACTIVE'
  and p.stay_ends_at < e.ends_at;

insert into reservation (id, pass_id, vehicle_id, vehicle_code, hub_id, status, created_at, expires_at)
select md5('riaride-demo:reservation:guest.demo:' || t.n)::uuid, md5('riaride-demo:pass:guest.demo')::uuid,
       v.id, v.code, t.start_hub, 'USED', t.started_at - interval '3 minutes', t.started_at + interval '12 minutes'
from (values (1, 'EB-105', '3249f7af-8922-558b-be13-7de56e9b83d4'::uuid, time '10:00'),
             (2, 'EB-112', 'ffe00f04-7df3-5623-ad22-945760eec5f0'::uuid, time '14:00'))
         as x(n, code, start_hub, at)
cross join lateral (
    select x.n, x.start_hub,
           (((now() at time zone 'Europe/Lisbon')::date - 1) + x.at) at time zone 'Europe/Lisbon'
               as started_at) t
join vehicle v on v.code = x.code
on conflict do nothing;

insert into trip (id, guest_id, pass_id, reservation_id, vehicle_id, vehicle_code, hub_id, status,
                  requested_at, started_at, ended_at, end_hub_id, overtime_cents)
select md5('riaride-demo:trip:guest.demo:' || r.n)::uuid, '0b05babb-f6a4-583d-9ce9-7c22931f7de9',
       r.pass_id, r.id, r.vehicle_id, r.vehicle_code, r.hub_id, 'ENDED',
       r.created_at + interval '3 minutes' - interval '2 seconds', r.created_at + interval '3 minutes',
       r.created_at + interval '3 minutes' + r.minutes * interval '1 minute', r.end_hub,
       greatest(0, ceil((r.minutes - 180) / 15.0))::bigint * 200
from (select rs.*, x.n, x.minutes, x.end_hub
      from (values (1, 50, 'ffe00f04-7df3-5623-ad22-945760eec5f0'::uuid),
                   (2, 200, '3249f7af-8922-558b-be13-7de56e9b83d4'::uuid)) as x(n, minutes, end_hub)
      join reservation rs on rs.id = md5('riaride-demo:reservation:guest.demo:' || x.n)::uuid) r
on conflict do nothing;

insert into payment (id, pass_id, kind, amount_cents, status, provider_ref, idempotency_key, created_at)
select md5('riaride-demo:purchase:guest.demo')::uuid, p.id, 'PURCHASE', p.price_cents + p.deposit_cents,
       'SUCCEEDED', 'pi_demo_' || left(md5('riaride-demo:purchase-ref:guest.demo'), 24),
       md5('riaride-demo:purchase-key:guest.demo')::uuid::text, p.created_at
from pass p where p.id = md5('riaride-demo:pass:guest.demo')::uuid
on conflict do nothing;

insert into payment (id, pass_id, kind, amount_cents, status, provider_ref, idempotency_key, created_at)
select md5('riaride-demo:overtime:guest.demo')::uuid, t.pass_id, 'OVERTIME', t.overtime_cents, 'SUCCEEDED',
       'pi_demo_' || left(md5('riaride-demo:overtime-ref:guest.demo'), 24),
       'trip-' || t.id || ':overtime', t.ended_at + interval '1 minute'
from trip t
where t.id = md5('riaride-demo:trip:guest.demo:2')::uuid
on conflict do nothing;
