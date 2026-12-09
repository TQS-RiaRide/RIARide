import { HOTELS } from './hotels';
import type {
  Account,
  Hub,
  Kpis,
  PassPrice,
  Stay,
  TechMetrics,
  Technician,
  Ticket,
  Trip,
  Vehicle,
} from './types';

// Synthetic Vila Ria for the demo adapter. Every name is fictional (Grupo Hoteleiro Marés,
// RodaLeve); the hotel ids match the backend's seed (V1 migration).

export { HOTELS };

export const DEMO_HUBS: Hub[] = [
  hub('h-centro', 'Marés Centro', 'HOTEL', 'Marés Centro', 40.6413, -8.6537, 12),
  hub('h-praia', 'Marés Praia', 'HOTEL', 'Marés Praia', 40.6434, -8.7466, 10),
  hub('h-salinas', 'Marés Salinas', 'HOTEL', 'Marés Salinas', 40.6331, -8.6655, 8),
  hub('h-historico', 'Centro Histórico', 'TOURIST_SPOT', null, 40.6405, -8.6538, 8),
  hub('h-farol', 'Farol da Barra', 'TOURIST_SPOT', null, 40.6426, -8.7485, 6),
];

function hub(
  id: string,
  name: string,
  kind: Hub['kind'],
  hotel: string | null,
  latitude: number,
  longitude: number,
  capacity: number,
): Hub {
  return {
    id,
    name,
    kind,
    hotel,
    latitude,
    longitude,
    capacity,
    dockedBikes: 0,
    freeSlots: capacity,
  };
}

const FLEET: Array<[string, string | null, Vehicle['status'], number | null]> = [
  ['EB-101', 'h-centro', 'AVAILABLE', 92],
  ['EB-102', 'h-centro', 'AVAILABLE', 81],
  ['EB-103', 'h-centro', 'AVAILABLE', 77],
  ['EB-104', 'h-centro', 'AVAILABLE', 66],
  ['EB-105', 'h-centro', 'AVAILABLE', 58],
  ['EB-106', 'h-centro', 'AVAILABLE', 49],
  ['EB-107', 'h-centro', 'RESERVED', 88],
  ['EB-108', 'h-centro', 'AVAILABLE', 71],
  ['EB-109', 'h-centro', 'AVAILABLE', 64],
  ['EB-110', 'h-centro', 'AVAILABLE', 35],
  ['EB-111', 'h-centro', 'AVAILABLE', 27],
  ['EB-233', 'h-centro', 'MAINTENANCE', 54],
  ['EB-401', 'h-praia', 'AVAILABLE', 86],
  ['EB-388', 'h-praia', 'AVAILABLE', 54],
  ['EB-372', 'h-praia', 'AVAILABLE', 14],
  ['EB-118', 'h-praia', 'MAINTENANCE', 62],
  ['EB-405', 'h-praia', 'AVAILABLE', 73],
  ['EB-409', 'h-praia', 'RESERVED', 91],
  ['EB-412', 'h-praia', 'AVAILABLE', 45],
  ['EB-611', 'h-salinas', 'AVAILABLE', 72],
  ['EB-514', null, 'IN_USE', 61],
  ['EB-602', 'h-historico', 'MAINTENANCE', 44],
  ['EB-520', 'h-historico', 'AVAILABLE', 83],
  ['EB-521', 'h-historico', 'AVAILABLE', 19],
  ['EB-522', 'h-historico', 'AVAILABLE', 68],
  ['EB-523', 'h-historico', 'AVAILABLE', 52],
  ['EB-701', 'h-farol', 'AVAILABLE', 95],
  ['EB-702', 'h-farol', 'AVAILABLE', 40],
  ['EB-099', null, 'RETIRED', null],
];

export function demoVehicles(): Vehicle[] {
  return FLEET.map(([code, hubId, status, batteryPct], index) => ({
    id: `v-${index + 1}`,
    code,
    type: 'E_BIKE',
    status,
    hubId,
    batteryPct,
  }));
}

function hoursFrom(now: number, hours: number): string {
  return new Date(now + hours * 3_600_000).toISOString();
}

// The base prices the platform is seeded with (V4 migration, BR3), until a manager changes them
// (RIA-121).
export const DEMO_PASS_PRICES: readonly PassPrice[] = [
  { passType: 'ONE_DAY', priceCents: 1000, depositCents: 5000, currency: 'EUR' },
  { passType: 'THREE_DAY', priceCents: 2500, depositCents: 5000, currency: 'EUR' },
  { passType: 'STAY', priceCents: 4000, depositCents: 5000, currency: 'EUR' },
];

// Suggested routes the hotel group published (RIA-115): each comes back to the hotel it starts at.
export const DEMO_ROUTES: readonly { id: string; name: string; hubIds: string[] }[] = [
  { id: 'r-praia-farol', name: 'Farol ao fim da tarde', hubIds: ['h-praia', 'h-farol', 'h-praia'] },
  {
    id: 'r-centro-historico',
    name: 'Centro e salinas',
    hubIds: ['h-centro', 'h-historico', 'h-salinas', 'h-centro'],
  },
];

// RodaLeve's technicians in the demo (RIA-93). The first is the demo technician persona, so the
// tickets assigned to her are the ones she sees when she logs in.
export const DEMO_TECHNICIAN_ID = 'technician';

export const DEMO_TECHNICIANS: readonly Technician[] = [
  { id: 'tech-tiago', name: 'Tiago Reis' },
  { id: DEMO_TECHNICIAN_ID, name: 'Sara Lopes' },
];

// The accounts the demo admin manages (RIA-113). The persona ids are their account ids, so the
// admin finds their own account and cannot lock themself out.
export function demoAccounts(): Account[] {
  return [
    account('admin', 'admin.riaride', 'Ana Teixeira', 'admin@riaride.test', ['ADMIN']),
    account('operator', 'rui.matos', 'Rui Matos', 'rui@rodaleve.test', ['OPERATOR']),
    account('technician', 'sara.lopes', 'Sara Lopes', 'sara@rodaleve.test', ['TECHNICIAN']),
    account('tech-tiago', 'tiago.reis', 'Tiago Reis', 'tiago@rodaleve.test', ['TECHNICIAN']),
    account('manager', 'ana.ribeiro', 'Ana Ribeiro', 'ana@mares.test', ['HOTEL_MANAGER']),
    account('guest', 'sophie.laurent', 'Sophie Laurent', 'sophie@example.test', ['GUEST']),
  ];
}

function account(
  id: string,
  username: string,
  name: string,
  email: string,
  roles: Account['roles'],
): Account {
  return { id, username, name, email, active: true, roles };
}

export function demoTickets(now: number): Ticket[] {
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

function ticket(
  id: string,
  vehicleCode: string,
  description: string,
  openedAt: string,
  slaDueAt: string,
): Ticket {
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

export function demoTrips(now: number): Trip[] {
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

export function demoStays(now: number): Stay[] {
  const day = (offset: number) => new Date(now + offset * 86_400_000).toISOString().slice(0, 10);
  return [
    stay('s-1', HOTELS[1].id, 'Sophie Laurent', 'Q7K4MPRA', day(-1), day(3)),
    stay('s-2', HOTELS[1].id, 'Tomás Ferreira', 'T2M9XHWB', day(0), day(2)),
    stay('s-3', HOTELS[0].id, 'Lena Fischer', 'C8H3TNVE', day(-2), day(1)),
  ];
}

function stay(
  id: string,
  hotelId: string,
  guestName: string,
  stayCode: string,
  checkIn: string,
  checkOut: string,
): Stay {
  return { id, hotelId, guestName, stayCode, checkIn, checkOut, status: 'ACTIVE' };
}

export const DEMO_KPIS: Kpis = {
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

export const DEMO_TECH_METRICS: TechMetrics = {
  apiP95Ms: 182,
  errorRatePct: 0.3,
  telemetryLagSeconds: 1.4,
};
