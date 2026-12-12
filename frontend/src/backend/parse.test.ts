import { describe, expect, it } from 'vitest';
import { requirement } from '../test/xray';
import {
  InvalidResponseError,
  list,
  parseFleetDashboard,
  parseHub,
  parseHubVehicle,
  parseListedVehicle,
  parsePass,
  parsePassRecord,
  parseReservation,
  parseStay,
  parseTicket,
  parseTrip,
  parseVehicle,
} from './parse';

const PASS = {
  id: 'p-1',
  passType: 'STAY',
  status: 'INACTIVE',
  priceCents: 4000,
  depositCents: 5000,
  currency: 'EUR',
};

const HUB = {
  id: 'h-1',
  name: 'Farol da Barra',
  kind: 'TOURIST_SPOT',
  latitude: 40.64,
  longitude: -8.74,
  capacity: 6,
};

const TRIP = {
  id: 'trip-1',
  status: 'STARTING',
  vehicleCode: 'EB-101',
  requestedAt: '2026-11-25T10:00:00Z',
};

const TICKET = {
  id: 't-1',
  vehicleCode: 'EB-101',
  status: 'OPEN',
  description: 'Flat tyre.',
  openedAt: '2026-11-25T10:00:00Z',
  slaDueAt: '2026-11-26T10:00:00Z',
  vehicleStatus: 'MAINTENANCE',
};

const STAY = {
  id: 's-1',
  hotelId: 'hotel-1',
  guestName: 'Ana Ficticia',
  stayCode: 'PRAIA-7K4Q',
  checkIn: '2026-11-24',
  checkOut: '2026-11-27',
  status: 'ACTIVE',
};

describe('parsePass', () => {
  it('accepts a well-formed pass', () => {
    expect(parsePass(PASS)).toEqual(PASS);
  });

  describe('validity dates (RIA-117)', () => {
    requirement('RIA-117');

    // RIA-117: activatedAt and expiresAt are null until the first trip (BR4).
    it('reads when the pass was activated, when it expires and when the stay ends', () => {
      const active = {
        ...PASS,
        status: 'ACTIVE',
        activatedAt: '2026-11-25T10:00:00Z',
        expiresAt: '2026-11-26T10:00:00Z',
        stayEndsAt: '2026-11-29T00:00:00Z',
      };

      expect(parsePass(active)).toEqual(active);
      expect(parsePass({ ...PASS, activatedAt: null, expiresAt: null })).toMatchObject({
        activatedAt: undefined,
        expiresAt: undefined,
      });
    });
  });

  it.each([
    ['a null body', null],
    ['an array', [PASS]],
    ['a missing id', { ...PASS, id: undefined }],
    ['an unknown pass type', { ...PASS, passType: 'WEEK' }],
    ['an unknown status', { ...PASS, status: 'LOST' }],
    ['a price that is not a number', { ...PASS, priceCents: '1000' }],
    ['a price that is not finite', { ...PASS, priceCents: Number.NaN }],
  ])('rejects %s', (_label, body) => {
    expect(() => parsePass(body)).toThrow(InvalidResponseError);
  });

  it('names what was invalid', () => {
    expect(() => parsePass(null)).toThrow('The backend returned an invalid pass');
  });
});

// Bug RIA-1140: a pass in the guest's history says what happened to its deposit (BR5).
describe('parsePassRecord', () => {
  requirement('RIA-118');

  const record = {
    id: 'p-1',
    passType: 'ONE_DAY',
    status: 'CLOSED',
    priceCents: 1000,
    depositCents: 5000,
    currency: 'EUR',
  };

  it.each(['HELD', 'REFUNDED', 'WITHHELD', 'REFUND_FAILED'])('reads a %s deposit', (status) => {
    expect(parsePassRecord({ ...record, depositStatus: status }).depositStatus).toBe(status);
  });

  it('rejects a deposit state it does not know, or none', () => {
    expect(() => parsePassRecord({ ...record, depositStatus: 'LOST' })).toThrow('invalid pass');
    expect(() => parsePassRecord(record)).toThrow('invalid pass');
  });
});

describe('parseHub', () => {
  it('assumes an empty hub when occupancy is missing', () => {
    expect(parseHub(HUB)).toEqual({ ...HUB, hotel: null, dockedBikes: 0, freeSlots: 6 });
  });

  it('keeps the hotel and occupancy when given', () => {
    const hub = parseHub({ ...HUB, hotel: 'Marés Praia', dockedBikes: 4, freeSlots: 2 });

    expect(hub).toMatchObject({ hotel: 'Marés Praia', dockedBikes: 4, freeSlots: 2 });
  });

  it('rejects an unknown hub kind', () => {
    expect(() => parseHub({ ...HUB, kind: 'PARKING' })).toThrow(InvalidResponseError);
  });
});

// RIA-1135: the operator's fleet list carries each bike's latest reading.
describe('parseListedVehicle', () => {
  it('reads the lock state, the reported hub and the time of the latest reading', () => {
    const vehicle = parseListedVehicle({
      code: 'EB-1',
      type: 'E_BIKE',
      status: 'AVAILABLE',
      hubId: 'h-praia',
      lockState: 'LOCKED',
      reportedHubId: 'h-centro',
      lastTelemetryAt: '2026-12-11T10:00:00Z',
    });

    expect(vehicle).toMatchObject({
      hubId: 'h-praia',
      lockState: 'LOCKED',
      reportedHubId: 'h-centro',
      lastTelemetryAt: '2026-12-11T10:00:00Z',
    });
  });

  it('treats a missing or unknown reading as unknown', () => {
    const vehicle = parseListedVehicle({
      code: 'EB-1',
      type: 'E_BIKE',
      status: 'AVAILABLE',
      lockState: 'JAMMED',
    });

    expect(vehicle).toMatchObject({ lockState: null, reportedHubId: null, lastTelemetryAt: null });
  });
});

describe('parseHubVehicle', () => {
  it('reads a bookable bike', () => {
    expect(
      parseHubVehicle({
        id: 'v-1',
        code: 'EB-1',
        type: 'E_BIKE',
        status: 'AVAILABLE',
        batteryPct: 80,
        bookable: true,
      }),
    ).toEqual({
      id: 'v-1',
      code: 'EB-1',
      type: 'E_BIKE',
      status: 'AVAILABLE',
      batteryPct: 80,
      bookable: true,
    });
  });

  it('treats a missing battery as unknown and a missing flag as not bookable', () => {
    const vehicle = parseHubVehicle({ code: 'EB-1', type: 'E_BIKE', status: 'AVAILABLE' });

    expect(vehicle.id).toBeNull();
    expect(vehicle.batteryPct).toBeNull();
    expect(vehicle.bookable).toBe(false);
  });

  it('rejects an unknown vehicle type', () => {
    expect(() => parseHubVehicle({ code: 'EB-1', type: 'SCOOTER', status: 'AVAILABLE' })).toThrow(
      InvalidResponseError,
    );
  });
});

describe('parseVehicle', () => {
  it('reads a vehicle with an optional hub', () => {
    expect(
      parseVehicle({ id: 'v-1', code: 'EB-1', type: 'E_BIKE', status: 'IN_USE', hubId: null }),
    ).toEqual({
      id: 'v-1',
      code: 'EB-1',
      type: 'E_BIKE',
      status: 'IN_USE',
      hubId: null,
      batteryPct: null,
    });
  });

  it('rejects an unknown status', () => {
    expect(() =>
      parseVehicle({ id: 'v-1', code: 'EB-1', type: 'E_BIKE', status: 'STOLEN' }),
    ).toThrow(InvalidResponseError);
  });
});

describe('parseTrip', () => {
  it('reads a starting trip with no start, end or hub yet', () => {
    expect(parseTrip(TRIP)).toEqual({
      ...TRIP,
      startedAt: null,
      endedAt: null,
      endHubId: null,
    });
  });

  it('rejects a trip without a vehicle code', () => {
    expect(() => parseTrip({ ...TRIP, vehicleCode: 7 })).toThrow(InvalidResponseError);
  });

  // RIA-88: when overtime starts, and how an ended trip's overtime was charged.
  it('reads the overtime start and the overtime charge', () => {
    const trip = parseTrip({
      ...TRIP,
      status: 'ENDED',
      overtimeStartsAt: '2026-11-30T13:00:00Z',
      overtime: { blocks: 2, amountCents: 400, status: 'CHARGED' },
    });

    expect(trip.overtimeStartsAt).toBe('2026-11-30T13:00:00Z');
    expect(trip.overtime).toEqual({ blocks: 2, amountCents: 400, status: 'CHARGED' });
  });

  it('leaves out the overtime of a trip that has none yet', () => {
    const trip = parseTrip({ ...TRIP, overtimeStartsAt: null, overtime: null });

    expect(trip).not.toHaveProperty('overtimeStartsAt');
    expect(trip).not.toHaveProperty('overtime');
  });

  it('rejects an overtime charge with an unknown status', () => {
    expect(() =>
      parseTrip({ ...TRIP, overtime: { blocks: 1, amountCents: 200, status: 'MAYBE' } }),
    ).toThrow(InvalidResponseError);
  });
});

describe('parseTicket', () => {
  it('reads a ticket and defaults maintenancePending to false', () => {
    expect(parseTicket(TICKET)).toEqual({ ...TICKET, maintenancePending: false, outOfSla: false });
  });

  it('keeps a pending maintenance flag', () => {
    expect(
      parseTicket({ ...TICKET, vehicleStatus: 'IN_USE', maintenancePending: true })
        .maintenancePending,
    ).toBe(true);
  });

  // A closed ticket (RIA-94) answers with its bike back in service, so any lifecycle state is read.
  it('reads a closed ticket with its resolution time and its bike available again', () => {
    const closed = parseTicket({
      ...TICKET,
      status: 'CLOSED',
      vehicleStatus: 'AVAILABLE',
      technicianId: 't-bruno',
      assignedAt: '2026-11-30T08:30:00Z',
      resolvedAt: '2026-11-30T10:00:00Z',
    });

    expect(closed).toMatchObject({
      status: 'CLOSED',
      vehicleStatus: 'AVAILABLE',
      resolvedAt: '2026-11-30T10:00:00Z',
    });
  });

  it('leaves out the resolution time of an open ticket', () => {
    expect(parseTicket({ ...TICKET, resolvedAt: null })).not.toHaveProperty('resolvedAt');
  });

  it('rejects an unknown vehicle status', () => {
    expect(() => parseTicket({ ...TICKET, vehicleStatus: 'FLYING' })).toThrow(InvalidResponseError);
  });
});

describe('parseStay', () => {
  it('reads a stay', () => {
    expect(parseStay(STAY)).toEqual(STAY);
  });

  it('rejects an unknown stay status', () => {
    expect(() => parseStay({ ...STAY, status: 'CANCELLED' })).toThrow(InvalidResponseError);
  });
});

describe('list', () => {
  it('parses each entry of an array', () => {
    expect(list([PASS, PASS], parsePass, 'passes')).toHaveLength(2);
  });

  it('rejects a body that is not an array', () => {
    expect(() => list({ items: [] }, parsePass, 'passes')).toThrow(
      'The backend returned an invalid passes',
    );
  });
});

// RIA-1098: a booking holds a bike for the guest for 15 minutes (BR11).
describe('parseReservation', () => {
  const BOOKING = {
    id: 'r-1',
    status: 'ACTIVE',
    vehicleCode: 'EB-701',
    hubId: 'h-1',
    createdAt: '2026-11-30T10:00:00Z',
    expiresAt: '2026-11-30T10:15:00Z',
  };

  it('reads a booking', () => {
    expect(parseReservation(BOOKING)).toEqual(BOOKING);
  });

  it('rejects an unknown status', () => {
    expect(() => parseReservation({ ...BOOKING, status: 'PAUSED' })).toThrow(InvalidResponseError);
  });

  it('rejects a booking without an expiry', () => {
    expect(() => parseReservation({ ...BOOKING, expiresAt: undefined })).toThrow(
      InvalidResponseError,
    );
  });
});

describe('parseTicket: out of SLA (RIA-95)', () => {
  requirement('RIA-95');

  it('keeps the out-of-SLA mark and when it was set', () => {
    expect(
      parseTicket({ ...TICKET, outOfSla: true, outOfSlaAt: '2026-11-26T10:00:30Z' }),
    ).toMatchObject({ outOfSla: true, outOfSlaAt: '2026-11-26T10:00:30Z' });
  });

  it('reads a ticket without the mark as within its deadline', () => {
    const ticket = parseTicket(TICKET);

    expect(ticket.outOfSla).toBe(false);
    expect(ticket).not.toHaveProperty('outOfSlaAt');
  });

  it('reads a null mark time as within its deadline', () => {
    const ticket = parseTicket({ ...TICKET, outOfSla: false, outOfSlaAt: null });

    expect(ticket.outOfSla).toBe(false);
    expect(ticket).not.toHaveProperty('outOfSlaAt');
  });
});

describe('parseFleetDashboard (RIA-120)', () => {
  requirement('RIA-120');

  const DASHBOARD_HUB = {
    id: 'h-1',
    name: 'Marés Centro',
    hotel: 'Marés Centro',
    capacity: 10,
    dockedBikes: 10,
    freeSlots: 0,
    occupancy: 'FULL',
  };

  it('parses the fleet dashboard', () => {
    expect(parseFleetDashboard({ hubs: [DASHBOARD_HUB], openTickets: [TICKET] })).toEqual({
      hubs: [DASHBOARD_HUB],
      openTickets: [{ ...TICKET, maintenancePending: false, outOfSla: false }],
    });
  });

  it('reads a hub without a hotel as a null hotel', () => {
    const { hubs } = parseFleetDashboard({
      hubs: [{ ...DASHBOARD_HUB, hotel: null }],
      openTickets: [],
    });

    expect(hubs[0]?.hotel).toBeNull();
  });

  it('rejects a hub with an unknown occupancy level', () => {
    expect(() =>
      parseFleetDashboard({ hubs: [{ ...DASHBOARD_HUB, occupancy: 'EMPTY' }], openTickets: [] }),
    ).toThrow(InvalidResponseError);
  });

  it('rejects a hub without a capacity', () => {
    expect(() =>
      parseFleetDashboard({
        hubs: [{ ...DASHBOARD_HUB, capacity: undefined }],
        openTickets: [],
      }),
    ).toThrow(InvalidResponseError);
  });

  it('rejects a dashboard without its tickets', () => {
    expect(() => parseFleetDashboard({ hubs: [DASHBOARD_HUB] })).toThrow(InvalidResponseError);
  });
});
