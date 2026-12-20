import type { Backend } from './Backend';
import {
  demoAccounts,
  demoBookable,
  DEMO_HUBS,
  DEMO_KPIS,
  DEMO_PASS_PRICES,
  DEMO_TECH_METRICS,
  DEMO_TECHNICIAN_ID,
  DEMO_TECHNICIANS,
  demoRoutes,
  demoStays,
  demoTickets,
  demoTrips,
  demoVehicles,
  HOTELS,
} from './demoData';
import {
  parseAccount,
  parseHub,
  parsePassPrice,
  parseRoute,
  parseStay,
  parseTechMetrics,
  parseTechnician,
  parseTicket,
  parseTrip,
  parseVehicle,
} from './parse';
import { ProblemError } from './problem';
import { todayInVilaRia } from '../lib/format';
import {
  ASSIGNABLE_ROLES,
  type Account,
  type FleetVehicle,
  type HotelVehicleTypeRule,
  type OccupancyLevel,
  type Hub,
  type HubVehicle,
  type Pass,
  type PassPrice,
  type PublishRouteRequest,
  type PassRecord,
  type Reservation,
  type Stay,
  type SuggestedRoute,
  type Ticket,
  type Trip,
  type UsageRule,
  type Vehicle,
} from './types';

// An in-memory Vila Ria, so every screen can be tried with no backend (npm run dev:demo) and the
// screen tests have data to show. It is a store of fixtures, not a second platform (RIA-1107):
// the data comes from demoData.ts, typed by the OpenAPI schemas and read through the live
// parsers, and a write only records what was sent. It applies no business rule and refuses
// nothing: BR6, BR10, BR11, BR12, prices, the ticket and account rules are the backend's, tested
// there (unit, integration and Cucumber tests). A screen test that needs a refusal overrides the
// method with the problem the API answers.

// The fixed values the API would return, not rules: a booking holds its bike 15 minutes (BR11)
// and a new ticket's deadline is 24 hours later (the SLA).
const HOLD_MS = 15 * 60_000;
const SLA_MS = 24 * 3_600_000;
const DEFAULT_TRIP_MINUTES = 180;

// The backend's StayCode format: 8 characters from an alphabet with no 0, 1, I or O.
const STAY_CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

function stayCode(): string {
  return Array.from(
    { length: 8 },
    () => STAY_CODE_ALPHABET[Math.floor(Math.random() * STAY_CODE_ALPHABET.length)],
  ).join('');
}

export interface DemoBackendOptions {
  /** Delay before each answer, so loading states can be seen (0 in tests). */
  latencyMs?: number;
  now?: () => number;
}

interface DemoState {
  hubs: Hub[];
  vehicles: Vehicle[];
  bookable: Map<string, boolean>;
  prices: PassPrice[];
  pass: Pass | null;
  reservation: Reservation | null;
  usageRule: UsageRule;
  hotelVehicleTypeRules: HotelVehicleTypeRule[];
  trips: Trip[];
  tickets: Ticket[];
  stays: Stay[];
  accounts: Account[];
  routes: SuggestedRoute[];
}

function notFound(what: string): ProblemError {
  return new ProblemError(404, `${what} not found`, `No ${what.toLowerCase()} has this id.`, []);
}

function conflict(title: string): ProblemError {
  return new ProblemError(409, title, null, []);
}

function find<T extends { id: string | null }>(items: readonly T[], id: string, what: string): T {
  const found = items.find((item) => item.id === id);
  if (!found) throw notFound(what);
  return found;
}

// The closed tickets, the last one closed first (RIA-1145).
function closedOf(tickets: readonly Ticket[]): Ticket[] {
  return tickets
    .filter((t) => t.status === 'CLOSED')
    .sort((a, b) => (b.resolvedAt ?? '').localeCompare(a.resolvedAt ?? ''));
}

export function createDemoBackend({
  latencyMs = 380,
  now = Date.now,
}: DemoBackendOptions = {}): Backend {
  const at = (offsetMs = 0) => new Date(now() + offsetMs).toISOString();
  const state: DemoState = {
    hubs: DEMO_HUBS.map(parseHub),
    vehicles: demoVehicles().map(parseVehicle),
    bookable: demoBookable(),
    prices: DEMO_PASS_PRICES.map(parsePassPrice),
    pass: null,
    reservation: null,
    usageRule: { maxTripDurationMinutes: DEFAULT_TRIP_MINUTES, effectiveFrom: at() },
    hotelVehicleTypeRules: HOTELS.map((hotel) => ({
      hotelId: hotel.id,
      hotelName: hotel.name,
      allowedTypes: ['E_BIKE', 'E_SCOOTER'],
      updatedAt: at(),
    })),
    trips: demoTrips(now()).map(parseTrip),
    tickets: demoTickets(now()).map(parseTicket),
    stays: demoStays(now()).map(parseStay),
    accounts: demoAccounts().map(parseAccount),
    routes: demoRoutes(now()).map(parseRoute),
  };

  // The hub the ticket's bike is docked at now, as the API names it (RIA-1145).
  const withHub = (ticket: Ticket): Ticket => {
    const hubId = state.vehicles.find((v) => v.code === ticket.vehicleCode)?.hubId;
    const hubName = state.hubs.find((h) => h.id === hubId)?.name;
    return hubName ? { ...ticket, hubName } : ticket;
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

  const replace = <T extends { id: string | null }>(items: T[], next: T): T[] =>
    items.map((item) => (item.id === next.id ? next : item));

  const vehicleByCode = (code: string): Vehicle => {
    const found = state.vehicles.find((v) => v.code === code.trim().toUpperCase());
    if (!found) throw notFound('Bike');
    return found;
  };

  const setVehicle = (next: Vehicle, bookable = false) => {
    state.vehicles = replace(state.vehicles, next);
    state.bookable.set(next.code, bookable);
  };

  // Sample data only: the live backend's HubOccupancyRule decides.
  const demoOccupancy = (dockedBikes: number, capacity: number): OccupancyLevel => {
    if (dockedBikes >= capacity) return 'FULL';
    return dockedBikes * 5 <= capacity ? 'ALMOST_EMPTY' : 'NORMAL';
  };

  const toHubVehicle = (vehicle: Vehicle): HubVehicle => ({
    id: vehicle.id,
    code: vehicle.code,
    type: vehicle.type,
    status: vehicle.status,
    batteryPct: vehicle.batteryPct,
    bookable: state.bookable.get(vehicle.code) ?? false,
  });

  // The unlock is confirmed when the trip is next read (the trip page polls it), as if telemetry
  // answered at once; the first trip activates the pass (BR4), which then ends with the stay.
  const confirmed = (trip: Trip): Trip => {
    if (trip.status !== 'STARTING') return trip;
    const started: Trip = { ...trip, status: 'IN_USE', startedAt: at() };
    state.trips = replace(state.trips, started);
    if (state.pass?.status === 'INACTIVE') {
      state.pass = {
        ...state.pass,
        status: 'ACTIVE',
        activatedAt: started.startedAt ?? undefined,
        expiresAt: state.pass.stayEndsAt,
      };
    }
    return started;
  };

  // The demo guest is the first demo stay's (Sophie Laurent), the last in the list.
  const demoGuestStay = () => {
    const stay = state.stays[state.stays.length - 1];
    return { checkIn: stay.checkIn, checkOut: stay.checkOut, ended: false };
  };

  // A route's name, hotel and named stops, as the platform derives them from the request.
  const routeDetails = (request: PublishRouteRequest) => {
    const hotel = state.hubs.find((hub) => hub.id === request.hubIds[0])?.hotel;
    return {
      name: request.name.trim(),
      hotelId: HOTELS.find((h) => h.name === hotel)?.id ?? '',
      stops: request.hubIds.map((hubId) => ({
        hubId,
        name: state.hubs.find((hub) => hub.id === hubId)?.name ?? '',
      })),
    };
  };

  return {
    mode: 'demo',

    signUpGuest: () => settle(() => undefined),

    // The demo guest is staying, so adding a code just keeps that stay.
    currentStay: () => settle(demoGuestStay),

    addStay: () => settle(demoGuestStay),

    passPrices: () => settle(() => [...state.prices]),

    changePassPrice(passType, priceCents) {
      return settle(() => {
        const current = state.prices.find((p) => p.passType === passType);
        if (!current) throw notFound('Pass type');
        const changed = { ...current, priceCents };
        state.prices = state.prices.map((p) => (p.passType === passType ? changed : p));
        return changed;
      });
    },

    currentPass: () => settle(() => state.pass),

    // The demo closes no pass, so its history is the pass held now, with the deposit held.
    myPasses: () =>
      settle((): PassRecord[] => (state.pass ? [{ ...state.pass, depositStatus: 'HELD' }] : [])),

    buyPass(passType) {
      return settle(() => {
        const price = state.prices.find((p) => p.passType === passType) ?? state.prices[0];
        const checkOut = state.stays[0]?.checkOut;
        state.pass = {
          id: crypto.randomUUID(),
          passType,
          status: 'INACTIVE',
          priceCents: price.priceCents,
          depositCents: price.depositCents,
          currency: price.currency,
          // The demo guest is the first demo stay's (Sophie Laurent at Marés Praia).
          stayEndsAt: checkOut ? `${checkOut}T23:00:00Z` : undefined,
        };
        return state.pass;
      });
    },

    hubs: () => settle(() => [...state.hubs]),

    hubVehicles(hubId, type) {
      return settle(() => {
        find(state.hubs, hubId, 'Hub');
        return state.vehicles
          .filter((v) => v.hubId === hubId && v.status !== 'RETIRED' && (!type || v.type === type))
          .map(toHubVehicle);
      });
    },

    bookBike(vehicleCode) {
      return settle(() => {
        const vehicle = vehicleByCode(vehicleCode);
        const guestHotel = HOTELS[0];
        const rule = state.hotelVehicleTypeRules.find((r) => r.hotelId === guestHotel?.id);
        if (rule && !rule.allowedTypes.includes(vehicle.type)) {
          throw conflict('Vehicle type not allowed');
        }
        setVehicle({ ...vehicle, status: 'RESERVED' });
        state.reservation = {
          id: crypto.randomUUID(),
          status: 'ACTIVE',
          vehicleCode: vehicle.code,
          hubId: vehicle.hubId ?? '',
          createdAt: at(),
          expiresAt: at(HOLD_MS),
        };
        return state.reservation;
      });
    },

    currentReservation: () => settle(() => state.reservation),

    startTrip(vehicleCode) {
      return settle(() => {
        const vehicle = vehicleByCode(vehicleCode);
        const guestHotel = HOTELS[0];
        const rule = state.hotelVehicleTypeRules.find((r) => r.hotelId === guestHotel?.id);
        if (rule && !rule.allowedTypes.includes(vehicle.type)) {
          throw conflict('Vehicle type not allowed');
        }
        state.reservation = null;
        setVehicle({ ...vehicle, status: 'IN_USE', hubId: null });
        const trip: Trip = {
          id: crypto.randomUUID(),
          status: 'STARTING',
          vehicleCode: vehicle.code,
          requestedAt: at(),
          startedAt: null,
          endedAt: null,
          endHubId: null,
        };
        state.trips = [trip, ...state.trips];
        return trip;
      });
    },

    trip: (id) => settle(() => confirmed(find(state.trips, id, 'Trip'))),

    endTrip(id, hubId) {
      return settle(() => {
        const trip = find(state.trips, id, 'Trip');
        find(state.hubs, hubId, 'Hub');
        const vehicle = state.vehicles.find((v) => v.code === trip.vehicleCode);
        if (vehicle) setVehicle({ ...vehicle, status: 'AVAILABLE', hubId }, true);
        const ended: Trip = { ...trip, status: 'ENDED', endedAt: at(), endHubId: hubId };
        state.trips = replace(state.trips, ended);
        return ended;
      });
    },

    reportProblem(tripId) {
      return settle(() => {
        find(state.trips, tripId, 'Trip');
      });
    },

    myTrips: () => settle(() => [...state.trips]),

    fleet() {
      return settle(() =>
        state.vehicles.map((v): FleetVehicle => ({
          ...toHubVehicle(v),
          hubId: v.hubId,
          hubName: state.hubs.find((h) => h.id === v.hubId)?.name ?? null,
          // The demo bikes report where they are docked, a minute ago (RIA-1135).
          lockState: v.status === 'IN_USE' ? 'UNLOCKED' : v.hubId ? 'LOCKED' : null,
          reportedHubId: v.hubId,
          lastTelemetryAt: v.batteryPct === null ? null : at(-60_000),
          reportedHubName: null,
        })),
      );
    },

    changeHubCapacity(hubId, capacity) {
      return settle(() => {
        const hub = { ...find(state.hubs, hubId, 'Hub'), capacity };
        hub.freeSlots = Math.max(capacity - hub.dockedBikes, 0);
        state.hubs = replace(state.hubs, hub);
        const { id, name, dockedBikes, freeSlots } = hub;
        return { id, name, capacity, dockedBikes, freeSlots };
      });
    },

    usageRule: () => settle(() => state.usageRule),

    changeUsageRule(maxTripDurationMinutes) {
      return settle(() => {
        state.usageRule = { maxTripDurationMinutes, effectiveFrom: at() };
        return state.usageRule;
      });
    },

    hotelVehicleTypeRules: () => settle(() => state.hotelVehicleTypeRules.map((r) => ({ ...r }))),

    changeHotelVehicleTypeRule(hotelId, allowedTypes) {
      return settle(() => {
        if (!allowedTypes.length) {
          throw new ProblemError(
            400,
            'Invalid rule of use',
            'At least one vehicle type must be allowed.',
            [],
          );
        }
        const existing = state.hotelVehicleTypeRules.find((r) => r.hotelId === hotelId);
        if (!existing) {
          throw new ProblemError(404, 'Hotel not found', 'No hotel has that id.', []);
        }
        const updated: HotelVehicleTypeRule = {
          ...existing,
          allowedTypes: [...allowedTypes],
          updatedAt: at(),
        };
        state.hotelVehicleTypeRules = state.hotelVehicleTypeRules.map((r) =>
          r.hotelId === hotelId ? updated : r,
        );
        return updated;
      });
    },

    registerHub(request) {
      return settle(() => {
        const hub: Hub = {
          ...request,
          id: crypto.randomUUID(),
          dockedBikes: 0,
          freeSlots: request.capacity,
        };
        state.hubs = [...state.hubs, hub];
        return hub;
      });
    },

    updateHub(hubId, request) {
      return settle(() => {
        const current = find(state.hubs, hubId, 'Hub');
        const name = request.name.trim();
        if (state.hubs.some((hub) => hub.id !== hubId && hub.name === name)) {
          throw conflict('Hub name already in use');
        }
        const hub: Hub = { ...current, ...request, name };
        state.hubs = state.hubs.map((h) => (h.id === hubId ? hub : h));
        state.routes = state.routes.map((route) => ({
          ...route,
          stops: route.stops.map((stop) => (stop.hubId === hubId ? { ...stop, name } : stop)),
        }));
        return hub;
      });
    },

    removeHub(hubId) {
      return settle(() => {
        const hub = find(state.hubs, hubId, 'Hub');
        if (hub.dockedBikes > 0 || state.vehicles.some((v) => v.hubId === hubId)) {
          throw conflict('Hub has bikes');
        }
        if (state.routes.some((route) => route.stops.some((stop) => stop.hubId === hubId))) {
          throw conflict('Hub on a route');
        }
        state.hubs = state.hubs.filter((h) => h.id !== hubId);
      });
    },

    registerVehicle(hubId, code, type = 'E_BIKE') {
      return settle(() => {
        const vehicle: Vehicle = {
          id: crypto.randomUUID(),
          code: code.trim().toUpperCase(),
          type,
          status: 'AVAILABLE',
          hubId,
          batteryPct: 100,
        };
        state.vehicles = [...state.vehicles, vehicle];
        state.bookable.set(vehicle.code, true);
        return vehicle;
      });
    },

    changeVehicleStatus(vehicleId, status) {
      return settle(() => {
        const vehicle = find(state.vehicles, vehicleId, 'Vehicle');
        const next: Vehicle = {
          ...vehicle,
          status,
          hubId: status === 'RETIRED' ? null : vehicle.hubId,
        };
        setVehicle(next, status === 'AVAILABLE');
        return next;
      });
    },

    relocateVehicle(vehicleId, hubId) {
      return settle(() => {
        const vehicle = find(state.vehicles, vehicleId, 'Vehicle');
        if (vehicle.hubId === hubId) return vehicle;
        const target = find(state.hubs, hubId, 'Hub');
        if (vehicle.status !== 'AVAILABLE' && vehicle.status !== 'MAINTENANCE') {
          throw conflict('Bike cannot be moved');
        }
        if (target.freeSlots <= 0) {
          throw conflict('Hub full');
        }
        const sourceId = vehicle.hubId;
        state.hubs = state.hubs.map((hub) => {
          if (hub.id === sourceId) {
            const dockedBikes = Math.max(hub.dockedBikes - 1, 0);
            return { ...hub, dockedBikes, freeSlots: Math.max(hub.capacity - dockedBikes, 0) };
          }
          if (hub.id === hubId) {
            const dockedBikes = hub.dockedBikes + 1;
            return { ...hub, dockedBikes, freeSlots: Math.max(hub.capacity - dockedBikes, 0) };
          }
          return hub;
        });
        const next: Vehicle = { ...vehicle, hubId };
        setVehicle(next, state.bookable.get(vehicle.code) ?? false);
        return next;
      });
    },

    tickets: () => settle(() => state.tickets.filter((t) => t.status === 'OPEN').map(withHub)),

    fleetDashboard: () =>
      settle(() => ({
        hubs: [...state.hubs]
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
        openTickets: state.tickets
          .filter((t) => t.status === 'OPEN')
          .sort((a, b) => a.slaDueAt.localeCompare(b.slaDueAt)),
      })),

    openTicket(request) {
      return settle(() => {
        const vehicle = vehicleByCode(request.vehicleCode);
        setVehicle({ ...vehicle, status: 'MAINTENANCE' });
        const ticket: Ticket = {
          id: crypto.randomUUID(),
          vehicleCode: vehicle.code,
          status: 'OPEN',
          description: request.description.trim(),
          openedAt: at(),
          slaDueAt: at(SLA_MS),
          vehicleStatus: 'MAINTENANCE',
          maintenancePending: false,
          outOfSla: false,
          ...(request.faultCode ? { faultCode: request.faultCode } : {}),
        };
        state.tickets = [...state.tickets, ticket];
        return ticket;
      });
    },

    technicians: () => settle(() => DEMO_TECHNICIANS.map(parseTechnician)),

    assignTicket(ticketId, technicianId) {
      return settle(() => {
        const assigned: Ticket = {
          ...find(state.tickets, ticketId, 'Ticket'),
          technicianId,
          assignedAt: at(),
        };
        state.tickets = replace(state.tickets, assigned);
        return assigned;
      });
    },

    myTickets: () =>
      settle(() =>
        state.tickets
          .filter((t) => t.status === 'OPEN' && t.technicianId === DEMO_TECHNICIAN_ID)
          .map(withHub),
      ),

    closedTickets: () => settle(() => closedOf(state.tickets)),

    myClosedTickets: () =>
      settle(() => closedOf(state.tickets).filter((t) => t.technicianId === DEMO_TECHNICIAN_ID)),

    closeTicket(ticketId, resolutionNote, damageAttributedToGuest) {
      return settle(() => {
        const current = find(state.tickets, ticketId, 'Ticket');
        const vehicle = state.vehicles.find((v) => v.code === current.vehicleCode);
        if (vehicle) setVehicle({ ...vehicle, status: 'AVAILABLE' }, true);
        const closed: Ticket = {
          ...current,
          status: 'CLOSED',
          resolvedAt: at(),
          vehicleStatus: 'AVAILABLE',
          maintenancePending: false,
          ...(resolutionNote ? { resolutionNote } : {}),
          ...(damageAttributedToGuest && current.linkedToGuest
            ? { damageAttributedToGuest: true }
            : {}),
        };
        state.tickets = replace(state.tickets, closed);
        return closed;
      });
    },

    swapBattery(ticketId, resolutionNote) {
      return settle(() => {
        const current = find(state.tickets, ticketId, 'Ticket');
        const vehicle = state.vehicles.find((v) => v.code === current.vehicleCode);
        if (vehicle) setVehicle({ ...vehicle, status: 'AVAILABLE', batteryPct: 100 }, true);
        const closed: Ticket = {
          ...current,
          status: 'CLOSED',
          resolvedAt: at(),
          vehicleStatus: 'AVAILABLE',
          maintenancePending: false,
          batterySwapped: true,
          ...(resolutionNote ? { resolutionNote } : {}),
        };
        state.tickets = replace(state.tickets, closed);
        return closed;
      });
    },

    routes: () => settle(() => [...state.routes]),

    route: (id) => settle(() => find(state.routes, id, 'Route')),

    publishRoute(request) {
      return settle(() => {
        const route: SuggestedRoute = {
          id: crypto.randomUUID(),
          ...routeDetails(request),
          publishedAt: at(),
          bookableBikesAtStart: 0,
        };
        state.routes = [...state.routes, route];
        return route;
      });
    },

    updateRoute(id, request) {
      return settle(() => {
        const route = { ...find(state.routes, id, 'Route'), ...routeDetails(request) };
        state.routes = state.routes.map((r) => (r.id === id ? route : r));
        return route;
      });
    },

    deleteRoute(id) {
      return settle(() => {
        find(state.routes, id, 'Route');
        state.routes = state.routes.filter((route) => route.id !== id);
      });
    },

    stays: () => settle(() => [...state.stays]),

    checkOutStay: (stayId) =>
      settle(() => {
        const stay = state.stays.find((s) => s.id === stayId);
        if (!stay) throw notFound('Stay');
        const changed: Stay = { ...stay, checkOut: todayInVilaRia(new Date(now())) };
        state.stays = state.stays.map((s) => (s.id === stayId ? changed : s));
        return changed;
      }),

    cancelStay: (stayId) =>
      settle(() => {
        const stay = state.stays.find((s) => s.id === stayId);
        if (!stay) throw notFound('Stay');
        state.stays = state.stays.filter((s) => s.id !== stayId);
        return { ...stay, status: 'CANCELLED' as const };
      }),

    registerStay(request) {
      return settle(() => {
        const stay: Stay = {
          id: crypto.randomUUID(),
          hotelId: request.hotelId,
          guestName: request.guestName.trim(),
          stayCode: stayCode(),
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

    createAccount({ firstName, lastName, email, role }) {
      return settle(() => {
        const account: Account = {
          id: `account-${state.accounts.length + 1}`,
          username: email,
          name: `${firstName} ${lastName}`,
          email,
          active: true,
          roles: [role],
        };
        state.accounts = [...state.accounts, account];
        return { account, temporaryPassword: 'demo-temporary-password' };
      });
    },

    // A PUT of the staff roles: the roles that are not staff roles stay as they were.
    changeAccountRoles(accountId, roles) {
      return settle(() => {
        const current = find(state.accounts, accountId, 'Account');
        const kept = current.roles.filter((role) => !ASSIGNABLE_ROLES.includes(role));
        const changed = { ...current, roles: [...kept, ...roles] };
        state.accounts = replace(state.accounts, changed);
        return changed;
      });
    },

    changeAccountStatus(accountId, active) {
      return settle(() => {
        const changed = { ...find(state.accounts, accountId, 'Account'), active };
        state.accounts = replace(state.accounts, changed);
        return changed;
      });
    },

    // The sample figures stand for whichever month is asked.
    kpis: (month = DEMO_KPIS.month) => settle(() => ({ ...DEMO_KPIS, month })),
    techMetrics: () => settle(() => parseTechMetrics(DEMO_TECH_METRICS)),
  };
}
