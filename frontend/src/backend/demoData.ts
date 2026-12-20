import type { ApiBody } from './api';
import { HOTELS } from './hotels';
import { parseKpis } from './parse';
import type { Kpis } from './types';

// Synthetic Vila Ria for the demo adapter. Every name is fictional (Grupo Hoteleiro Marés,
// RodaLeve); the hotel ids match the backend's seed (V1 migration).
//
// Each fixture is an API response body typed by its OpenAPI schema (api.ts, RIA-1107), and the demo
// adapter reads it through the same parsers as the live one, so the demo data cannot drift from
// the API without failing the type check or the parsers. The values a rule would compute (which
// bike is bookable, the free slots of a hub) are written out here, not computed in the browser.

export { HOTELS };

type Bike = [
  code: string,
  hubId: string | null,
  status: NonNullable<ApiBody<'VehicleResponse'>['status']>,
  batteryPct: number | null,
  bookable: boolean,
];

const FLEET: readonly Bike[] = [
  ['EB-101', 'h-centro', 'AVAILABLE', 92, true],
  ['EB-102', 'h-centro', 'AVAILABLE', 81, true],
  ['EB-103', 'h-centro', 'AVAILABLE', 77, true],
  ['EB-104', 'h-centro', 'AVAILABLE', 66, true],
  ['EB-105', 'h-centro', 'AVAILABLE', 58, true],
  ['EB-106', 'h-centro', 'AVAILABLE', 49, true],
  ['EB-107', 'h-centro', 'RESERVED', 88, false],
  ['EB-108', 'h-centro', 'AVAILABLE', 71, true],
  ['EB-109', 'h-centro', 'AVAILABLE', 64, true],
  ['EB-110', 'h-centro', 'AVAILABLE', 35, true],
  ['EB-111', 'h-centro', 'AVAILABLE', 27, true],
  ['EB-233', 'h-centro', 'MAINTENANCE', 54, false],
  ['EB-401', 'h-praia', 'AVAILABLE', 86, true],
  ['EB-388', 'h-praia', 'AVAILABLE', 54, true],
  ['EB-372', 'h-praia', 'AVAILABLE', 14, false],
  ['EB-118', 'h-praia', 'MAINTENANCE', 62, false],
  ['EB-405', 'h-praia', 'AVAILABLE', 73, true],
  ['EB-409', 'h-praia', 'RESERVED', 91, false],
  ['EB-412', 'h-praia', 'AVAILABLE', 45, true],
  ['EB-611', 'h-salinas', 'AVAILABLE', 72, true],
  ['EB-514', null, 'IN_USE', 61, false],
  ['EB-602', 'h-historico', 'MAINTENANCE', 44, false],
  ['EB-520', 'h-historico', 'AVAILABLE', 83, true],
  ['EB-521', 'h-historico', 'AVAILABLE', 19, false],
  ['EB-522', 'h-historico', 'AVAILABLE', 68, true],
  ['EB-523', 'h-historico', 'AVAILABLE', 52, true],
  ['EB-701', 'h-farol', 'AVAILABLE', 95, true],
  ['EB-702', 'h-farol', 'AVAILABLE', 40, true],
  ['EB-099', null, 'RETIRED', null, false],
];

const DEMO_SCOOTER_CODES = new Set(['EB-111', 'EB-412', 'EB-702']);

/** The vehicles, as the fleet's vehicle responses. */
export function demoVehicles(): ApiBody<'VehicleResponse'>[] {
  return FLEET.map(([code, hubId, status, batteryPct], index) => ({
    id: `v-${index + 1}`,
    code,
    type: DEMO_SCOOTER_CODES.has(code) ? 'E_SCOOTER' : 'E_BIKE',
    status,
    ...(hubId ? { hubId } : {}),
    ...(batteryPct === null ? {} : { batteryPct }),
  }));
}

/** Whether each bike can be booked, as the API answers it (BR12 is the backend's). */
export function demoBookable(): Map<string, boolean> {
  return new Map(FLEET.map(([code, , , , bookable]) => [code, bookable]));
}

function hub(
  id: string,
  name: string,
  kind: 'HOTEL' | 'TOURIST_SPOT',
  latitude: number,
  longitude: number,
  capacity: number,
): ApiBody<'HubResponse'> {
  const dockedBikes = FLEET.filter(
    ([, hubId, status]) => hubId === id && status !== 'IN_USE' && status !== 'RETIRED',
  ).length;
  return {
    id,
    name,
    kind,
    ...(kind === 'HOTEL' ? { hotel: name } : {}),
    latitude,
    longitude,
    capacity,
    dockedBikes,
    freeSlots: capacity - dockedBikes,
  };
}

export const DEMO_HUBS: readonly ApiBody<'HubResponse'>[] = [
  hub('h-centro', 'Marés Centro', 'HOTEL', 40.6413, -8.6537, 12),
  hub('h-praia', 'Marés Praia', 'HOTEL', 40.6434, -8.7466, 10),
  hub('h-salinas', 'Marés Salinas', 'HOTEL', 40.6331, -8.6655, 8),
  hub('h-historico', 'Centro Histórico', 'TOURIST_SPOT', 40.6405, -8.6538, 8),
  hub('h-farol', 'Farol da Barra', 'TOURIST_SPOT', 40.6426, -8.7485, 6),
];

function hoursFrom(now: number, hours: number): string {
  return new Date(now + hours * 3_600_000).toISOString();
}

// The base prices the platform is seeded with (V4 migration, BR3), until a manager changes them
// (RIA-121).
export const DEMO_PASS_PRICES: readonly ApiBody<'PassPriceResponse'>[] = [
  { passType: 'ONE_DAY', priceCents: 1000, depositCents: 5000, currency: 'EUR' },
  { passType: 'THREE_DAY', priceCents: 2500, depositCents: 5000, currency: 'EUR' },
  { passType: 'STAY', priceCents: 4000, depositCents: 5000, currency: 'EUR' },
];

// Suggested routes the hotel group published (RIA-115): each comes back to the hotel it starts at.
export function demoRoutes(now: number): ApiBody<'RouteResponse'>[] {
  const publishedAt = new Date(now).toISOString();
  return [
    {
      id: 'r-praia-farol',
      name: 'Farol ao fim da tarde',
      hotelId: HOTELS[1].id,
      publishedAt,
      stops: [
        { hubId: 'h-praia', name: 'Marés Praia' },
        { hubId: 'h-farol', name: 'Farol da Barra' },
        { hubId: 'h-praia', name: 'Marés Praia' },
      ],
      bookableBikesAtStart: 4,
    },
    {
      id: 'r-centro-historico',
      name: 'Centro e salinas',
      hotelId: HOTELS[0].id,
      publishedAt,
      stops: [
        { hubId: 'h-centro', name: 'Marés Centro' },
        { hubId: 'h-historico', name: 'Centro Histórico' },
        { hubId: 'h-salinas', name: 'Marés Salinas' },
        { hubId: 'h-centro', name: 'Marés Centro' },
      ],
      bookableBikesAtStart: 10,
    },
  ];
}

// RodaLeve's technicians in the demo (RIA-93). The second is the demo technician persona, so the
// tickets assigned to her are the ones she sees when she logs in.
export const DEMO_TECHNICIAN_ID = 'technician';

export const DEMO_TECHNICIANS: readonly ApiBody<'TechnicianResponse'>[] = [
  { id: 'tech-tiago', name: 'Tiago Reis' },
  { id: DEMO_TECHNICIAN_ID, name: 'Sara Lopes' },
];

function account(
  id: string,
  username: string,
  name: string,
  email: string,
  roles: NonNullable<ApiBody<'AccountResponse'>['roles']>,
): ApiBody<'AccountResponse'> {
  return { id, username, name, email, active: true, roles };
}

// The accounts the demo admin manages (RIA-113). The persona ids are their account ids, so the
// admin finds their own account and cannot lock themself out.
export function demoAccounts(): ApiBody<'AccountResponse'>[] {
  return [
    account('admin', 'admin.riaride', 'Ana Teixeira', 'admin@riaride.test', ['ADMIN']),
    account('operator', 'rui.matos', 'Rui Matos', 'rui@rodaleve.test', ['OPERATOR']),
    account('technician', 'sara.lopes', 'Sara Lopes', 'sara@rodaleve.test', ['TECHNICIAN']),
    account('tech-tiago', 'tiago.reis', 'Tiago Reis', 'tiago@rodaleve.test', ['TECHNICIAN']),
    account('manager', 'ana.ribeiro', 'Ana Ribeiro', 'ana@mares.test', ['HOTEL_MANAGER']),
    account('guest', 'sophie.laurent', 'Sophie Laurent', 'sophie@example.test', ['GUEST']),
  ];
}

function ticket(
  id: string,
  vehicleCode: string,
  description: string,
  openedAt: string,
  slaDueAt: string,
): ApiBody<'AssignedTicketResponse'> {
  return {
    id,
    vehicleCode,
    status: 'OPEN',
    description,
    openedAt,
    slaDueAt,
    vehicleStatus: 'MAINTENANCE',
    maintenancePending: false,
    outOfSla: false,
  };
}

/** The open tickets, nearest deadline first, as the API lists them. */
export function demoTickets(now: number): ApiBody<'AssignedTicketResponse'>[] {
  return [
    ticket(
      't-1',
      'EB-602',
      'Rear brake does not hold.',
      hoursFrom(now, -20.8),
      hoursFrom(now, 3.2),
    ),
    ticket('t-2', 'EB-118', 'Flat front tyre.', hoursFrom(now, -4.3), hoursFrom(now, 19.7)),
    ticket(
      't-3',
      'EB-233',
      'Rear light does not turn on.',
      hoursFrom(now, -1.9),
      hoursFrom(now, 22.1),
    ),
  ];
}

export function demoTrips(now: number): ApiBody<'TripResponse'>[] {
  return [
    {
      id: 'trip-past-1',
      status: 'ENDED',
      vehicleCode: 'EB-405',
      requestedAt: hoursFrom(now, -26.2),
      startedAt: hoursFrom(now, -26.2),
      endedAt: hoursFrom(now, -25.4),
      endHubId: 'h-historico',
    },
    {
      id: 'trip-past-2',
      status: 'ENDED',
      vehicleCode: 'EB-520',
      requestedAt: hoursFrom(now, -23),
      startedAt: hoursFrom(now, -23),
      endedAt: hoursFrom(now, -21.6),
      endHubId: 'h-praia',
    },
  ];
}

function stay(
  id: string,
  hotelId: string,
  guestName: string,
  stayCode: string,
  checkIn: string,
  checkOut: string,
): ApiBody<'StayResponse'> {
  return { id, hotelId, guestName, stayCode, checkIn, checkOut, status: 'ACTIVE' };
}

export function demoStays(now: number): ApiBody<'StayResponse'>[] {
  const day = (offset: number) => new Date(now + offset * 86_400_000).toISOString().slice(0, 10);
  return [
    stay('s-1', HOTELS[1].id, 'Sophie Laurent', 'Q7K4MPRA', day(-1), day(3)),
    stay('s-2', HOTELS[1].id, 'Tomás Ferreira', 'T2M9XHWB', day(0), day(2)),
    stay('s-3', HOTELS[0].id, 'Lena Fischer', 'C8H3TNVE', day(-2), day(1)),
  ];
}

const KPIS: ApiBody<'KpiResponse'> = {
  month: '2026-10',
  hotels: [
    {
      hotelId: HOTELS[0].id,
      hotelName: 'Marés Centro',
      trips: 1804,
      utilizationPct: 38,
      availabilityPct: 97.4,
      tripsPerDay: 58.2,
      avgHoursToRepair: 14,
    },
    {
      hotelId: HOTELS[1].id,
      hotelName: 'Marés Praia',
      trips: 1271,
      utilizationPct: 31.5,
      availabilityPct: 96.1,
      tripsPerDay: 41,
      avgHoursToRepair: 11.5,
    },
    {
      hotelId: HOTELS[2].id,
      hotelName: 'Marés Salinas',
      trips: 601,
      utilizationPct: 22.3,
      availabilityPct: 89.1,
      tripsPerDay: 19.4,
      avgHoursToRepair: 26,
    },
  ],
};

export const DEMO_KPIS: Kpis = parseKpis(KPIS);

export const DEMO_TECH_METRICS: ApiBody<'TechMetrics'> = {
  apiP95Ms: 182,
  errorRatePct: 0.3,
  telemetryLagSeconds: 1.4,
};
