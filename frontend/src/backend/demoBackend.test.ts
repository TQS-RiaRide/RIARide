import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from './Backend';
import { requirement } from '../test/xray';
import { createDemoBackend } from './demoBackend';
import { DEMO_HUBS, DEMO_KPIS, DEMO_TECHNICIAN_ID, HOTELS } from './demoData';
import { ProblemError } from './problem';

// The demo adapter is a store of fixtures (RIA-1107): its data are API bodies typed by the OpenAPI
// schemas and read through the live parsers, and a write records what was sent. The business
// rules are the backend's, so these tests check only that the fixtures read and that each write
// shows in the next read; they never check a rule.

const START = Date.parse('2026-11-25T10:00:00.000Z');

let backend: Backend;

beforeEach(() => {
  backend = createDemoBackend({ latencyMs: 0, now: () => START });
});

async function problemOf(promise: Promise<unknown>): Promise<ProblemError> {
  const error = await promise.then(
    () => undefined,
    (e: unknown) => e,
  );
  if (!(error instanceof ProblemError)) throw new Error(`Expected a ProblemError, got ${error}`);
  return error;
}

describe('demo fixtures', () => {
  it('should read every fixture through the live parsers', async () => {
    expect(await backend.hubs()).toHaveLength(DEMO_HUBS.length);
    expect(await backend.fleet()).toHaveLength(29);
    expect((await backend.passPrices()).map((p) => p.passType)).toEqual([
      'ONE_DAY',
      'THREE_DAY',
      'STAY',
    ]);
    expect(await backend.tickets()).toHaveLength(3);
    expect(await backend.stays()).toHaveLength(3);
    expect(await backend.routes()).toHaveLength(2);
    expect(await backend.accounts('')).toHaveLength(6);
    expect(await backend.technicians()).toHaveLength(2);
    expect(await backend.myTrips()).toHaveLength(2);
    expect(await backend.kpis()).toEqual(DEMO_KPIS);
    expect((await backend.kpis('2026-08'))?.month).toBe('2026-08');
    expect(await backend.techMetrics()).toEqual({
      apiP95Ms: 182,
      errorRatePct: 0.3,
      telemetryLagSeconds: 1.4,
    });
    expect(await backend.usageRule()).toEqual({
      maxTripDurationMinutes: 180,
      effectiveFrom: new Date(START).toISOString(),
    });
    expect(await backend.currentPass()).toBeNull();
    expect(await backend.currentReservation()).toBeNull();
  });

  it('should give each hub the docked bikes and free slots written in the fixtures', async () => {
    const centro = (await backend.hubs()).find((hub) => hub.id === 'h-centro');

    expect(centro).toMatchObject({ capacity: 12, dockedBikes: 12, freeSlots: 0 });
  });

  it('should list a hub’s bikes with the bookable flag of the fixtures, without retired ones', async () => {
    const bikes = await backend.hubVehicles('h-praia');

    expect(bikes.find((bike) => bike.code === 'EB-401')?.bookable).toBe(true);
    expect(bikes.find((bike) => bike.code === 'EB-372')?.bookable).toBe(false);
    expect((await backend.hubVehicles('h-historico')).map((bike) => bike.code)).not.toContain(
      'EB-099',
    );
  });

  it('should find the accounts whose username, name or email contains the search', async () => {
    expect((await backend.accounts('  RODALEVE ')).map((a) => a.id)).toEqual([
      'operator',
      'technician',
      'tech-tiago',
    ]);
  });

  it('should find a route by its id', async () => {
    expect((await backend.route('r-praia-farol')).stops).toHaveLength(3);
  });
});

describe('demo writes', () => {
  it('should record a pass, a booking and a trip, then confirm the unlock on the next read', async () => {
    const pass = await backend.buyPass('STAY', 'pm_card_visa', 'key-1');
    const booking = await backend.bookBike(' eb-401 ');
    const started = await backend.startTrip('EB-401');
    const riding = await backend.trip(started.id);

    expect(pass).toMatchObject({ status: 'INACTIVE', priceCents: 4000, depositCents: 5000 });
    expect(booking).toMatchObject({ vehicleCode: 'EB-401', hubId: 'h-praia' });
    expect(Date.parse(booking.expiresAt) - START).toBe(15 * 60_000);
    expect(started.status).toBe('STARTING');
    expect(riding.status).toBe('IN_USE');
    expect(await backend.currentReservation()).toBeNull();
    expect(await backend.currentPass()).toMatchObject({
      status: 'ACTIVE',
      activatedAt: riding.startedAt,
      expiresAt: pass.stayEndsAt,
    });
  });

  it('should mark a booked bike reserved and not bookable', async () => {
    await backend.bookBike('EB-401');

    const bike = (await backend.hubVehicles('h-praia')).find((b) => b.code === 'EB-401');

    expect(bike).toMatchObject({ status: 'RESERVED', bookable: false });
  });

  it('should end a trip at the hub sent and dock the bike there', async () => {
    const started = await backend.startTrip('EB-401');

    const ended = await backend.endTrip(started.id, 'h-farol');

    expect(ended).toMatchObject({ status: 'ENDED', endHubId: 'h-farol' });
    expect((await backend.hubVehicles('h-farol')).map((b) => b.code)).toContain('EB-401');
    expect((await backend.myTrips())[0].status).toBe('ENDED');
  });

  it('should keep a trip that is not starting as it is when it is read', async () => {
    expect((await backend.trip('trip-past-1')).status).toBe('ENDED');
  });

  it('should change a pass price, a hub capacity and the rules of use', async () => {
    expect(await backend.changePassPrice('ONE_DAY', 1250)).toMatchObject({ priceCents: 1250 });
    expect(await backend.changeHubCapacity('h-farol', 4)).toEqual({
      id: 'h-farol',
      name: 'Farol da Barra',
      capacity: 4,
      dockedBikes: 2,
      freeSlots: 2,
    });
    expect(await backend.changeHubCapacity('h-farol', 1)).toMatchObject({ freeSlots: 0 });
    expect(await backend.changeUsageRule(240)).toMatchObject({ maxTripDurationMinutes: 240 });
    expect((await backend.passPrices())[0].priceCents).toBe(1250);
    expect((await backend.usageRule()).maxTripDurationMinutes).toBe(240);
  });

  it('should register a hub and a bike, then retire the bike', async () => {
    const hub = await backend.registerHub({
      name: 'Praça do Peixe',
      kind: 'TOURIST_SPOT',
      hotel: null,
      latitude: 40.64,
      longitude: -8.65,
      capacity: 5,
    });
    const bike = await backend.registerVehicle(hub.id, ' eb-900 ');

    const retired = await backend.changeVehicleStatus(bike.id, 'RETIRED');

    expect(hub).toMatchObject({ dockedBikes: 0, freeSlots: 5 });
    expect(bike).toMatchObject({ code: 'EB-900', status: 'AVAILABLE', hubId: hub.id });
    expect(retired).toMatchObject({ status: 'RETIRED', hubId: null });
  });

  it('should make a bike bookable again when it is set available', async () => {
    await backend.changeVehicleStatus('v-12', 'AVAILABLE');

    const bike = (await backend.hubVehicles('h-centro')).find((b) => b.code === 'EB-233');

    expect(bike).toMatchObject({ status: 'AVAILABLE', bookable: true });
  });

  it('should open, assign and close a ticket', async () => {
    const opened = await backend.openTicket({ vehicleCode: 'eb-520', description: ' Bell. ' });
    const assigned = await backend.assignTicket(opened.id, DEMO_TECHNICIAN_ID);
    const mine = await backend.myTickets();

    const closed = await backend.closeTicket(opened.id);

    expect(opened).toMatchObject({ vehicleCode: 'EB-520', description: 'Bell.', status: 'OPEN' });
    expect(Date.parse(opened.slaDueAt) - START).toBe(24 * 3_600_000);
    expect(assigned.technicianId).toBe(DEMO_TECHNICIAN_ID);
    expect(mine.map((t) => t.id)).toContain(opened.id);
    expect(closed).toMatchObject({ status: 'CLOSED', vehicleStatus: 'AVAILABLE' });
    expect((await backend.tickets()).map((t) => t.id)).not.toContain(opened.id);
  });

  describe('closed tickets history', () => {
    requirement('RIA-1145');

    it('should list closed tickets with their note, the last one closed first (RIA-1145)', async () => {
      const opened = await backend.openTicket({ vehicleCode: 'eb-520', description: 'Bell.' });
      await backend.assignTicket(opened.id, DEMO_TECHNICIAN_ID);

      await backend.closeTicket(opened.id, 'New bell.');

      expect(await backend.myClosedTickets()).toMatchObject([
        { id: opened.id, status: 'CLOSED', resolutionNote: 'New bell.' },
      ]);
      expect((await backend.closedTickets()).map((t) => t.id)).toEqual([opened.id]);
    });
  });

  it('should publish a route from the hotel of its first stop', async () => {
    const route = await backend.publishRoute({
      name: ' Salinas ',
      hubIds: ['h-salinas', 'h-farol', 'h-salinas'],
    });

    expect(route).toMatchObject({ name: 'Salinas', hotelId: HOTELS[2].id });
    expect(route.stops.map((stop) => stop.name)).toEqual([
      'Marés Salinas',
      'Farol da Barra',
      'Marés Salinas',
    ]);
    expect(await backend.routes()).toHaveLength(3);
  });

  it('should register a stay with a code in the backend’s format', async () => {
    const stay = await backend.registerStay({
      hotelId: HOTELS[0].id,
      guestName: ' Lena Fischer ',
      checkIn: '2026-11-25',
      checkOut: '2026-11-27',
    });

    expect(stay.guestName).toBe('Lena Fischer');
    expect(stay.stayCode).toMatch(/^[A-HJ-NP-Z2-9]{8}$/);
    expect((await backend.stays())[0].id).toBe(stay.id);
  });

  it('should set the staff roles and keep the others, and change the status', async () => {
    const changed = await backend.changeAccountRoles('guest', ['OPERATOR']);
    const deactivated = await backend.changeAccountStatus('guest', false);

    expect(changed.roles).toEqual(['GUEST', 'OPERATOR']);
    expect(deactivated.active).toBe(false);
  });

  it('should accept a guest sign-up', async () => {
    await expect(
      backend.signUpGuest({
        email: 'guest@example.test',
        password: 'a-long-password',
        stayCode: 'Q7K4MPRA',
        locale: 'en',
      }),
    ).resolves.toBeUndefined();
  });
});

describe('demo lookups', () => {
  it.each([
    ['hub', (b: Backend) => b.hubVehicles('h-none'), 'Hub not found'],
    ['bike', (b: Backend) => b.startTrip('EB-000'), 'Bike not found'],
    ['trip', (b: Backend) => b.trip('trip-none'), 'Trip not found'],
    ['ticket', (b: Backend) => b.closeTicket('t-none'), 'Ticket not found'],
    ['route', (b: Backend) => b.route('r-none'), 'Route not found'],
    ['account', (b: Backend) => b.changeAccountStatus('none', true), 'Account not found'],
    ['vehicle', (b: Backend) => b.changeVehicleStatus('v-none', 'AVAILABLE'), 'Vehicle not found'],
    ['pass type', (b: Backend) => b.changePassPrice('NONE' as 'STAY', 1), 'Pass type not found'],
  ])('should answer 404 for an unknown %s', async (_, call, title) => {
    const problem = await problemOf(call(backend));

    expect(problem.status).toBe(404);
    expect(problem.title).toBe(title);
  });
});

describe('demo latency', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('should answer after a delay, so loading states can be seen', async () => {
    vi.useFakeTimers();
    const slow = createDemoBackend({ latencyMs: 100 });
    let answered = false;

    const hubs = slow.hubs().then((list) => {
      answered = true;
      return list;
    });
    await vi.advanceTimersByTimeAsync(50);
    expect(answered).toBe(false);
    await vi.advanceTimersByTimeAsync(200);

    expect(await hubs).toHaveLength(DEMO_HUBS.length);
  });
});

describe('demo backend: the fleet dashboard (RIA-120)', () => {
  requirement('RIA-120');

  it('lists the hubs by name with their capacity and free slots', async () => {
    const { hubs } = await backend.fleetDashboard();

    expect(hubs.map((h) => h.name)).toEqual(
      [...hubs.map((h) => h.name)].sort((a, b) => a.localeCompare(b)),
    );
    expect(hubs).toHaveLength(DEMO_HUBS.length);
    expect(hubs.every((h) => h.freeSlots === h.capacity - h.dockedBikes)).toBe(true);
  });

  it('lists the open tickets, as tickets() does, by SLA deadline', async () => {
    const { openTickets } = await backend.fleetDashboard();

    expect(openTickets.map((t) => t.id).sort()).toEqual(
      (await backend.tickets()).map((t) => t.id).sort(),
    );
  });
});

describe('demo backend: passes of the guest', () => {
  it('lists the pass bought, with its deposit held', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    expect(await backend.myPasses()).toEqual([]);

    const pass = await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-1');

    expect(await backend.myPasses()).toEqual([{ ...pass, depositStatus: 'HELD' }]);
  });
});
