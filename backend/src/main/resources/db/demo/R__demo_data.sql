-- Representative demo data (RIA-124), loaded only with the Spring profile `demo`
-- (application-demo.yml adds classpath:db/demo to the Flyway locations). Synthetic and fictional:
-- Vila Ria, the Marés hotels and RodaLeve are invented, and so are every name and stay code.
--
-- A repeatable migration: Flyway applies it after the versioned ones, and again whenever this file
-- changes. Every insert skips rows that already exist, so applying it again adds only what is new.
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
insert into vehicle (id, code, type, status, hub_id, battery_pct, deactivated_by_operator) values
    ('39675f11-49b0-5ff4-84c8-7825f9b5ea12', 'EB-101', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 92, false),
    ('c43938be-9d64-55f5-874f-c79c1c6b7152', 'EB-106', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 21, false),
    ('05b3ead0-b73e-5b72-ba91-5429b6de52e2', 'EB-111', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 12, false),
    ('d18de0be-9e5d-5a27-b1c9-2ec279f79ac1', 'EB-102', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 78, false),
    ('189dc3b5-d1cb-5139-b5bd-f17b0211f5f9', 'EB-107', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 19, false),
    ('b4eaddcf-38bb-5b3a-81d7-ee4fa787589b', 'EB-112', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 99, false),
    ('9225b07f-939f-51fe-9649-e32590dca82f', 'EB-103', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 64, false),
    ('29954331-59b7-5352-aa28-39ea0b99e338', 'EB-108', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 88, false),
    ('e1dc0903-905b-5b98-86f0-32a78440ca81', 'EB-104', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 45, false),
    ('e3ac5e44-cf17-5484-92c8-a7519de49591', 'EB-109', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 70, false),
    ('42d2bd0a-8108-5a8d-a140-843f6faf2769', 'EB-105', 'E_BIKE', 'AVAILABLE', 'ffe00f04-7df3-5623-ad22-945760eec5f0', 30, false),
    ('1513ddcc-c32f-59e9-b1db-d4f7ff3ab4e3', 'EB-110', 'E_BIKE', 'AVAILABLE', 'ffe00f04-7df3-5623-ad22-945760eec5f0', 55, false),
    ('16e1dd0f-44fc-5e00-a139-9ff70aea00c5', 'EB-113', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 84, false),
    ('c983da9d-9550-5c95-a085-1e4df1b4f67b', 'EB-114', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 67, false),
    ('ac4e9dae-7321-5534-b1b3-0ae9bfd8ae8e', 'EB-115', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 95, false),
    ('3c6b3573-6dc8-5007-8615-ff60d529bee1', 'EB-116', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 40, false),
    ('5e78d103-c685-5a81-8052-f9b21fc63ee9', 'EB-117', 'E_BIKE', 'AVAILABLE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 18, false),
    ('42b3d452-a328-5538-b040-7fba196e2f8a', 'EB-118', 'E_BIKE', 'MAINTENANCE', 'ded64655-0ca3-5c5c-9dd8-c641407a63c5', 73, false),
    ('038a91e7-fad8-56d2-8411-525274f1e7dc', 'EB-119', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 90, false),
    ('b0d55c4c-c62f-5a49-b6ee-1c5065f95875', 'EB-120', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 58, false),
    ('82d1c0bc-768f-5260-a41f-eca5574f5199', 'EB-121', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 33, false),
    ('198467af-50e6-59f9-827b-6cbdef341e9e', 'EB-122', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 81, false),
    ('641393db-1896-580f-ad2c-b2b13b4c035c', 'EB-123', 'E_BIKE', 'AVAILABLE', '3249f7af-8922-558b-be13-7de56e9b83d4', 26, false),
    ('46b86689-f669-5608-923a-9ed4066969db', 'EB-124', 'E_BIKE', 'MAINTENANCE', '3249f7af-8922-558b-be13-7de56e9b83d4', 62, false),
    ('4684eea8-d970-5308-b4d9-8ca266af0c82', 'EB-125', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 77, false),
    ('eaf15555-5881-5ad4-ac99-f05c1e4dbd41', 'EB-126', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 49, false),
    ('1aaf7c72-b52d-507d-8116-30d431ef2713', 'EB-127', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 91, false),
    ('b252803e-57c0-5668-9ede-cea349f96034', 'EB-128', 'E_BIKE', 'AVAILABLE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 15, false),
    ('747edc8e-1fa5-5e03-bc29-b784a03c61d9', 'EB-129', 'E_BIKE', 'MAINTENANCE', 'b4739d07-b5ff-5a7d-8f4f-2b8ee06ae7fe', 80, true),
    ('f5d8034d-335c-5ad1-a4ba-4b3b257c0db1', 'EB-130', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 86, false),
    ('567fe3a6-7645-572f-8474-1f4dc070e6c3', 'EB-131', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 52, false),
    ('308774d8-0eae-5b61-be04-53d2baa3ed8e', 'EB-132', 'E_BIKE', 'AVAILABLE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 68, false),
    ('e3d87f9d-91ee-5a3d-a6a2-e9b9b9c3209d', 'EB-133', 'E_BIKE', 'MAINTENANCE', 'a2ff5b85-17ec-5a42-b41f-b28472ce98e9', 57, false),
    ('cf543fb7-e810-5f0c-b7b0-77bf9df00870', 'EB-134', 'E_BIKE', 'AVAILABLE', 'ffe00f04-7df3-5623-ad22-945760eec5f0', 74, false),
    ('82907741-7c2b-584c-b5f7-6a209408dd4f', 'EB-135', 'E_BIKE', 'AVAILABLE', 'ffe00f04-7df3-5623-ad22-945760eec5f0', 22, false),
    ('b4b87608-7454-549f-8b52-1d3bedb25904', 'EB-136', 'E_BIKE', 'AVAILABLE', '9d167da8-b70c-52fd-9bf1-e93b581f6a95', 93, false),
    ('c0269d29-3745-5744-9a16-bd9eeaa05dc6', 'EB-137', 'E_BIKE', 'AVAILABLE', '9d167da8-b70c-52fd-9bf1-e93b581f6a95', 61, false),
    ('2124509f-7f77-5769-afab-ad79aa247a86', 'EB-138', 'E_BIKE', 'AVAILABLE', '9d167da8-b70c-52fd-9bf1-e93b581f6a95', 47, false),
    ('cd844e5f-7a07-5dca-bc91-e2088575708c', 'EB-139', 'E_BIKE', 'AVAILABLE', 'f3d87655-7120-5c90-9cf7-bac3066fbe62', 35, false),
    ('be6f29d9-1b43-5dca-a207-506fab5215a2', 'EB-140', 'E_BIKE', 'AVAILABLE', 'e0157338-c6df-56c5-8def-cf005eb0c803', 88, false),
    ('644bec73-d0da-5425-b27f-c43af4d95655', 'EB-141', 'E_BIKE', 'AVAILABLE', 'e0157338-c6df-56c5-8def-cf005eb0c803', 71, false),
    ('fa0d0114-97b0-5a3e-a6db-82d522c0b255', 'EB-142', 'E_BIKE', 'AVAILABLE', 'e0157338-c6df-56c5-8def-cf005eb0c803', 64, false),
    ('feb1ceef-839e-5246-9e9b-ece87b662937', 'EB-143', 'E_BIKE', 'AVAILABLE', 'e0157338-c6df-56c5-8def-cf005eb0c803', 97, false),
    ('6bf01baf-f4c3-52a6-8766-05b38a4eeb03', 'EB-144', 'E_BIKE', 'RETIRED', null, null, false),
    ('2ec0f78d-4b35-5253-aec8-a39367966657', 'EB-145', 'E_BIKE', 'RETIRED', null, null, false)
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
-- up during a demo; DMCENTR6 has ended.
insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status) values
    ('256f122b-670b-5868-85ea-8b773dfb260c', '00000000-0000-0000-0000-000000000002', 'Tomás Ferreira', 'DMGUEST5', current_date + -1, current_date + 3, 'ACTIVE'),
    ('6eebacb0-979a-5388-9b71-b37c208d0142', '00000000-0000-0000-0000-000000000001', 'Sophie Laurent', 'DMCENTR2', current_date + 0, current_date + 4, 'ACTIVE'),
    ('6e0dafbe-eb10-5f02-8e8f-f96e0635b752', '00000000-0000-0000-0000-000000000002', 'Lena Fischer', 'DMPRAYA3', current_date + -2, current_date + 2, 'ACTIVE'),
    ('6c779d2e-854f-50ce-8e33-e9c89a4584b7', '00000000-0000-0000-0000-000000000003', 'Rita Almeida', 'DMSALNS4', current_date + 0, current_date + 2, 'ACTIVE'),
    ('08cfcc2f-301d-5356-8eb6-98baa793cf01', '00000000-0000-0000-0000-000000000001', 'Hans Becker', 'DMCENTR6', current_date + -10, current_date + -6, 'CHECKED_OUT')
on conflict do nothing;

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

insert into route_stop (route_id, position, hub_id) values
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
on conflict do nothing;
