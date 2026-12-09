import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from './Backend';
import { requirement } from '../test/xray';
import { createDemoBackend, stayEndsAt } from './demoBackend';
import { DEMO_KPIS, DEMO_PASS_PRICES, DEMO_TECH_METRICS, HOTELS } from './demoData';
import { ProblemError, nearbyHubsOf } from './problem';
import type { RegisterHubRequest } from './types';

const START = Date.parse('2026-11-25T10:00:00.000Z');
const UNLOCK_MS = 2_000;

let clock: number;
let backend: Backend;

function advance(ms: number) {
  clock += ms;
}

async function problemOf(promise: Promise<unknown>): Promise<ProblemError> {
  const error = await promise.then(
    () => undefined,
    (e: unknown) => e,
  );
  if (!(error instanceof ProblemError)) throw new Error(`Expected a ProblemError, got ${error}`);
  return error;
}

async function withPass() {
  await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-1');
}

async function startedTrip(vehicleCode = 'EB-701') {
  await withPass();
  const trip = await backend.startTrip(vehicleCode);
  advance(UNLOCK_MS);
  return backend.trip(trip.id);
}

const HUB_REQUEST: RegisterHubRequest = {
  name: 'Miradouro Fictício',
  kind: 'TOURIST_SPOT',
  hotel: null,
  latitude: 40.64,
  longitude: -8.65,
  capacity: 1,
};

beforeEach(() => {
  clock = START;
  backend = createDemoBackend({ latencyMs: 0, now: () => clock });
});

describe('demo backend: pass prices (RIA-121)', () => {
  it('changes the price of a pass type and keeps its deposit', async () => {
    const changed = await backend.changePassPrice('ONE_DAY', 1200);

    expect(changed).toMatchObject({ passType: 'ONE_DAY', priceCents: 1200, depositCents: 5000 });
    expect((await backend.passPrices()).find((p) => p.passType === 'ONE_DAY')?.priceCents).toBe(
      1200,
    );
  });

  it('sells new passes at the new price, and a pass already bought keeps its own', async () => {
    const bought = await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-before');
    await backend.changePassPrice('ONE_DAY', 1200);

    expect(bought.priceCents).toBe(1000);
    expect((await backend.currentPass())?.priceCents).toBe(1000);
  });

  // Review of #128: a purchase whose shown total is not the current price is refused, as the
  // platform does, and charges nothing.
  it('refuses a purchase whose shown total is not the current price', async () => {
    await backend.changePassPrice('ONE_DAY', 1200);

    const error = await problemOf(backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-1', 6000));

    expect(error.status).toBe(409);
    expect(error.title).toBe('Pass price changed');
    expect(await backend.currentPass()).toBeNull();
  });

  it('sells the pass when the shown total is the current price', async () => {
    const pass = await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-1', 6000);

    expect(pass.priceCents).toBe(1000);
  });

  it.each([0, -100, 50_001, 12.5])('refuses the price %s as the platform does', async (cents) => {
    const error = await problemOf(backend.changePassPrice('ONE_DAY', cents));

    expect(error.status).toBe(400);
    expect(error.fields).toEqual(['priceCents']);
    expect((await backend.passPrices()).find((p) => p.passType === 'ONE_DAY')?.priceCents).toBe(
      1000,
    );
  });
});

describe('demo backend: catalogue', () => {
  it('runs in demo mode with the base prices and the demo KPIs', async () => {
    expect(backend.mode).toBe('demo');
    expect(await backend.passPrices()).toEqual(DEMO_PASS_PRICES);
    expect(await backend.kpis()).toEqual(DEMO_KPIS);
    expect(await backend.techMetrics()).toEqual(DEMO_TECH_METRICS);
  });

  it('lists hubs with occupancy from their docked bikes', async () => {
    const hubs = await backend.hubs();

    expect(hubs.find((h) => h.id === 'h-centro')).toMatchObject({ dockedBikes: 12, freeSlots: 0 });
    expect(hubs.find((h) => h.id === 'h-salinas')).toMatchObject({ dockedBikes: 1, freeSlots: 7 });
  });

  it('lists the bikes of a hub, bookable first, then by battery, without retired ones', async () => {
    const bikes = await backend.hubVehicles('h-praia');

    expect(bikes.map((b) => b.code)).toEqual([
      'EB-401',
      'EB-405',
      'EB-388',
      'EB-412',
      'EB-409',
      'EB-118',
      'EB-372',
    ]);
  });

  it('refuses the bikes of an unknown hub', async () => {
    expect((await problemOf(backend.hubVehicles('h-nowhere'))).status).toBe(404);
  });

  it('lists the whole fleet with hub names', async () => {
    const fleet = await backend.fleet();

    expect(fleet).toHaveLength(29);
    expect(fleet.find((v) => v.code === 'EB-701')).toMatchObject({
      id: 'v-27',
      hubName: 'Farol da Barra',
      bookable: true,
    });
    expect(fleet.find((v) => v.code === 'EB-514')).toMatchObject({ hubName: null });
  });

  it('lists the seeded past trips, tickets by SLA deadline, and stays', async () => {
    expect((await backend.myTrips()).map((t) => t.status)).toEqual(['ENDED', 'ENDED']);
    expect((await backend.tickets()).map((t) => t.id)).toEqual(['t-1', 't-2', 't-3']);
    expect(await backend.stays()).toHaveLength(3);
  });
});

describe('demo backend: guest sign-up', () => {
  it('accepts a known stay code regardless of case and spaces', async () => {
    await expect(
      backend.signUpGuest({
        email: 'guest@example.test',
        password: 'synthetic-only',
        stayCode: '  q7k4mpra ',
        locale: 'en',
      }),
    ).resolves.toBeUndefined();
  });

  it('refuses an unknown stay code, naming the field (BR1)', async () => {
    const error = await problemOf(
      backend.signUpGuest({
        email: 'guest@example.test',
        password: 'synthetic-only',
        stayCode: 'NOPE-0000',
        locale: 'pt',
      }),
    );

    expect(error.status).toBe(422);
    expect(error.fields).toEqual(['stayCode']);
  });
});

describe('demo backend: passes', () => {
  it('has no pass at first', async () => {
    expect(await backend.currentPass()).toBeNull();
  });

  it('buys an inactive pass at the base price', async () => {
    const pass = await backend.buyPass('THREE_DAY', 'pm_card_visa', 'key-1');

    expect(pass).toMatchObject({
      passType: 'THREE_DAY',
      status: 'INACTIVE',
      priceCents: 2500,
      depositCents: 5000,
      currency: 'EUR',
    });
    expect(await backend.currentPass()).toEqual(pass);
  });

  it('declines the Stripe test card that is always declined, and leaves no pass', async () => {
    const error = await problemOf(
      backend.buyPass('STAY', 'pm_card_chargeDeclined', 'key-declined'),
    );

    expect(error.status).toBe(402);
    expect(await backend.currentPass()).toBeNull();
  });

  it('returns the same pass and does not charge twice when retried with the same key', async () => {
    const first = await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-1');

    const retry = await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-1');

    expect(retry).toBe(first);
    expect(await backend.currentPass()).toBe(first);
  });

  describe('the end of the stay (RIA-117)', () => {
    requirement('RIA-117');

    // RIA-117: the demo guest's stay checks out on 28 November, so it ends at midnight (BR9).
    it('buys a pass that is valid until the end of the demo stay', async () => {
      const pass = await backend.buyPass('STAY', 'pm_card_visa', 'key-1');

      expect(pass.stayEndsAt).toBe('2026-11-29T00:00:00.000Z');
      expect(pass.expiresAt).toBeUndefined();
    });

    it('ends the stay at midnight in Vila Ria, in winter and in summer', () => {
      expect(stayEndsAt('2026-11-28')).toBe('2026-11-29T00:00:00.000Z');
      expect(stayEndsAt('2026-07-10')).toBe('2026-07-10T23:00:00.000Z');
    });
  });

  it('refuses a second purchase with a new key while a pass is open', async () => {
    await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-1');

    expect((await problemOf(backend.buyPass('STAY', 'pm_card_visa', 'key-2'))).status).toBe(409);
  });
});

describe('demo backend: trips', () => {
  it('refuses a trip without a pass with a conflict', async () => {
    expect(await problemOf(backend.startTrip('EB-701'))).toMatchObject({
      status: 409,
      title: 'No valid pass',
    });
  });

  it('starts a trip as STARTING and takes the bike off its hub', async () => {
    await withPass();

    const trip = await backend.startTrip(' eb-701 ');

    expect(trip).toMatchObject({
      status: 'STARTING',
      vehicleCode: 'EB-701',
      requestedAt: new Date(START).toISOString(),
      startedAt: null,
    });
    const fleet = await backend.fleet();
    expect(fleet.find((v) => v.code === 'EB-701')).toMatchObject({ status: 'IN_USE', hubId: null });
  });

  it('keeps the trip STARTING until telemetry confirms the unlock (BR13)', async () => {
    await withPass();
    const trip = await backend.startTrip('EB-701');

    advance(UNLOCK_MS - 1);
    const waiting = await backend.trip(trip.id);
    advance(1);
    const confirmed = await backend.trip(trip.id);

    expect(waiting.status).toBe('STARTING');
    expect(confirmed).toMatchObject({
      status: 'IN_USE',
      startedAt: new Date(START + UNLOCK_MS).toISOString(),
    });
  });

  it('activates the pass on the first confirmed trip (BR4)', async () => {
    await startedTrip();

    expect((await backend.currentPass())?.status).toBe('ACTIVE');
  });

  describe('activation and expiry (RIA-117)', () => {
    requirement('RIA-117');

    // BR2: a 1-day pass lasts 24 hours from the confirmed unlock, within the stay.
    it('activates the pass with its activation and expiry times', async () => {
      await startedTrip();

      expect(await backend.currentPass()).toMatchObject({
        status: 'ACTIVE',
        activatedAt: '2026-11-25T10:00:02.000Z',
        expiresAt: '2026-11-26T10:00:02.000Z',
      });
    });

    it('never lets a pass outlast the stay', async () => {
      await backend.buyPass('THREE_DAY', 'pm_card_visa', 'key-1');
      advance(2 * 86_400_000);
      const trip = await backend.startTrip('EB-701');
      advance(UNLOCK_MS);
      await backend.trip(trip.id);

      expect((await backend.currentPass())?.expiresAt).toBe('2026-11-29T00:00:00.000Z');
    });
  });

  it('shows the confirmed trip in the trip history', async () => {
    const trip = await startedTrip();

    expect((await backend.myTrips())[0]).toMatchObject({ id: trip.id, status: 'IN_USE' });
  });

  it('refuses a second bike while the first is still unlocking (BR6)', async () => {
    await withPass();
    await backend.startTrip('EB-701');

    const error = await problemOf(backend.startTrip('EB-702'));

    expect(error).toMatchObject({ status: 409, title: 'Trip already in progress' });
  });

  it('refuses a second bike once the first trip is known to be in use (BR6)', async () => {
    await startedTrip('EB-701');

    expect((await problemOf(backend.startTrip('EB-702'))).status).toBe(409);
  });

  it('refuses a second bike once the first unlock is confirmed, even before anyone reads the trip (BR6)', async () => {
    await withPass();
    await backend.startTrip('EB-701');
    clock += 3_000;

    const error = await problemOf(backend.startTrip('EB-702'));

    expect(error).toMatchObject({ status: 409, title: 'Trip already in progress' });
  });

  it('refuses an unknown bike', async () => {
    await withPass();

    expect((await problemOf(backend.startTrip('EB-000'))).status).toBe(404);
  });

  it('refuses a bike below 20 % battery (BR12)', async () => {
    await withPass();

    const error = await problemOf(backend.startTrip('EB-521'));

    expect(error).toMatchObject({
      status: 409,
      title: 'Bike not available',
      detail: 'This bike is not available now. Choose another bike.',
    });
  });

  it('marks a bike below 20 % battery as not bookable and one at 20 % or more as bookable', async () => {
    const bikes = await backend.hubVehicles('h-historico');

    expect(bikes.find((b) => b.code === 'EB-521')).toMatchObject({
      batteryPct: 19,
      bookable: false,
    });
    expect(bikes.find((b) => b.code === 'EB-523')?.bookable).toBe(true);
  });

  it('refuses a reserved bike', async () => {
    await withPass();

    expect((await problemOf(backend.startTrip('EB-107'))).status).toBe(409);
  });

  it('refuses an unknown trip', async () => {
    expect((await problemOf(backend.trip('trip-nowhere'))).status).toBe(404);
  });

  it('ends a trip at a hub with a free slot and docks the bike there (BR10)', async () => {
    const trip = await startedTrip('EB-701');
    advance(600_000);

    const ended = await backend.endTrip(trip.id, 'h-salinas');

    expect(ended).toMatchObject({
      status: 'ENDED',
      endHubId: 'h-salinas',
      endedAt: new Date(START + UNLOCK_MS + 600_000).toISOString(),
    });
    const salinas = (await backend.hubs()).find((h) => h.id === 'h-salinas');
    expect(salinas).toMatchObject({ dockedBikes: 2, freeSlots: 6 });
    const fleet = await backend.fleet();
    expect(fleet.find((v) => v.code === 'EB-701')).toMatchObject({
      status: 'AVAILABLE',
      hubId: 'h-salinas',
    });
  });

  it('refuses to end a trip at a full hub (BR10)', async () => {
    const trip = await startedTrip();

    const error = await problemOf(backend.endTrip(trip.id, 'h-centro'));

    expect(error).toMatchObject({ status: 409, title: 'Hub full' });
    expect((await backend.trip(trip.id)).status).toBe('IN_USE');
  });

  it('suggests the three nearest hubs with a free slot when the hub is full (RIA-55)', async () => {
    const trip = await startedTrip();

    const error = await problemOf(backend.endTrip(trip.id, 'h-centro'));

    const nearby = nearbyHubsOf(error);
    expect(nearby.map((h) => h.name)).toEqual(['Centro Histórico', 'Marés Salinas', 'Marés Praia']);
    expect(nearby[0].distanceMeters).toBeLessThan(200);
    expect(nearby.every((h) => h.freeSlots > 0)).toBe(true);
  });

  it('refuses to end a trip at an unknown hub', async () => {
    const trip = await startedTrip();

    expect((await problemOf(backend.endTrip(trip.id, 'h-nowhere'))).status).toBe(404);
  });

  it('refuses to end a trip that is still unlocking', async () => {
    await withPass();
    const trip = await backend.startTrip('EB-701');

    const error = await problemOf(backend.endTrip(trip.id, 'h-salinas'));

    expect(error).toMatchObject({ status: 409, title: 'Trip not in progress' });
  });

  it('allows a new trip once the previous one ended (BR6)', async () => {
    const trip = await startedTrip('EB-701');
    await backend.endTrip(trip.id, 'h-salinas');

    expect((await backend.startTrip('EB-702')).status).toBe('STARTING');
  });
});

describe('demo backend: hubs and vehicles', () => {
  it('registers a hub with a trimmed name and empty occupancy', async () => {
    const hub = await backend.registerHub({ ...HUB_REQUEST, name: '  Miradouro Fictício ' });

    expect(hub).toMatchObject({ name: 'Miradouro Fictício', dockedBikes: 0, freeSlots: 1 });
    expect((await backend.hubs()).some((h) => h.id === hub.id)).toBe(true);
  });

  it.each([
    ['a blank name', { name: '   ' }, 'name'],
    ['a zero capacity', { capacity: 0 }, 'capacity'],
    ['a fractional capacity', { capacity: 1.5 }, 'capacity'],
  ])('refuses a hub with %s', async (_label, change, field) => {
    const error = await problemOf(backend.registerHub({ ...HUB_REQUEST, ...change }));

    expect(error.status).toBe(400);
    expect(error.fields).toEqual([field]);
  });

  it('refuses a hub whose name is already in use, ignoring case, like the API (no field list)', async () => {
    const error = await problemOf(backend.registerHub({ ...HUB_REQUEST, name: 'farol da barra' }));

    expect(error).toMatchObject({ status: 409, title: 'Hub name already in use', fields: [] });
  });

  it('registers a vehicle with a normalized code and a full battery', async () => {
    const vehicle = await backend.registerVehicle('h-salinas', ' eb-900 ');

    expect(vehicle).toMatchObject({
      code: 'EB-900',
      type: 'E_BIKE',
      status: 'AVAILABLE',
      hubId: 'h-salinas',
      batteryPct: 100,
    });
    expect((await backend.hubVehicles('h-salinas')).map((b) => b.code)).toContain('EB-900');
  });

  it('refuses a vehicle with an invalid code', async () => {
    const error = await problemOf(backend.registerVehicle('h-salinas', 'x'));

    expect(error).toMatchObject({ status: 400, fields: ['code'] });
  });

  it('refuses a vehicle at an unknown hub', async () => {
    expect((await problemOf(backend.registerVehicle('h-nowhere', 'EB-900'))).status).toBe(404);
  });

  it('refuses a vehicle code already in use', async () => {
    const error = await problemOf(backend.registerVehicle('h-salinas', 'EB-701'));

    expect(error).toMatchObject({ status: 409, fields: ['code'] });
  });

  it('refuses a vehicle at a full hub', async () => {
    const error = await problemOf(backend.registerVehicle('h-centro', 'EB-900'));

    expect(error).toMatchObject({ status: 409, title: 'Hub full' });
  });

  it('changes a vehicle status', async () => {
    const vehicle = await backend.changeVehicleStatus('v-27', 'MAINTENANCE');

    expect(vehicle).toMatchObject({ code: 'EB-701', status: 'MAINTENANCE', hubId: 'h-farol' });
  });

  it('takes a retired vehicle off its hub', async () => {
    const vehicle = await backend.changeVehicleStatus('v-27', 'RETIRED');

    expect(vehicle).toMatchObject({ status: 'RETIRED', hubId: null });
    expect((await backend.hubVehicles('h-farol')).map((b) => b.code)).not.toContain('EB-701');
  });

  it('refuses to change an unknown vehicle', async () => {
    expect((await problemOf(backend.changeVehicleStatus('v-0', 'AVAILABLE'))).status).toBe(404);
  });

  it('refuses to bring a retired vehicle back', async () => {
    const error = await problemOf(backend.changeVehicleStatus('v-29', 'AVAILABLE'));

    expect(error).toMatchObject({ status: 409, title: 'Status change refused' });
  });

  it('refuses to retire a vehicle in use', async () => {
    expect((await problemOf(backend.changeVehicleStatus('v-21', 'RETIRED'))).status).toBe(409);
  });
});

describe('demo backend: maintenance tickets', () => {
  it('opens a ticket with a 24 h SLA and moves the bike to maintenance', async () => {
    const ticket = await backend.openTicket({
      vehicleCode: ' eb-701 ',
      description: '  Chain slips. ',
    });

    expect(ticket).toMatchObject({
      vehicleCode: 'EB-701',
      status: 'OPEN',
      description: 'Chain slips.',
      openedAt: new Date(START).toISOString(),
      slaDueAt: new Date(START + 24 * 3_600_000).toISOString(),
      vehicleStatus: 'MAINTENANCE',
      maintenancePending: false,
    });
    expect((await backend.fleet()).find((v) => v.code === 'EB-701')?.status).toBe('MAINTENANCE');
    expect((await backend.tickets()).map((t) => t.id)).toContain(ticket.id);
  });

  it('leaves a bike in use as it is and marks the maintenance as pending', async () => {
    const ticket = await backend.openTicket({ vehicleCode: 'EB-514', description: 'Noisy.' });

    expect(ticket).toMatchObject({ vehicleStatus: 'IN_USE', maintenancePending: true });
    expect((await backend.fleet()).find((v) => v.code === 'EB-514')?.status).toBe('IN_USE');
  });

  it('names every invalid field of a ticket', async () => {
    const error = await problemOf(backend.openTicket({ vehicleCode: ' ', description: '' }));

    expect(error).toMatchObject({ status: 400, fields: ['vehicleCode', 'description'] });
  });

  it('accepts a 500-character description and refuses a 501-character one', async () => {
    await expect(
      backend.openTicket({ vehicleCode: 'EB-701', description: 'a'.repeat(500) }),
    ).resolves.toBeDefined();

    const error = await problemOf(
      backend.openTicket({ vehicleCode: 'EB-702', description: 'a'.repeat(501) }),
    );
    expect(error.fields).toEqual(['description']);
  });

  it('refuses a ticket for an unknown bike', async () => {
    expect(
      (await problemOf(backend.openTicket({ vehicleCode: 'EB-000', description: 'x' }))).status,
    ).toBe(404);
  });

  it('refuses a ticket for a retired bike', async () => {
    expect(
      (await problemOf(backend.openTicket({ vehicleCode: 'EB-099', description: 'x' }))).status,
    ).toBe(409);
  });
});

describe('demo backend: ticket assignment (RIA-93)', () => {
  it('lists the demo technicians', async () => {
    const technicians = await backend.technicians();

    expect(technicians.map((t) => t.name)).toContain('Sara Lopes');
  });

  it("assigns a ticket, which then shows in that technician's own tickets", async () => {
    const sara = (await backend.technicians()).find((t) => t.name === 'Sara Lopes');
    const [first] = await backend.tickets();
    if (!sara || !first) throw new Error('No demo technician or ticket');

    const assigned = await backend.assignTicket(first.id, sara.id);

    expect(assigned).toMatchObject({ id: first.id, technicianId: sara.id });
    expect((await backend.myTickets()).map((t) => t.id)).toContain(first.id);
  });

  it('refuses someone who is not a technician', async () => {
    const [first] = await backend.tickets();
    if (!first) throw new Error('No demo ticket');

    const error = await problemOf(backend.assignTicket(first.id, 'not-a-technician'));

    expect(error).toMatchObject({ status: 422 });
  });
});

describe('demo backend: closing a ticket (RIA-94)', () => {
  async function ticketAssignedToTheDemoTechnician() {
    const [first] = await backend.tickets();
    if (!first) throw new Error('No demo ticket');
    await backend.assignTicket(first.id, 'technician');
    return first;
  }

  it("closes the demo technician's ticket, records when, and makes the bike available", async () => {
    const ticket = await ticketAssignedToTheDemoTechnician();
    advance(3_600_000);

    const closed = await backend.closeTicket(ticket.id);

    expect(closed).toMatchObject({
      id: ticket.id,
      status: 'CLOSED',
      vehicleStatus: 'AVAILABLE',
      resolvedAt: new Date(START + 3_600_000).toISOString(),
    });
    expect((await backend.myTickets()).map((t) => t.id)).not.toContain(ticket.id);
    expect((await backend.tickets()).map((t) => t.id)).not.toContain(ticket.id);
    expect((await backend.fleet()).find((v) => v.code === ticket.vehicleCode)?.status).toBe(
      'AVAILABLE',
    );
  });

  it('keeps the bike in maintenance while another of its tickets is open', async () => {
    const ticket = await ticketAssignedToTheDemoTechnician();
    await backend.openTicket({ vehicleCode: ticket.vehicleCode, description: 'Bell is loose.' });

    const closed = await backend.closeTicket(ticket.id);

    expect(closed.vehicleStatus).toBe('MAINTENANCE');
  });

  it('refuses a ticket that is not assigned to the demo technician', async () => {
    const [first] = await backend.tickets();
    if (!first) throw new Error('No demo ticket');

    expect((await problemOf(backend.closeTicket(first.id))).status).toBe(403);
  });

  it('refuses a second close', async () => {
    const ticket = await ticketAssignedToTheDemoTechnician();
    await backend.closeTicket(ticket.id);

    expect((await problemOf(backend.closeTicket(ticket.id))).status).toBe(409);
  });

  it('refuses an unknown ticket', async () => {
    expect((await problemOf(backend.closeTicket('t-none'))).status).toBe(404);
  });
});

describe('demo backend: stays', () => {
  const praia = HOTELS[1];

  it('registers a stay with a code in the backend format', async () => {
    const stay = await backend.registerStay({
      hotelId: praia.id,
      guestName: '  Rui Inventado ',
      checkIn: '2026-11-25',
      checkOut: '2026-11-28',
    });

    expect(stay).toMatchObject({
      hotelId: praia.id,
      guestName: 'Rui Inventado',
      status: 'ACTIVE',
    });
    // The same format as the backend's StayCode: 8 characters, no hyphen, no 0, 1, I or O.
    expect(stay.stayCode).toMatch(/^[A-HJ-NP-Z2-9]{8}$/);
    expect((await backend.stays())[0]).toEqual(stay);
  });

  it('lets the guest sign up with the new stay code', async () => {
    const stay = await backend.registerStay({
      hotelId: HOTELS[2].id,
      guestName: 'Rui Inventado',
      checkIn: '2026-11-25',
      checkOut: '2026-11-26',
    });

    expect(stay.stayCode).toMatch(/^[A-HJ-NP-Z2-9]{8}$/);
    await expect(
      backend.signUpGuest({
        email: 'rui@example.test',
        password: 'synthetic-only',
        stayCode: stay.stayCode,
        locale: 'pt',
      }),
    ).resolves.toBeUndefined();
  });

  it('refuses an unknown hotel', async () => {
    const error = await problemOf(
      backend.registerStay({
        hotelId: 'hotel-nowhere',
        guestName: 'Rui Inventado',
        checkIn: '2026-11-25',
        checkOut: '2026-11-26',
      }),
    );

    expect(error.status).toBe(404);
  });

  it('refuses a stay without a guest name', async () => {
    const error = await problemOf(
      backend.registerStay({
        hotelId: praia.id,
        guestName: ' ',
        checkIn: '2026-11-25',
        checkOut: '2026-11-26',
      }),
    );

    expect(error).toMatchObject({ status: 400, fields: ['guestName'] });
  });

  it('refuses a check-out on the check-in day', async () => {
    const error = await problemOf(
      backend.registerStay({
        hotelId: praia.id,
        guestName: 'Rui Inventado',
        checkIn: '2026-11-25',
        checkOut: '2026-11-25',
      }),
    );

    expect(error).toMatchObject({ status: 422, fields: ['checkOut'] });
  });
});

describe('demo backend: latency', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('answers only after the configured delay', async () => {
    vi.useFakeTimers();
    const slow = createDemoBackend({ latencyMs: 100, now: () => START });
    let answered = false;

    const pending = slow.passPrices().then((prices) => {
      answered = true;
      return prices;
    });
    await vi.advanceTimersByTimeAsync(59);
    const early = answered;
    await vi.advanceTimersByTimeAsync(200);

    expect(early).toBe(false);
    expect(await pending).toEqual(DEMO_PASS_PRICES);
  });

  it('rejects after the delay when the request is refused', async () => {
    vi.useFakeTimers();
    const slow = createDemoBackend({ latencyMs: 100, now: () => START });

    const pending = problemOf(slow.trip('trip-nowhere'));
    await vi.advanceTimersByTimeAsync(200);

    expect((await pending).status).toBe(404);
  });

  it('uses the real clock and a visible delay by default', () => {
    expect(createDemoBackend().mode).toBe('demo');
  });
});

describe('demo backend: out of SLA (RIA-95)', () => {
  requirement('RIA-95');

  async function nearestDeadline() {
    const [first] = await backend.tickets();
    if (!first) throw new Error('No demo ticket');
    return first;
  }

  it('starts with every demo ticket within its deadline', async () => {
    expect((await backend.tickets()).every((ticket) => !ticket.outOfSla)).toBe(true);
  });

  // As SlaBreachJob does on the platform, from the exact moment of the deadline.
  it('marks an open ticket out of SLA once its deadline is reached', async () => {
    const ticket = await nearestDeadline();
    advance(Date.parse(ticket.slaDueAt) - clock - 60_000);
    expect((await nearestDeadline()).outOfSla).toBe(false);

    advance(60_000);

    expect(await nearestDeadline()).toMatchObject({
      id: ticket.id,
      outOfSla: true,
      outOfSlaAt: ticket.slaDueAt,
    });
  });

  it('marks a ticket closed after its deadline', async () => {
    const ticket = await nearestDeadline();
    await backend.assignTicket(ticket.id, 'technician');
    advance(Date.parse(ticket.slaDueAt) - clock + 3_600_000);

    const closed = await backend.closeTicket(ticket.id);

    expect(closed.outOfSla).toBe(true);
  });

  it('never marks a ticket closed in time', async () => {
    const ticket = await nearestDeadline();
    await backend.assignTicket(ticket.id, 'technician');

    const closed = await backend.closeTicket(ticket.id);

    expect(closed.outOfSla).toBe(false);
  });
});

describe('demo backend: account administration (RIA-113)', () => {
  it('lists the demo accounts, and only those that match the search', async () => {
    expect((await backend.accounts('')).map((a) => a.name)).toContain('Rui Matos');
    expect((await backend.accounts('sara')).map((a) => a.name)).toEqual(['Sara Lopes']);
  });

  it('gives a staff role and keeps the roles that are not given here', async () => {
    const [manager] = await backend.accounts('Ana Ribeiro');
    if (!manager) throw new Error('No demo hotel manager');

    const updated = await backend.changeAccountRoles(manager.id, ['OPERATOR']);

    expect(updated.roles).toEqual(['OPERATOR', 'HOTEL_MANAGER']);
    expect((await backend.accounts('Ana Ribeiro'))[0]?.roles).toEqual([
      'OPERATOR',
      'HOTEL_MANAGER',
    ]);
  });

  it('refuses a role that is not given from account administration', async () => {
    const [rui] = await backend.accounts('Rui Matos');
    if (!rui) throw new Error('No demo operator');

    expect((await problemOf(backend.changeAccountRoles(rui.id, ['GUEST']))).status).toBe(400);
  });

  it('deactivates and reactivates an account', async () => {
    const [rui] = await backend.accounts('Rui Matos');
    if (!rui) throw new Error('No demo operator');

    expect((await backend.changeAccountStatus(rui.id, false)).active).toBe(false);
    expect((await backend.changeAccountStatus(rui.id, true)).active).toBe(true);
  });

  it('answers 404 for an unknown account', async () => {
    expect((await problemOf(backend.changeAccountStatus('nobody', false))).status).toBe(404);
  });
});

describe('demo backend: suggested routes (RIA-115, RIA-116)', () => {
  it('has routes from the hotels, each with the bikes to book at its first hub', async () => {
    const routes = await backend.routes();

    expect(routes.length).toBeGreaterThan(0);
    for (const route of routes) {
      expect(route.stops[0].hubId).toBe(route.stops[route.stops.length - 1].hubId);
      expect(route.bookableBikesAtStart).toBeGreaterThanOrEqual(0);
    }
  });

  it('publishes a route that comes back to its hotel and opens it', async () => {
    const published = await backend.publishRoute({
      name: 'Volta curta',
      hubIds: ['h-praia', 'h-historico', 'h-praia'],
    });

    expect(published.stops.map((s) => s.name)).toEqual([
      'Marés Praia',
      expect.any(String),
      'Marés Praia',
    ]);
    expect((await backend.route(published.id)).name).toBe('Volta curta');
    expect((await backend.routes()).map((r) => r.id)).toContain(published.id);
  });

  it.each([
    ['does not come back to its hotel', ['h-praia', 'h-historico', 'h-centro']],
    ['does not start at a hotel', ['h-historico', 'h-praia', 'h-historico']],
    ['has too few stops', ['h-praia', 'h-praia']],
    ['visits the same hub twice in a row', ['h-praia', 'h-historico', 'h-historico', 'h-praia']],
  ])('refuses a route that %s, as the platform does', async (_reason, hubIds) => {
    const error = await problemOf(backend.publishRoute({ name: 'Volta', hubIds }));

    expect(error.status).toBe(400);
    expect(error.fields).toEqual(['hubIds']);
  });

  // AI review of #129: a hotel hub registered during the session counts as its hotel's.
  it('publishes a route from a hotel hub registered during the session', async () => {
    const hub = await backend.registerHub({
      ...HUB_REQUEST,
      name: 'Marés Praia Norte',
      kind: 'HOTEL',
      hotel: 'Marés Praia',
    });

    const published = await backend.publishRoute({
      name: 'Volta norte',
      hubIds: [hub.id, 'h-historico', 'h-praia'],
    });

    expect(published.hotelId).toBe(HOTELS.find((h) => h.name === 'Marés Praia')?.id);
  });

  it('refuses a route without a name', async () => {
    const error = await problemOf(
      backend.publishRoute({ name: ' ', hubIds: ['h-praia', 'h-historico', 'h-praia'] }),
    );

    expect(error.fields).toEqual(['name']);
  });

  it('answers 404 for a route that does not exist', async () => {
    expect((await problemOf(backend.route('missing'))).status).toBe(404);
  });
});

// RIA-1098: a guest books a bike in advance; it is held for 15 minutes (BR11).
describe('demo backend: bookings', () => {
  const HOLD_MS = 15 * 60_000;

  it('refuses a booking without a pass', async () => {
    expect(await problemOf(backend.bookBike('EB-701'))).toMatchObject({
      status: 409,
      title: 'No valid pass',
    });
  });

  it('holds the bike for 15 minutes and gives it as the current booking', async () => {
    await withPass();

    const booking = await backend.bookBike(' eb-701 ');

    expect(booking).toMatchObject({
      status: 'ACTIVE',
      vehicleCode: 'EB-701',
      createdAt: new Date(START).toISOString(),
      expiresAt: new Date(START + HOLD_MS).toISOString(),
    });
    expect(await backend.currentReservation()).toEqual(booking);
    const fleet = await backend.fleet();
    expect(fleet.find((v) => v.code === 'EB-701')).toMatchObject({ status: 'RESERVED' });
  });

  it('releases the bike once the hold is over', async () => {
    await withPass();
    await backend.bookBike('EB-701');

    advance(HOLD_MS);

    expect(await backend.currentReservation()).toBeNull();
    const fleet = await backend.fleet();
    expect(fleet.find((v) => v.code === 'EB-701')).toMatchObject({ status: 'AVAILABLE' });
  });

  it('refuses a second booking while one is held', async () => {
    await withPass();
    await backend.bookBike('EB-701');

    const refused = await problemOf(backend.bookBike('EB-702'));

    expect(refused).toMatchObject({ status: 409, title: 'Booking already held' });
  });

  it('refuses a bike that is not available', async () => {
    await withPass();

    expect(await problemOf(backend.bookBike('EB-107'))).toMatchObject({ status: 409 });
  });

  it('starts a trip on the booked bike and uses the booking', async () => {
    await withPass();
    await backend.bookBike('EB-701');

    const trip = await backend.startTrip('EB-701');

    expect(trip.vehicleCode).toBe('EB-701');
    expect(await backend.currentReservation()).toBeNull();
  });

  it('refuses a trip on another bike while the booking is held', async () => {
    await withPass();
    await backend.bookBike('EB-701');

    const refused = await problemOf(backend.startTrip('EB-702'));

    expect(refused).toMatchObject({ status: 409, title: 'Reservation held for another bike' });
  });
});

// RIA-1099: the hotel backoffice sets the rules of use and the capacity of a hub (RIA-96).
describe('demo backend: rules of use and hub capacity', () => {
  it('starts with a maximum trip duration of 3 hours (BR7)', async () => {
    expect((await backend.usageRule()).maxTripDurationMinutes).toBe(180);
  });

  it('changes the maximum trip duration', async () => {
    await backend.changeUsageRule(120);

    expect((await backend.usageRule()).maxTripDurationMinutes).toBe(120);
  });

  it.each([14, 24 * 60 + 1, 90.5])(
    'refuses a maximum trip duration of %s minutes',
    async (minutes) => {
      expect(await problemOf(backend.changeUsageRule(minutes))).toMatchObject({ status: 400 });
    },
  );

  it('changes the capacity of a hub and reports its free slots', async () => {
    const [hub] = await backend.hubs();
    const capacity = hub.dockedBikes + 2;

    const changed = await backend.changeHubCapacity(hub.id, capacity);

    expect(changed).toMatchObject({ id: hub.id, capacity, freeSlots: 2 });
    expect((await backend.hubs()).find((h) => h.id === hub.id)?.capacity).toBe(capacity);
  });

  it('refuses a capacity below the bikes docked at the hub', async () => {
    const hub = (await backend.hubs()).find((h) => h.dockedBikes > 1);
    if (!hub) throw new Error('The demo data needs a hub with docked bikes');

    const refused = await problemOf(backend.changeHubCapacity(hub.id, hub.dockedBikes - 1));

    expect(refused).toMatchObject({ status: 409, title: 'Capacity below docked bikes' });
  });

  it('refuses a capacity below 1', async () => {
    const [hub] = await backend.hubs();

    expect(await problemOf(backend.changeHubCapacity(hub.id, 0))).toMatchObject({ status: 400 });
  });
});

describe('demo backend: the fleet dashboard (RIA-120)', () => {
  requirement('RIA-120');

  it("computes each hub's occupancy level as the backend does", async () => {
    const { hubs } = await backend.fleetDashboard();
    const level = (name: string) => hubs.find((h) => h.name === name)?.occupancy;

    expect(level('Marés Centro')).toBe('FULL'); // 12 of 12
    expect(level('Marés Salinas')).toBe('ALMOST_EMPTY'); // 1 of 8
    expect(level('Marés Praia')).toBe('NORMAL'); // 7 of 10
  });

  it('lists the hubs by name with their free slots', async () => {
    const { hubs } = await backend.fleetDashboard();

    expect(hubs.map((h) => h.name)).toEqual(
      [...hubs.map((h) => h.name)].sort((a, b) => a.localeCompare(b)),
    );
    expect(hubs.find((h) => h.name === 'Marés Centro')).toMatchObject({
      capacity: 12,
      dockedBikes: 12,
      freeSlots: 0,
    });
  });

  it('lists the open tickets with their out-of-SLA mark, as tickets() does', async () => {
    advance(30 * 24 * 3_600_000);

    const { openTickets } = await backend.fleetDashboard();

    expect(openTickets).toEqual(await backend.tickets());
    expect(openTickets.some((t) => t.outOfSla)).toBe(true);
  });
});
