import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { requirement } from '../test/xray';
import type { Backend } from './Backend';
import { createLiveBackend, isActiveTrip } from './liveBackend';
import { InvalidResponseError } from './parse';
import { NetworkError, ProblemError } from './problem';
import { createRegistryStore, type RegistryStore } from './registry';
import type { Hub, Trip } from './types';

type Route = (init: RequestInit) => Response;

const HUB: Hub = {
  id: 'h-farol',
  name: 'Farol da Barra',
  kind: 'TOURIST_SPOT',
  hotel: null,
  latitude: 40.64,
  longitude: -8.74,
  capacity: 3,
  dockedBikes: 0,
  freeSlots: 3,
};

const PASS = {
  id: 'p-1',
  passType: 'ONE_DAY',
  status: 'INACTIVE',
  priceCents: 1000,
  depositCents: 5000,
  currency: 'EUR',
};

function trip(id: string, status: Trip['status'] = 'STARTING') {
  return { id, status, vehicleCode: 'EB-101', requestedAt: '2026-11-25T10:00:00Z' };
}

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function problem(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

let routes: Map<string, Route>;
let fetchImpl: ReturnType<typeof vi.fn<typeof fetch>>;
let registry: RegistryStore;
let backend: Backend;
const getToken = vi.fn(() => Promise.resolve('guest-token'));

function route(method: string, path: string, answer: Route | Response) {
  routes.set(`${method} ${path}`, typeof answer === 'function' ? answer : () => answer.clone());
}

function requestTo(method: string, path: string): RequestInit {
  const call = fetchImpl.mock.calls.find(
    ([url, init]) => url === path && (init?.method ?? 'GET') === method,
  );
  if (!call?.[1]) throw new Error(`No ${method} ${path} was sent`);
  return call[1];
}

beforeEach(() => {
  routes = new Map();
  fetchImpl = vi.fn<typeof fetch>((input, init) => {
    const key = `${init?.method ?? 'GET'} ${String(input)}`;
    const answer = routes.get(key);
    return Promise.resolve(
      answer ? answer(init ?? {}) : problem(404, { title: `No route for ${key}` }),
    );
  });
  registry = createRegistryStore(() => 'guest-a');
  backend = createLiveBackend({ getToken, registry, fetchImpl });
});

afterEach(() => {
  window.localStorage.clear();
  getToken.mockClear();
});

describe('live backend: requests', () => {
  it('sends the bearer token on authenticated calls', async () => {
    route('GET', '/api/v1/trips/trip-1', json(trip('trip-1')));

    await backend.trip('trip-1');

    expect(requestTo('GET', '/api/v1/trips/trip-1').headers).toMatchObject({
      Authorization: 'Bearer guest-token',
    });
  });

  it('signs up a guest anonymously', async () => {
    route('POST', '/api/v1/guests', new Response(null, { status: 201 }));

    await backend.signUpGuest({
      email: 'ana@example.test',
      password: 'synthetic-only',
      stayCode: 'PRAIA-7K4Q',
      locale: 'pt',
    });

    expect(getToken).not.toHaveBeenCalled();
    expect(requestTo('POST', '/api/v1/guests').headers).not.toHaveProperty('Authorization');
  });

  it('encodes ids in the path', async () => {
    route('GET', '/api/v1/trips/a%2Fb', json(trip('a/b')));

    expect((await backend.trip('a/b')).id).toBe('a/b');
  });

  it('reports the mode', () => {
    expect(backend.mode).toBe('live');
  });

  it("reads last month's service KPIs per hotel (RIA-122)", async () => {
    const salinas = {
      hotelId: '00000000-0000-0000-0000-000000000003',
      hotelName: 'Marés Salinas',
      trips: 62,
      utilizationPct: 4.2,
      availabilityPct: 50,
      tripsPerDay: 2,
      avgHoursToRepair: 38,
    };
    route('GET', '/api/v1/kpis', json({ month: '2026-10', hotels: [salinas] }));

    expect(await backend.kpis()).toEqual({ month: '2026-10', hotels: [salinas] });
  });

  it('rejects KPIs whose hotel lacks an indicator', async () => {
    route(
      'GET',
      '/api/v1/kpis',
      json({ month: '2026-10', hotels: [{ hotelId: 'h', hotelName: 'X' }] }),
    );

    await expect(backend.kpis()).rejects.toBeInstanceOf(InvalidResponseError);
  });
});

describe('live backend: technical metrics (RIA-123)', () => {
  it('reads the three technical metrics with the token', async () => {
    const metrics = { apiP95Ms: 182, errorRatePct: 0.3, telemetryLagSeconds: 1.4 };
    route('GET', '/api/v1/tech-metrics', json(metrics));

    expect(await backend.techMetrics()).toEqual(metrics);
  });

  it('rejects metrics that lack a value', async () => {
    route('GET', '/api/v1/tech-metrics', json({ apiP95Ms: 182 }));

    await expect(backend.techMetrics()).rejects.toBeInstanceOf(InvalidResponseError);
  });
});

describe('live backend: pass prices (RIA-121)', () => {
  const ONE_DAY = { passType: 'ONE_DAY', priceCents: 1000, depositCents: 5000, currency: 'EUR' };
  const STAY = { passType: 'STAY', priceCents: 4000, depositCents: 5000, currency: 'EUR' };

  it('reads the base prices from the platform without a token', async () => {
    route('GET', '/api/v1/pass-prices', json([ONE_DAY, STAY]));

    expect(await backend.passPrices()).toEqual([ONE_DAY, STAY]);
    expect(requestTo('GET', '/api/v1/pass-prices').headers).not.toHaveProperty('Authorization');
  });

  it('refuses a price list it cannot read', async () => {
    route('GET', '/api/v1/pass-prices', json([{ ...ONE_DAY, passType: 'WEEK' }]));

    await expect(backend.passPrices()).rejects.toBeInstanceOf(InvalidResponseError);
  });

  it('changes the price of a pass type with the token and returns it', async () => {
    route('PUT', '/api/v1/pass-prices/ONE_DAY', json({ ...ONE_DAY, priceCents: 1200 }));

    const changed = await backend.changePassPrice('ONE_DAY', 1200);

    expect(changed).toEqual({ ...ONE_DAY, priceCents: 1200 });
    const request = requestTo('PUT', '/api/v1/pass-prices/ONE_DAY');
    expect(JSON.parse(String(request.body))).toEqual({ priceCents: 1200 });
    expect(request.headers).toMatchObject({ Authorization: 'Bearer guest-token' });
  });
});

describe('live backend: passes', () => {
  it('buys a pass with an Idempotency-Key header and remembers it', async () => {
    route('POST', '/api/v1/passes', json(PASS, 201));

    const pass = await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-123');

    const request = requestTo('POST', '/api/v1/passes');
    expect(request.headers).toMatchObject({ 'Idempotency-Key': 'key-123' });
    expect(JSON.parse(String(request.body))).toEqual({
      passType: 'ONE_DAY',
      paymentMethod: 'pm_card_visa',
    });
    expect(pass).toEqual(PASS);
  });

  // Review of #128: the platform refuses the purchase if the price changed since it was shown.
  it('sends the total the guest was shown', async () => {
    route('POST', '/api/v1/passes', json(PASS, 201));

    await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-123', 6000);

    expect(JSON.parse(String(requestTo('POST', '/api/v1/passes').body))).toEqual({
      passType: 'ONE_DAY',
      paymentMethod: 'pm_card_visa',
      expectedTotalCents: 6000,
    });
  });

  // RIA-117: the guest's pass comes from the API, so a pass bought in another browser, or
  // activated by the first trip, shows as it is on the platform.
  it('reads the current pass from the API, even one this browser never bought', async () => {
    route('GET', '/api/v1/passes/current', json({ ...PASS, status: 'ACTIVE' }));

    expect(await backend.currentPass()).toEqual({ ...PASS, status: 'ACTIVE' });
    expect(requestTo('GET', '/api/v1/passes/current').headers).toMatchObject({
      Authorization: 'Bearer guest-token',
    });
  });

  it('has no current pass when the API has none for the guest', async () => {
    route('GET', '/api/v1/passes/current', problem(404, { status: 404, title: 'No current pass' }));

    expect(await backend.currentPass()).toBeNull();
  });

  it('reports any other failure to read the current pass', async () => {
    route('GET', '/api/v1/passes/current', problem(503, { status: 503, title: 'Unavailable' }));

    await expect(backend.currentPass()).rejects.toMatchObject({ status: 503 });
  });

  it('does not show a pass remembered by this browser when the API has none', async () => {
    route('POST', '/api/v1/passes', json(PASS, 201));
    await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-123');
    route('GET', '/api/v1/passes/current', problem(404, { status: 404, title: 'No current pass' }));

    expect(await backend.currentPass()).toBeNull();
  });

  it('turns a refused payment into a ProblemError with its fields', async () => {
    route(
      'POST',
      '/api/v1/passes',
      problem(402, {
        title: 'Payment refused',
        detail: 'The card was declined.',
        'invalid-params': [{ name: 'paymentMethod', reason: 'declined' }],
      }),
    );

    const error = await backend.buyPass('ONE_DAY', 'pm_declined', 'k').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ProblemError);
    expect(error).toMatchObject({
      status: 402,
      title: 'Payment refused',
      detail: 'The card was declined.',
      invalidParams: [{ name: 'paymentMethod', reason: 'declined' }],
      fields: ['paymentMethod'],
    });
    expect(await backend.currentPass()).toBeNull();
  });

  it('rejects a malformed pass and remembers nothing', async () => {
    route('POST', '/api/v1/passes', json({ ...PASS, status: 'WHATEVER' }, 201));

    await expect(backend.buyPass('ONE_DAY', 'pm', 'k')).rejects.toBeInstanceOf(
      InvalidResponseError,
    );
    expect(await backend.currentPass()).toBeNull();
  });

  it('turns an unreachable backend into a NetworkError', async () => {
    fetchImpl.mockRejectedValueOnce(new TypeError('Failed to fetch'));

    await expect(backend.buyPass('ONE_DAY', 'pm', 'k')).rejects.toBeInstanceOf(NetworkError);
  });
});

describe('live backend: trips', () => {
  it('starts a trip and keeps its id first in the trip list without duplicates', async () => {
    registry.update((current) => ({ ...current, tripIds: ['trip-old', 'trip-new'] }));
    route('POST', '/api/v1/trips', json(trip('trip-new'), 201));

    const started = await backend.startTrip('EB-101');

    expect(started.status).toBe('STARTING');
    expect(JSON.parse(String(requestTo('POST', '/api/v1/trips').body))).toEqual({
      vehicleCode: 'EB-101',
    });
    expect(registry.read().tripIds).toEqual(['trip-new', 'trip-old']);
  });

  it('ends a trip at a hub', async () => {
    route('POST', '/api/v1/trips/trip-1/end', json({ ...trip('trip-1', 'ENDED'), endHubId: 'h' }));

    const ended = await backend.endTrip('trip-1', 'h');

    expect(ended).toMatchObject({ status: 'ENDED', endHubId: 'h' });
    expect(JSON.parse(String(requestTo('POST', '/api/v1/trips/trip-1/end').body))).toEqual({
      hubId: 'h',
    });
  });

  it('lists the remembered trips and skips the ones that cannot be read', async () => {
    registry.update((current) => ({ ...current, tripIds: ['trip-1', 'trip-gone', 'trip-2'] }));
    route('GET', '/api/v1/trips/trip-1', json(trip('trip-1', 'IN_USE')));
    route('GET', '/api/v1/trips/trip-2', json(trip('trip-2', 'ENDED')));

    const trips = await backend.myTrips();

    expect(trips.map((t) => t.id)).toEqual(['trip-1', 'trip-2']);
  });
});

describe('live backend: hubs and fleet', () => {
  // RIA-107: the hubs come from the API with the occupancy it reports, so a guest sees every hub
  // when ending a trip, not only the ones this browser registered.
  it('lists the hubs from the API with their occupancy, even ones this browser never saw', async () => {
    route('GET', '/api/v1/hubs', json([{ ...HUB, dockedBikes: 2, freeSlots: 1 }]));

    expect(await backend.hubs()).toEqual([{ ...HUB, dockedBikes: 2, freeSlots: 1 }]);
  });

  it('registers a hub with a POST', async () => {
    route('POST', '/api/v1/hubs', json(HUB, 201));

    expect(
      await backend.registerHub({
        name: HUB.name,
        kind: HUB.kind,
        hotel: null,
        latitude: HUB.latitude,
        longitude: HUB.longitude,
        capacity: HUB.capacity,
      }),
    ).toEqual(HUB);
  });

  it('never reports negative free slots', async () => {
    route('GET', '/api/v1/hubs', json([{ ...HUB, capacity: 1, dockedBikes: 3, freeSlots: -2 }]));

    const [hub] = await backend.hubs();

    expect(hub?.freeSlots).toBe(0);
  });

  it('reports a failure to read the hubs', async () => {
    route('GET', '/api/v1/hubs', problem(503, { status: 503, title: 'Unavailable' }));

    await expect(backend.hubs()).rejects.toMatchObject({ status: 503 });
  });

  it('rejects a hub vehicle list that is not an array', async () => {
    route('GET', '/api/v1/hubs/h-farol/vehicles', json({ not: 'a list' }));

    await expect(backend.hubVehicles('h-farol')).rejects.toThrow(
      'The backend returned an invalid vehicles',
    );
  });

  it('registers a vehicle and names it in the fleet with its known id', async () => {
    route('GET', '/api/v1/hubs', json([HUB, { ...HUB, id: 'h-broken', name: 'Broken' }]));
    route(
      'POST',
      '/api/v1/hubs/h-farol/vehicles',
      json(
        {
          id: 'v-9',
          code: 'EB-9',
          type: 'E_BIKE',
          status: 'AVAILABLE',
          hubId: 'h-farol',
          batteryPct: 100,
        },
        201,
      ),
    );
    route(
      'GET',
      '/api/v1/hubs/h-farol/vehicles',
      json([
        { code: 'EB-9', type: 'E_BIKE', status: 'AVAILABLE', batteryPct: 100, bookable: true },
        { code: 'EB-X', type: 'E_BIKE', status: 'AVAILABLE', batteryPct: 50, bookable: true },
      ]),
    );
    route('GET', '/api/v1/hubs/h-broken/vehicles', problem(500, { title: 'Boom' }));

    const vehicle = await backend.registerVehicle('h-farol', 'EB-9');
    const fleet = await backend.fleet();

    expect(JSON.parse(String(requestTo('POST', '/api/v1/hubs/h-farol/vehicles').body))).toEqual({
      code: 'EB-9',
      type: 'E_BIKE',
    });
    expect(vehicle.id).toBe('v-9');
    expect(registry.read().vehicles).toEqual([{ id: 'v-9', code: 'EB-9', hubId: 'h-farol' }]);
    expect(fleet).toEqual([
      expect.objectContaining({ code: 'EB-9', id: 'v-9', hubId: 'h-farol', hubName: HUB.name }),
      expect.objectContaining({ code: 'EB-X', id: null, hubId: 'h-farol' }),
    ]);
  });

  it('changes a vehicle status with a PUT', async () => {
    route(
      'PUT',
      '/api/v1/vehicles/v-9/status',
      json({ id: 'v-9', code: 'EB-9', type: 'E_BIKE', status: 'MAINTENANCE', hubId: 'h-farol' }),
    );

    const vehicle = await backend.changeVehicleStatus('v-9', 'MAINTENANCE');

    expect(vehicle.status).toBe('MAINTENANCE');
    expect(JSON.parse(String(requestTo('PUT', '/api/v1/vehicles/v-9/status').body))).toEqual({
      status: 'MAINTENANCE',
    });
  });
});

describe('live backend: tickets and stays', () => {
  it('opens a ticket', async () => {
    const ticket = {
      id: 't-1',
      vehicleCode: 'EB-9',
      status: 'OPEN',
      description: 'Flat tyre.',
      openedAt: '2026-11-25T10:00:00Z',
      slaDueAt: '2026-11-26T10:00:00Z',
      vehicleStatus: 'MAINTENANCE',
      maintenancePending: false,
    };
    route('POST', '/api/v1/tickets', json(ticket, 201));

    expect(await backend.openTicket({ vehicleCode: 'EB-9', description: 'Flat tyre.' })).toEqual({
      ...ticket,
      outOfSla: false,
    });
  });

  it('registers a stay and lists it', async () => {
    const stay = {
      id: 's-1',
      hotelId: 'hotel-1',
      guestName: 'Ana Ficticia',
      stayCode: 'PRAIA-7K4Q',
      checkIn: '2026-11-24',
      checkOut: '2026-11-27',
      status: 'ACTIVE',
    };
    route('POST', '/api/v1/stays', json(stay, 201));

    await backend.registerStay({
      hotelId: 'hotel-1',
      guestName: 'Ana Ficticia',
      checkIn: '2026-11-24',
      checkOut: '2026-11-27',
    });

    expect(await backend.stays()).toEqual([stay]);
  });

  it('rejects a stay the backend refuses, naming the field', async () => {
    route(
      'POST',
      '/api/v1/stays',
      problem(422, {
        title: 'Invalid stay dates',
        'invalid-params': [{ name: 'checkOut', reason: 'before check-in' }],
      }),
    );

    const error = await backend
      .registerStay({
        hotelId: 'hotel-1',
        guestName: 'Ana Ficticia',
        checkIn: '2026-11-27',
        checkOut: '2026-11-24',
      })
      .catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ProblemError);
    expect((error as ProblemError).fields).toEqual(['checkOut']);
    expect(await backend.stays()).toEqual([]);
  });
});

describe('live backend: registry', () => {
  it('replaces a remembered entry with the same id instead of duplicating it', async () => {
    const stay = {
      id: 's-1',
      hotelId: 'hotel-1',
      guestName: 'Ana Ficticia',
      stayCode: 'PRAIA-7K4Q',
      checkIn: '2026-11-24',
      checkOut: '2026-11-27',
      status: 'ACTIVE' as const,
    };
    registry.update((current) => ({
      ...current,
      hubs: [{ ...HUB, name: 'Old name' }],
      vehicles: [{ id: 'v-9', code: 'EB-9', hubId: null }],
      stays: [{ ...stay, guestName: 'Old name' }],
    }));
    route('POST', '/api/v1/hubs', json(HUB, 201));
    route(
      'POST',
      '/api/v1/hubs/h-farol/vehicles',
      json({ id: 'v-9', code: 'EB-9', type: 'E_BIKE', status: 'AVAILABLE', hubId: 'h-farol' }),
    );
    route('POST', '/api/v1/stays', json(stay, 201));

    await backend.registerHub({ ...HUB, hotel: null });
    await backend.registerVehicle('h-farol', 'EB-9');
    await backend.registerStay({
      hotelId: 'hotel-1',
      guestName: 'Ana Ficticia',
      checkIn: '2026-11-24',
      checkOut: '2026-11-27',
    });

    const remembered = registry.read();
    expect(remembered.hubs).toEqual([HUB]);
    expect(remembered.vehicles).toEqual([{ id: 'v-9', code: 'EB-9', hubId: 'h-farol' }]);
    expect(remembered.stays).toEqual([stay]);
  });
});

describe('isActiveTrip', () => {
  it.each([
    ['STARTING', true],
    ['IN_USE', true],
    ['FAILED', false],
    ['ENDED', false],
  ] as const)('says a %s trip is active: %s', (status, expected) => {
    const value: Trip = {
      ...trip('t', status),
      startedAt: null,
      endedAt: null,
      endHubId: null,
    };

    expect(isActiveTrip(value)).toBe(expected);
  });
});

describe('live backend: ticket assignment (RIA-93)', () => {
  const TICKET = {
    id: 't-1',
    vehicleCode: 'EB-9',
    status: 'OPEN',
    description: 'Flat tyre.',
    openedAt: '2026-11-25T10:00:00Z',
    slaDueAt: '2026-11-26T10:00:00Z',
    vehicleStatus: 'MAINTENANCE',
    maintenancePending: false,
  };
  const BRUNO = '3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b';

  it('lists the technicians a ticket can be given to', async () => {
    route('GET', '/api/v1/technicians', json([{ id: BRUNO, name: 'Bruno Costa' }]));

    expect(await backend.technicians()).toEqual([{ id: BRUNO, name: 'Bruno Costa' }]);
  });

  // The ticket list is read from the API (RIA-95), which returns the assignment from then on.
  it('assigns a ticket', async () => {
    const assigned = { ...TICKET, technicianId: BRUNO, assignedAt: '2026-11-25T11:00:00Z' };
    route('PUT', '/api/v1/tickets/t-1/technician', json(assigned));

    expect(await backend.assignTicket('t-1', BRUNO)).toEqual({ ...assigned, outOfSla: false });

    expect(JSON.parse(String(requestTo('PUT', '/api/v1/tickets/t-1/technician').body))).toEqual({
      technicianId: BRUNO,
    });
  });

  it("reads the technician's own tickets from the API", async () => {
    const mine = { ...TICKET, technicianId: BRUNO, assignedAt: '2026-11-25T11:00:00Z' };
    route('GET', '/api/v1/tickets/assigned-to-me', json([mine]));

    expect(await backend.myTickets()).toEqual([{ ...mine, outOfSla: false }]);
  });

  it('reports a refused assignment as a problem', async () => {
    route(
      'PUT',
      '/api/v1/tickets/t-1/technician',
      problem(422, { status: 422, title: 'Not a technician' }),
    );

    await expect(backend.assignTicket('t-1', BRUNO)).rejects.toMatchObject({ status: 422 });
  });
});

describe('live backend: closing a ticket (RIA-94)', () => {
  const TICKET = {
    id: 't-1',
    vehicleCode: 'EB-9',
    status: 'OPEN',
    description: 'Flat tyre.',
    openedAt: '2026-11-25T10:00:00Z',
    slaDueAt: '2026-11-26T10:00:00Z',
    vehicleStatus: 'MAINTENANCE',
    maintenancePending: false,
  };
  const CLOSED = {
    ...TICKET,
    status: 'CLOSED',
    vehicleStatus: 'AVAILABLE',
    technicianId: '3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b',
    assignedAt: '2026-11-25T11:00:00Z',
    resolvedAt: '2026-11-25T13:00:00Z',
  };

  it('closes the ticket with a POST and no body', async () => {
    route('POST', '/api/v1/tickets/t-1/close', json(CLOSED));

    expect(await backend.closeTicket('t-1')).toEqual({ ...CLOSED, outOfSla: false });

    expect(requestTo('POST', '/api/v1/tickets/t-1/close').body).toBeUndefined();
  });

  it('reports a refused close as a problem', async () => {
    route(
      'POST',
      '/api/v1/tickets/t-1/close',
      problem(403, { status: 403, title: 'Close refused' }),
    );

    await expect(backend.closeTicket('t-1')).rejects.toMatchObject({ status: 403 });
  });
});

describe('live backend: the dashboard tickets (RIA-95)', () => {
  requirement('RIA-95');

  const OPEN = {
    id: 't-7',
    vehicleCode: 'EB-911',
    status: 'OPEN',
    description: 'Display does not turn on.',
    openedAt: '2026-11-25T10:00:00Z',
    slaDueAt: '2026-11-26T10:00:00Z',
    vehicleStatus: 'MAINTENANCE',
    maintenancePending: false,
    outOfSla: true,
    outOfSlaAt: '2026-11-26T10:01:00Z',
  };

  it('lists the open tickets from GET /api/v1/tickets, with their out-of-SLA mark', async () => {
    route('GET', '/api/v1/tickets', json([OPEN]));

    expect(await backend.tickets()).toEqual([OPEN]);
  });

  it('lists the tickets the platform has, not the ones this browser opened', async () => {
    route('POST', '/api/v1/tickets', json({ ...OPEN, id: 't-8', outOfSla: false }, 201));
    route('GET', '/api/v1/tickets', json([OPEN]));

    await backend.openTicket({ vehicleCode: 'EB-911', description: 'Display does not turn on.' });

    expect((await backend.tickets()).map((ticket) => ticket.id)).toEqual(['t-7']);
  });
});

describe('live backend: account administration (RIA-113)', () => {
  const BRUNO = '3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b';
  const ACCOUNT = {
    id: BRUNO,
    username: 'bruno.costa',
    name: 'Bruno Costa',
    email: 'bruno.costa@rodaleve.test',
    active: true,
    roles: ['OPERATOR'],
  };

  it('lists the accounts that match the search', async () => {
    route('GET', '/api/v1/admin/accounts?search=bruno+costa&max=100', json([ACCOUNT]));

    expect(await backend.accounts('bruno costa')).toEqual([ACCOUNT]);
  });

  it('lists every account when the search is blank', async () => {
    route('GET', '/api/v1/admin/accounts?search=&max=100', json([]));

    expect(await backend.accounts('  ')).toEqual([]);
  });

  it('keeps an account without an email and drops roles it does not know', async () => {
    route(
      'GET',
      '/api/v1/admin/accounts?search=&max=100',
      json([{ ...ACCOUNT, email: null, roles: ['OPERATOR', 'SUPERUSER'] }]),
    );

    expect(await backend.accounts('')).toEqual([{ ...ACCOUNT, email: null, roles: ['OPERATOR'] }]);
  });

  it('rejects an account the backend described badly', async () => {
    route('GET', '/api/v1/admin/accounts?search=&max=100', json([{ id: BRUNO }]));

    await expect(backend.accounts('')).rejects.toBeInstanceOf(InvalidResponseError);
  });

  it('sends the roles the account must have', async () => {
    const updated = { ...ACCOUNT, roles: ['OPERATOR', 'TECHNICIAN'] };
    route('PUT', `/api/v1/admin/accounts/${BRUNO}/roles`, json(updated));

    expect(await backend.changeAccountRoles(BRUNO, ['OPERATOR', 'TECHNICIAN'])).toEqual(updated);
    expect(
      JSON.parse(String(requestTo('PUT', `/api/v1/admin/accounts/${BRUNO}/roles`).body)),
    ).toEqual({ roles: ['OPERATOR', 'TECHNICIAN'] });
  });

  it('deactivates an account', async () => {
    route('PUT', `/api/v1/admin/accounts/${BRUNO}/status`, json({ ...ACCOUNT, active: false }));

    expect((await backend.changeAccountStatus(BRUNO, false)).active).toBe(false);
    expect(
      JSON.parse(String(requestTo('PUT', `/api/v1/admin/accounts/${BRUNO}/status`).body)),
    ).toEqual({ active: false });
  });

  it('reports a self-lockout as a problem', async () => {
    route(
      'PUT',
      `/api/v1/admin/accounts/${BRUNO}/roles`,
      problem(409, { status: 409, title: 'Admin self-lockout' }),
    );

    await expect(backend.changeAccountRoles(BRUNO, [])).rejects.toMatchObject({ status: 409 });
  });
});

describe('live backend: suggested routes (RIA-115, RIA-116)', () => {
  const ROUTE = {
    id: 'r-1',
    name: 'Ria em família',
    hotelId: '00000000-0000-0000-0000-000000000002',
    publishedAt: '2026-12-02T10:00:00Z',
    stops: [
      { hubId: 'h-praia', name: 'Marés Praia' },
      { hubId: 'h-historic', name: 'Centro Histórico' },
      { hubId: 'h-praia', name: 'Marés Praia' },
    ],
    bookableBikesAtStart: 3,
  };

  it('lists the routes with the token', async () => {
    route('GET', '/api/v1/routes', json([ROUTE]));

    expect(await backend.routes()).toEqual([ROUTE]);
    expect(requestTo('GET', '/api/v1/routes').headers).toMatchObject({
      Authorization: 'Bearer guest-token',
    });
  });

  it('opens a route by its id', async () => {
    route('GET', '/api/v1/routes/r%2F1', json({ ...ROUTE, id: 'r/1' }));

    expect((await backend.route('r/1')).bookableBikesAtStart).toBe(3);
  });

  it('refuses a route it cannot read', async () => {
    route('GET', '/api/v1/routes', json([{ ...ROUTE, stops: 'none' }]));

    await expect(backend.routes()).rejects.toBeInstanceOf(InvalidResponseError);
  });

  it('publishes a route with its hubs in order', async () => {
    route('POST', '/api/v1/routes', json(ROUTE, 201));

    const published = await backend.publishRoute({
      name: 'Ria em família',
      hubIds: ['h-praia', 'h-historic', 'h-praia'],
    });

    expect(published).toEqual(ROUTE);
    expect(JSON.parse(String(requestTo('POST', '/api/v1/routes').body))).toEqual({
      name: 'Ria em família',
      hubIds: ['h-praia', 'h-historic', 'h-praia'],
    });
  });
});
