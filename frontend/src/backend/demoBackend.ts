import type { Backend } from './Backend';
import {
  demoAccounts,
  DEMO_HUBS,
  DEMO_KPIS,
  DEMO_PASS_PRICES,
  DEMO_TECH_METRICS,
  DEMO_ROUTES,
  HOTELS,
  demoStays,
  DEMO_TECHNICIAN_ID,
  DEMO_TECHNICIANS,
  demoTickets,
  demoTrips,
  demoVehicles,
} from './demoData';
import { VILA_RIA_TIME_ZONE } from '../lib/format';
import { ProblemError, type NearbyHub } from './problem';
import {
  ACCOUNT_ROLES,
  ASSIGNABLE_ROLES,
  MIN_BOOKABLE_BATTERY,
  type Account,
  type AccountRole,
  type FleetVehicle,
  type OccupancyLevel,
  type Hub,
  type HubVehicle,
  type Pass,
  type PassPrice,
  type PublishRouteRequest,
  type Reservation,
  type Stay,
  type SuggestedRoute,
  type Ticket,
  type Trip,
  type UsageRule,
  type Vehicle,
} from './types';

// An in-memory Vila Ria that follows the business rules closely enough to try every screen with
// no backend: BR6 one bike at a time, BR10 free slot to end, BR12 20 % battery, idempotent purchase.

const UNLOCK_SECONDS = 2;
// BR11: a booked bike is held for 15 minutes.
const HOLD_MS = 15 * 60_000;
const SLA_HOURS = 24;
const HOUR_MS = 3_600_000;
const PASS_HOURS: Record<Pass['passType'], number | null> = {
  ONE_DAY: 24,
  THREE_DAY: 72,
  STAY: null,
};

/** Midnight in Vila Ria after the check-out day (BR9, RIA-87): when the stay and its pass end. */
export function stayEndsAt(checkOut: string): string {
  const [year, month, day] = checkOut.split('-').map(Number);
  const utcMidnight = Date.UTC(year, month - 1, day + 1);
  // Vila Ria's signed offset from UTC at that moment (summer time included), from its wall clock.
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat('en-GB', {
      timeZone: VILA_RIA_TIME_ZONE,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    })
      .formatToParts(utcMidnight)
      .map((part) => [part.type, Number(part.value)]),
  );
  const wallClock = Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute);
  return new Date(utcMidnight - (wallClock - utcMidnight)).toISOString();
}

/** BR2 and BR4: the first trip activates the pass for its type's duration, never past the stay. */
function activate(pass: Pass, at: string): Pass {
  const hours = PASS_HOURS[pass.passType];
  const ends = [
    hours === null ? null : Date.parse(at) + hours * HOUR_MS,
    pass.stayEndsAt ? Date.parse(pass.stayEndsAt) : null,
  ].filter((end): end is number => end !== null);
  return {
    ...pass,
    status: 'ACTIVE',
    activatedAt: at,
    expiresAt: ends.length === 0 ? undefined : new Date(Math.min(...ends)).toISOString(),
  };
}

const MAX_PRICE_CENTS = 50_000;
// The limits of the maximum trip duration (RIA-96), as the backend's UsageRule: 15 min to 24 h.
const MIN_TRIP_MINUTES = 15;
const MAX_TRIP_MINUTES = 24 * 60;
const DEFAULT_TRIP_MINUTES = 180;

// The hotel of a hub, by the hotel's name, or undefined for a tourist spot or an unknown hub.
function hotelIdOf(hubs: readonly Hub[], hubId: string): string | undefined {
  const hotel = hubs.find((hub) => hub.id === hubId)?.hotel;
  return HOTELS.find((h) => h.name === hotel)?.id;
}

export interface DemoBackendOptions {
  /** Delay before each answer, so loading states can be seen (0 in tests). */
  latencyMs?: number;
  now?: () => number;
}

interface DemoState {
  hubs: Hub[];
  vehicles: Vehicle[];
  prices: PassPrice[];
  pass: Pass | null;
  reservation: Reservation | null;
  usageRule: UsageRule;
  trips: Trip[];
  tickets: Ticket[];
  stays: Stay[];
  accounts: Account[];
  routes: { id: string; name: string; hotelId: string; publishedAt: string; hubIds: string[] }[];
  purchases: Map<string, Pass>;
}

/** Roles in the backend's order, so lists compare and read the same in both adapters. */
function inRoleOrder(roles: Iterable<AccountRole>): AccountRole[] {
  const set = new Set(roles);
  return ACCOUNT_ROLES.filter((role) => set.has(role));
}

function problem(
  status: number,
  title: string,
  detail: string,
  fields: string[] = [],
): ProblemError {
  return new ProblemError(
    status,
    title,
    detail,
    fields.map((name) => ({ name, reason: null })),
  );
}

const MAX_SUGGESTIONS = 3;
const EARTH_RADIUS_METERS = 6_371_000;

/** Straight-line distance between two hubs, rounded to the metre, like the backend (RIA-55). */
function distanceMeters(a: Hub, b: Hub): number {
  const rad = (deg: number) => (deg * Math.PI) / 180;
  const dLat = rad(b.latitude - a.latitude);
  const dLon = rad(b.longitude - a.longitude);
  const h =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(rad(a.latitude)) * Math.cos(rad(b.latitude)) * Math.sin(dLon / 2) ** 2;
  return Math.round(2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(h)));
}

// The backend's StayCode format: 8 characters from an alphabet with no 0, 1, I or O.
const STAY_CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const STAY_CODE_LENGTH = 8;

function stayCode(random: () => number): string {
  return Array.from(
    { length: STAY_CODE_LENGTH },
    () => STAY_CODE_ALPHABET[Math.floor(random() * STAY_CODE_ALPHABET.length)],
  ).join('');
}

// Stripe's test card that is always declined; the demo answers like Stripe test mode would.
const DECLINED_TEST_CARD = 'pm_card_chargeDeclined';

export function createDemoBackend({
  latencyMs = 380,
  now = Date.now,
}: DemoBackendOptions = {}): Backend {
  const state: DemoState = {
    hubs: DEMO_HUBS.map((hub) => ({ ...hub })),
    prices: [...DEMO_PASS_PRICES],
    vehicles: demoVehicles(),
    pass: null,
    reservation: null,
    usageRule: {
      maxTripDurationMinutes: DEFAULT_TRIP_MINUTES,
      effectiveFrom: new Date(now()).toISOString(),
    },
    trips: demoTrips(now()),
    tickets: demoTickets(now()),
    stays: demoStays(now()),
    accounts: demoAccounts(),
    routes: DEMO_ROUTES.map((route) => ({
      ...route,
      hubIds: [...route.hubIds],
      hotelId: hotelIdOf(DEMO_HUBS, route.hubIds[0]) ?? '',
      publishedAt: new Date(now()).toISOString(),
    })),
    purchases: new Map(),
  };

  const findAccount = (accountId: string): Account => {
    const found = state.accounts.find((a) => a.id === accountId);
    if (!found) throw problem(404, 'Account not found', 'No account has this id');
    return found;
  };

  const replaceAccount = (updated: Account): Account => {
    state.accounts = state.accounts.map((a) => (a.id === updated.id ? updated : a));
    return updated;
  };

  const settle = <T>(value: () => T): Promise<T> =>
    new Promise((resolve, reject) => {
      const run = () => {
        try {
          resolve(value());
        } catch (error) {
          reject(error instanceof Error ? error : new Error(String(error)));
        }
      };
      if (latencyMs <= 0) run();
      else setTimeout(run, latencyMs * (0.6 + Math.random() * 0.8));
    });

  const docked = (hubId: string) =>
    state.vehicles.filter(
      (v) => v.hubId === hubId && v.status !== 'IN_USE' && v.status !== 'RETIRED',
    );

  const hubWithOccupancy = (hub: Hub): Hub => {
    const count = docked(hub.id).length;
    return { ...hub, dockedBikes: count, freeSlots: Math.max(hub.capacity - count, 0) };
  };

  // Mirrors the backend's HubOccupancyRule, for the sample data only: the live backend decides.
  const demoOccupancy = (dockedBikes: number, capacity: number): OccupancyLevel => {
    if (dockedBikes >= capacity) return 'FULL';
    return dockedBikes * 5 <= capacity ? 'ALMOST_EMPTY' : 'NORMAL';
  };

  const openTickets = () => {
    markOutOfSla();
    return state.tickets
      .filter((t) => t.status === 'OPEN')
      .sort((a, b) => a.slaDueAt.localeCompare(b.slaDueAt));
  };

  const nearbyHubs = (full: Hub): NearbyHub[] =>
    state.hubs
      .filter((hub) => hub.id !== full.id)
      .map(hubWithOccupancy)
      .filter((hub) => hub.freeSlots > 0)
      .map((hub) => ({
        hubId: hub.id,
        name: hub.name,
        freeSlots: hub.freeSlots,
        distanceMeters: distanceMeters(full, hub),
      }))
      .sort((a, b) => a.distanceMeters - b.distanceMeters)
      .slice(0, MAX_SUGGESTIONS);

  const bookable = (vehicle: Vehicle) =>
    vehicle.status === 'AVAILABLE' && (vehicle.batteryPct ?? 0) >= MIN_BOOKABLE_BATTERY;

  // The platform's route rules (RIA-115): 3 to 12 stops, from a hotel's hub back to that hotel,
  // never the same hub twice in a row, and a name of up to 80 characters.
  const checkedRoute = (request: PublishRouteRequest): string => {
    const invalid = (field: string) =>
      problem(400, 'Invalid route', 'The route is not valid.', [field]);
    const { hubIds } = request;
    if (hubIds.length < 3 || hubIds.length > 12) throw invalid('hubIds');
    if (hubIds.some((id) => !state.hubs.some((hub) => hub.id === id))) throw invalid('hubIds');
    const hotel = hotelIdOf(state.hubs, hubIds[0]);
    if (!hotel || hotelIdOf(state.hubs, hubIds[hubIds.length - 1]) !== hotel) {
      throw invalid('hubIds');
    }
    if (hubIds.some((id, i) => i > 0 && hubIds[i - 1] === id)) throw invalid('hubIds');
    const name = request.name.trim();
    if (name.length === 0 || name.length > 80) throw invalid('name');
    return hotel;
  };

  const toRoute = (route: DemoState['routes'][number]): SuggestedRoute => ({
    id: route.id,
    name: route.name,
    hotelId: route.hotelId,
    publishedAt: route.publishedAt,
    stops: route.hubIds.map((hubId) => ({
      hubId,
      name: state.hubs.find((hub) => hub.id === hubId)?.name ?? '',
    })),
    bookableBikesAtStart: state.vehicles.filter(
      (vehicle) => vehicle.hubId === route.hubIds[0] && bookable(vehicle),
    ).length,
  });

  const toHubVehicle = (vehicle: Vehicle): HubVehicle => ({
    id: vehicle.id,
    code: vehicle.code,
    type: vehicle.type,
    status: vehicle.status,
    batteryPct: vehicle.batteryPct,
    bookable: bookable(vehicle),
  });

  const replaceVehicle = (next: Vehicle) => {
    state.vehicles = state.vehicles.map((v) => (v.id === next.id ? next : v));
  };

  // The booking holding a bike now (BR11); an unused hold that is over frees its bike.
  const currentHold = (): Reservation | null => {
    const held = state.reservation;
    if (!held) return null;
    if (now() < Date.parse(held.expiresAt)) return held;
    const bike = state.vehicles.find((v) => v.code === held.vehicleCode);
    if (bike?.status === 'RESERVED') replaceVehicle({ ...bike, status: 'AVAILABLE' });
    state.reservation = null;
    return null;
  };

  const usablePass = () => {
    if (!state.pass || state.pass.status === 'CLOSED') {
      // A refusal because of the pass's state (Product Owner answer on RIA-142).
      throw problem(409, 'No valid pass', 'Buy a pass before starting a trip.');
    }
  };

  // What SlaBreachJob does on the platform (RIA-95): an open ticket whose deadline has been
  // reached, the exact deadline included, is marked out of SLA once. The demo marks it at its
  // deadline, as if the job ran at that moment.
  const markOutOfSla = () => {
    state.tickets = state.tickets.map((t) =>
      t.status === 'OPEN' && !t.outOfSla && now() >= Date.parse(t.slaDueAt)
        ? { ...t, outOfSla: true, outOfSlaAt: t.slaDueAt }
        : t,
    );
  };

  // A trip is confirmed by telemetry a moment after it is requested.
  const withTelemetry = (trip: Trip): Trip => {
    if (trip.status !== 'STARTING') return trip;
    const elapsed = (now() - Date.parse(trip.requestedAt)) / 1000;
    if (elapsed < UNLOCK_SECONDS) return trip;
    const startedAt = new Date(Date.parse(trip.requestedAt) + UNLOCK_SECONDS * 1000).toISOString();
    const started: Trip = { ...trip, status: 'IN_USE', startedAt };
    state.trips = state.trips.map((t) => (t.id === trip.id ? started : t));
    if (state.pass?.status === 'INACTIVE') state.pass = activate(state.pass, startedAt);
    return started;
  };

  const findTrip = (id: string) => {
    const trip = state.trips.find((t) => t.id === id);
    if (!trip) throw problem(404, 'Trip not found', 'No trip has this id.');
    return withTelemetry(trip);
  };

  return {
    mode: 'demo',

    signUpGuest(request) {
      return settle(() => {
        const known = state.stays.some((s) => s.stayCode === request.stayCode.trim().toUpperCase());
        if (!known)
          throw problem(422, 'Invalid stay code', 'No active stay has this code.', ['stayCode']);
      });
    },

    passPrices: () => settle(() => [...state.prices]),

    // The platform's limits (RIA-121): a whole number of cents from 0.01 EUR to 500.00 EUR.
    changePassPrice(passType, priceCents) {
      return settle(() => {
        if (!Number.isInteger(priceCents) || priceCents < 1 || priceCents > MAX_PRICE_CENTS) {
          throw problem(400, 'Invalid pass price', 'The pass price is not valid.', ['priceCents']);
        }
        const current = state.prices.find((p) => p.passType === passType);
        if (!current) throw problem(404, 'Unknown pass type', 'This pass type does not exist.');
        const changed = { ...current, priceCents };
        state.prices = state.prices.map((p) => (p.passType === passType ? changed : p));
        return changed;
      });
    },

    currentPass: () => settle(() => state.pass),

    buyPass(passType, paymentMethod, idempotencyKey, expectedTotalCents) {
      return settle(() => {
        const earlier = state.purchases.get(idempotencyKey);
        if (earlier) return earlier;
        const price = state.prices.find((p) => p.passType === passType) ?? state.prices[0];
        if (
          expectedTotalCents !== undefined &&
          expectedTotalCents !== price.priceCents + price.depositCents
        ) {
          throw problem(409, 'Pass price changed', 'The price of this pass has changed.');
        }
        if (paymentMethod === DECLINED_TEST_CARD) {
          throw problem(402, 'Payment declined', 'The card was declined. Nothing was charged.');
        }
        if (state.pass && state.pass.status !== 'CLOSED') {
          throw problem(409, 'Pass already open', 'You already have a pass that has not ended.');
        }
        const pass: Pass = {
          id: crypto.randomUUID(),
          passType,
          status: 'INACTIVE',
          priceCents: price.priceCents,
          depositCents: price.depositCents,
          currency: price.currency,
          // The demo guest is the first demo stay's (Sophie Laurent at Marés Praia).
          stayEndsAt: state.stays[0] ? stayEndsAt(state.stays[0].checkOut) : undefined,
        };
        state.purchases.set(idempotencyKey, pass);
        state.pass = pass;
        return pass;
      });
    },

    hubs: () => settle(() => state.hubs.map(hubWithOccupancy)),

    hubVehicles(hubId) {
      return settle(() => {
        currentHold();
        if (!state.hubs.some((h) => h.id === hubId))
          throw problem(404, 'Hub not found', 'No hub has this id.');
        return state.vehicles
          .filter((v) => v.hubId === hubId && v.status !== 'RETIRED')
          .map(toHubVehicle)
          .sort(
            (a, b) =>
              Number(b.bookable) - Number(a.bookable) || (b.batteryPct ?? 0) - (a.batteryPct ?? 0),
          );
      });
    },

    bookBike(vehicleCode) {
      return settle(() => {
        usablePass();
        if (currentHold()) {
          throw problem(409, 'Booking already held', 'Your pass already holds a bike.');
        }
        const vehicle = state.vehicles.find((v) => v.code === vehicleCode.trim().toUpperCase());
        if (!vehicle) throw problem(404, 'Bike not found', 'No bike has this code.');
        if (!bookable(vehicle) || !vehicle.hubId) {
          throw problem(
            409,
            'Bike not available',
            'This bike is not available now. Choose another bike.',
          );
        }
        replaceVehicle({ ...vehicle, status: 'RESERVED' });
        const booking: Reservation = {
          id: crypto.randomUUID(),
          status: 'ACTIVE',
          vehicleCode: vehicle.code,
          hubId: vehicle.hubId,
          createdAt: new Date(now()).toISOString(),
          expiresAt: new Date(now() + HOLD_MS).toISOString(),
        };
        state.reservation = booking;
        return booking;
      });
    },

    currentReservation: () => settle(() => currentHold()),

    startTrip(vehicleCode) {
      return settle(() => {
        usablePass();
        if (
          state.trips.some((t) => {
            const status = withTelemetry(t).status;
            return status === 'STARTING' || status === 'IN_USE';
          })
        ) {
          throw problem(409, 'Trip already in progress', 'Your pass already has a bike in use.');
        }
        const vehicle = state.vehicles.find((v) => v.code === vehicleCode.trim().toUpperCase());
        if (!vehicle) throw problem(404, 'Bike not found', 'No bike has this code.');
        // A trip on the booked bike uses the booking; another bike waits until it is over.
        const held = currentHold();
        if (held && held.vehicleCode !== vehicle.code) {
          throw problem(
            409,
            'Reservation held for another bike',
            'Your booking holds another bike.',
          );
        }
        if (!held && !bookable(vehicle))
          throw problem(
            409,
            'Bike not available',
            'This bike is not available now. Choose another bike.',
          );
        state.reservation = null;
        replaceVehicle({ ...vehicle, status: 'IN_USE', hubId: null });
        const trip: Trip = {
          id: crypto.randomUUID(),
          status: 'STARTING',
          vehicleCode: vehicle.code,
          requestedAt: new Date(now()).toISOString(),
          startedAt: null,
          endedAt: null,
          endHubId: null,
        };
        state.trips = [trip, ...state.trips];
        return trip;
      });
    },

    trip: (id) => settle(() => findTrip(id)),

    endTrip(id, hubId) {
      return settle(() => {
        const trip = findTrip(id);
        if (trip.status !== 'IN_USE')
          throw problem(409, 'Trip not in progress', 'This trip is not in progress.');
        const hub = state.hubs.find((h) => h.id === hubId);
        if (!hub) throw problem(404, 'Hub not found', 'No hub has this id.');
        if (hubWithOccupancy(hub).freeSlots === 0) {
          throw new ProblemError(
            409,
            'Hub full',
            'The hub has no free slot. Choose another hub or free a slot first.',
            [],
            { nearbyHubs: nearbyHubs(hub) },
          );
        }
        const vehicle = state.vehicles.find((v) => v.code === trip.vehicleCode);
        if (vehicle) replaceVehicle({ ...vehicle, status: 'AVAILABLE', hubId });
        const ended: Trip = {
          ...trip,
          status: 'ENDED',
          endedAt: new Date(now()).toISOString(),
          endHubId: hubId,
        };
        state.trips = state.trips.map((t) => (t.id === id ? ended : t));
        return ended;
      });
    },

    myTrips: () => settle(() => state.trips.map(withTelemetry)),

    fleet() {
      return settle(() => {
        currentHold();
        return state.vehicles.map((v): FleetVehicle => ({
          ...toHubVehicle(v),
          hubId: v.hubId,
          hubName: state.hubs.find((h) => h.id === v.hubId)?.name ?? null,
        }));
      });
    },

    changeHubCapacity(hubId, capacity) {
      return settle(() => {
        const hub = state.hubs.find((h) => h.id === hubId);
        if (!hub) throw problem(404, 'Hub not found', 'No hub has this id.');
        if (!Number.isInteger(capacity) || capacity < 1) {
          throw problem(400, 'Invalid hub', 'The capacity is not valid.', ['capacity']);
        }
        const { dockedBikes } = hubWithOccupancy(hub);
        if (capacity < dockedBikes) {
          throw problem(409, 'Capacity below docked bikes', 'More bikes are docked at the hub.');
        }
        state.hubs = state.hubs.map((h) => (h.id === hubId ? { ...h, capacity } : h));
        return {
          id: hub.id,
          name: hub.name,
          capacity,
          dockedBikes,
          freeSlots: capacity - dockedBikes,
        };
      });
    },

    usageRule: () => settle(() => state.usageRule),

    changeUsageRule(maxTripDurationMinutes) {
      return settle(() => {
        if (
          !Number.isInteger(maxTripDurationMinutes) ||
          maxTripDurationMinutes < MIN_TRIP_MINUTES ||
          maxTripDurationMinutes > MAX_TRIP_MINUTES
        ) {
          throw problem(400, 'Invalid rule of use', 'The rules of use are not valid.', [
            'maxTripDurationMinutes',
          ]);
        }
        state.usageRule = { maxTripDurationMinutes, effectiveFrom: new Date(now()).toISOString() };
        return state.usageRule;
      });
    },

    registerHub(request) {
      return settle(() => {
        const name = request.name.trim();
        if (!name) throw problem(400, 'Invalid hub', 'The hub needs a name.', ['name']);
        if (!Number.isInteger(request.capacity) || request.capacity < 1) {
          throw problem(400, 'Invalid hub', 'The capacity must be at least 1.', ['capacity']);
        }
        if (state.hubs.some((h) => h.name.toLowerCase() === name.toLowerCase())) {
          throw problem(409, 'Hub name already in use', 'Another hub has this name.');
        }
        const hub: Hub = {
          ...request,
          name,
          id: crypto.randomUUID(),
          dockedBikes: 0,
          freeSlots: request.capacity,
        };
        state.hubs = [...state.hubs, hub];
        return hub;
      });
    },

    registerVehicle(hubId, code) {
      return settle(() => {
        const normalized = code.trim().toUpperCase();
        if (!/^[A-Z0-9-]{2,32}$/.test(normalized)) {
          throw problem(400, 'Invalid vehicle', 'The vehicle details are not valid.', ['code']);
        }
        const hub = state.hubs.find((h) => h.id === hubId);
        if (!hub) throw problem(404, 'Hub not found', 'No hub has this id.');
        if (state.vehicles.some((v) => v.code === normalized)) {
          throw problem(409, 'Vehicle code already in use', 'Another bike has this code.', [
            'code',
          ]);
        }
        if (hubWithOccupancy(hub).freeSlots === 0)
          throw problem(409, 'Hub full', 'This hub has no free slot.');
        const vehicle: Vehicle = {
          id: crypto.randomUUID(),
          code: normalized,
          type: 'E_BIKE',
          status: 'AVAILABLE',
          hubId,
          batteryPct: 100,
        };
        state.vehicles = [...state.vehicles, vehicle];
        return vehicle;
      });
    },

    changeVehicleStatus(vehicleId, status) {
      return settle(() => {
        const vehicle = state.vehicles.find((v) => v.id === vehicleId);
        if (!vehicle) throw problem(404, 'Vehicle not found', 'No bike has this id.');
        if (vehicle.status === 'RETIRED' || (vehicle.status === 'IN_USE' && status === 'RETIRED')) {
          throw problem(409, 'Status change refused', 'The lifecycle does not allow this change.');
        }
        const next: Vehicle = {
          ...vehicle,
          status,
          hubId: status === 'RETIRED' ? null : vehicle.hubId,
        };
        replaceVehicle(next);
        return next;
      });
    },

    tickets: () => settle(openTickets),

    fleetDashboard: () =>
      settle(() => ({
        hubs: state.hubs
          .map(hubWithOccupancy)
          .sort((a, b) => a.name.localeCompare(b.name))
          .map(({ id, name, hotel, capacity, dockedBikes, freeSlots }) => ({
            id,
            name,
            hotel,
            capacity,
            dockedBikes,
            freeSlots,
            occupancy: demoOccupancy(dockedBikes, capacity),
          })),
        openTickets: openTickets(),
      })),

    openTicket(request) {
      return settle(() => {
        const fields = [
          ...(request.vehicleCode.trim() ? [] : ['vehicleCode']),
          ...(request.description.trim() && request.description.length <= 500
            ? []
            : ['description']),
        ];
        if (fields.length > 0)
          throw problem(400, 'Invalid ticket', 'The ticket has an invalid field.', fields);
        const vehicle = state.vehicles.find(
          (v) => v.code === request.vehicleCode.trim().toUpperCase(),
        );
        if (!vehicle) throw problem(404, 'Vehicle not found', 'No bike has this code.');
        if (vehicle.status === 'RETIRED')
          throw problem(409, 'Ticket refused', 'This bike is retired.');
        const pending = vehicle.status === 'IN_USE';
        if (!pending) replaceVehicle({ ...vehicle, status: 'MAINTENANCE' });
        const opened = now();
        const ticket: Ticket = {
          id: crypto.randomUUID(),
          vehicleCode: vehicle.code,
          status: 'OPEN',
          description: request.description.trim(),
          openedAt: new Date(opened).toISOString(),
          slaDueAt: new Date(opened + SLA_HOURS * 3_600_000).toISOString(),
          vehicleStatus: pending ? 'IN_USE' : 'MAINTENANCE',
          maintenancePending: pending,
          outOfSla: false,
        };
        state.tickets = [...state.tickets, ticket];
        return ticket;
      });
    },

    technicians: () => settle(() => [...DEMO_TECHNICIANS]),

    assignTicket(ticketId, technicianId) {
      return settle(() => {
        const current = state.tickets.find((t) => t.id === ticketId);
        if (!current) throw problem(404, 'Ticket not found', 'No ticket has this id.');
        if (!DEMO_TECHNICIANS.some((t) => t.id === technicianId)) {
          throw problem(422, 'Not a technician', 'This user cannot be given tickets.', [
            'technicianId',
          ]);
        }
        // The same technician keeps the time of the first assignment (RIA-93).
        const assignedAt =
          current.technicianId === technicianId && current.assignedAt
            ? current.assignedAt
            : new Date(now()).toISOString();
        const assigned: Ticket = { ...current, technicianId, assignedAt };
        state.tickets = state.tickets.map((t) => (t.id === ticketId ? assigned : t));
        return assigned;
      });
    },

    myTickets: () =>
      settle(() => {
        markOutOfSla();
        return state.tickets
          .filter((t) => t.status === 'OPEN' && t.technicianId === DEMO_TECHNICIAN_ID)
          .sort((a, b) => a.slaDueAt.localeCompare(b.slaDueAt));
      }),

    // The same rules as the platform (RIA-94): only the demo technician's own open ticket, and the
    // bike returns to service once none of its tickets is open.
    closeTicket(ticketId) {
      return settle(() => {
        const current = state.tickets.find((t) => t.id === ticketId);
        if (!current) throw problem(404, 'Ticket not found', 'No ticket has this id.');
        if (current.technicianId !== DEMO_TECHNICIAN_ID)
          throw problem(
            403,
            'Close refused',
            'Only the technician assigned to the ticket can close it.',
          );
        if (current.status !== 'OPEN')
          throw problem(409, 'Close refused', 'Only an open ticket can be closed.');
        const othersOpen = state.tickets.some(
          (t) => t.id !== ticketId && t.status === 'OPEN' && t.vehicleCode === current.vehicleCode,
        );
        const vehicle = state.vehicles.find((v) => v.code === current.vehicleCode);
        if (vehicle && !othersOpen && vehicle.status === 'MAINTENANCE') {
          replaceVehicle({ ...vehicle, status: 'AVAILABLE' });
        }
        const late = now() >= Date.parse(current.slaDueAt);
        const closed: Ticket = {
          ...current,
          ...(late && !current.outOfSla
            ? { outOfSla: true, outOfSlaAt: new Date(now()).toISOString() }
            : {}),
          status: 'CLOSED',
          resolvedAt: new Date(now()).toISOString(),
          vehicleStatus:
            state.vehicles.find((v) => v.code === current.vehicleCode)?.status ??
            current.vehicleStatus,
          maintenancePending: false,
        };
        state.tickets = state.tickets.map((t) => (t.id === ticketId ? closed : t));
        return closed;
      });
    },

    routes: () => settle(() => state.routes.map(toRoute)),

    route(id) {
      return settle(() => {
        const found = state.routes.find((r) => r.id === id);
        if (!found) throw problem(404, 'Route not found', 'No route has this id.');
        return toRoute(found);
      });
    },

    publishRoute(request) {
      return settle(() => {
        const stored = {
          id: crypto.randomUUID(),
          name: request.name.trim(),
          hubIds: [...request.hubIds],
          hotelId: checkedRoute(request),
          publishedAt: new Date(now()).toISOString(),
        };
        state.routes = [...state.routes, stored];
        return toRoute(stored);
      });
    },

    stays: () => settle(() => [...state.stays]),

    registerStay(request) {
      return settle(() => {
        const hotel = HOTELS.find((h) => h.id === request.hotelId);
        if (!hotel) throw problem(404, 'Hotel not found', 'No hotel of the group has this id.');
        if (!request.guestName.trim())
          throw problem(400, 'Invalid stay', 'The guest name is required.', ['guestName']);
        if (request.checkOut <= request.checkIn) {
          throw problem(422, 'Invalid stay dates', 'The check-out must be after the check-in.', [
            'checkOut',
          ]);
        }
        const stay: Stay = {
          id: crypto.randomUUID(),
          hotelId: hotel.id,
          guestName: request.guestName.trim(),
          stayCode: stayCode(Math.random),
          checkIn: request.checkIn,
          checkOut: request.checkOut,
          status: 'ACTIVE',
        };
        state.stays = [stay, ...state.stays];
        return stay;
      });
    },

    accounts(search) {
      return settle(() => {
        const needle = search.trim().toLowerCase();
        return state.accounts.filter((a) =>
          [a.username, a.name, a.email ?? ''].some((text) => text.toLowerCase().includes(needle)),
        );
      });
    },

    // The same rules as the platform (RIA-113): only staff roles are given here, and the others
    // stay as they are.
    changeAccountRoles(accountId, roles) {
      return settle(() => {
        const current = findAccount(accountId);
        const refused = roles.find((role) => !ASSIGNABLE_ROLES.includes(role));
        if (refused) {
          throw problem(
            400,
            'Role not assignable',
            `The role ${refused} cannot be given from account administration`,
          );
        }
        const kept = current.roles.filter((role) => !ASSIGNABLE_ROLES.includes(role));
        return replaceAccount({ ...current, roles: inRoleOrder([...kept, ...roles]) });
      });
    },

    changeAccountStatus(accountId, active) {
      return settle(() => replaceAccount({ ...findAccount(accountId), active }));
    },

    kpis: () => settle(() => DEMO_KPIS),
    techMetrics: () => settle(() => DEMO_TECH_METRICS),
  };
}
