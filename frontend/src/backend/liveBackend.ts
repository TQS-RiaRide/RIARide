import type { Backend } from './Backend';
import { requestJson, type TokenSource } from './http';
import { isProblem } from './problem';
import {
  list,
  parseAccount,
  parseHub,
  parseHubVehicle,
  parseKpis,
  parsePass,
  parseRoute,
  parseStay,
  parseTechnician,
  parseTicket,
  parseTrip,
  parseVehicle,
} from './parse';
import { upsertBy, type RegistryStore } from './registry';
import type { FleetVehicle, Hub, PassPrice, Trip } from './types';

// The base prices seeded by the backend (V4 migration, BR3). There is no endpoint to read them
// yet (RIA-121); the price actually charged comes back in the purchase response.
export const BASE_PASS_PRICES: readonly PassPrice[] = [
  { passType: 'ONE_DAY', priceCents: 1000, depositCents: 5000, currency: 'EUR' },
  { passType: 'THREE_DAY', priceCents: 2500, depositCents: 5000, currency: 'EUR' },
  { passType: 'STAY', priceCents: 4000, depositCents: 5000, currency: 'EUR' },
];

const ACTIVE_TRIP = new Set(['STARTING', 'IN_USE']);

// The admin screen shows one page of accounts; the search narrows it (RIA-113).
const ACCOUNTS_PAGE = 100;

export interface LiveBackendOptions {
  getToken: TokenSource;
  registry: RegistryStore;
  fetchImpl?: typeof fetch;
}

export function createLiveBackend({ getToken, registry, fetchImpl }: LiveBackendOptions): Backend {
  const call = (path: string, options?: Parameters<typeof requestJson>[2]) =>
    requestJson(getToken, path, options, fetchImpl);

  const hubVehicles = async (hubId: string) =>
    list(
      await call(`/api/v1/hubs/${encodeURIComponent(hubId)}/vehicles`),
      parseHubVehicle,
      'vehicles',
    );

  // RIA-107: every hub, with the occupancy the platform reports.
  const listHubs = async (): Promise<Hub[]> => list(await call('/api/v1/hubs'), parseHub, 'hubs');

  const trip = async (id: string): Promise<Trip> =>
    parseTrip(await call(`/api/v1/trips/${encodeURIComponent(id)}`));

  return {
    mode: 'live',

    async signUpGuest(request) {
      await call('/api/v1/guests', { method: 'POST', body: request, anonymous: true });
    },

    async passPrices() {
      return [...BASE_PASS_PRICES];
    },

    // RIA-117: the pass as it is on the platform (bought anywhere, activated by the first trip);
    // 404 means the guest holds none.
    async currentPass() {
      try {
        return parsePass(await call('/api/v1/passes/current'));
      } catch (error) {
        if (isProblem(error, 404)) return null;
        throw error;
      }
    },

    async buyPass(passType, paymentMethod, idempotencyKey) {
      const pass = parsePass(
        await call('/api/v1/passes', {
          method: 'POST',
          body: { passType, paymentMethod },
          headers: { 'Idempotency-Key': idempotencyKey },
        }),
      );
      registry.update((current) => ({ ...current, pass }));
      return pass;
    },

    async hubs() {
      return listHubs();
    },

    hubVehicles,

    async startTrip(vehicleCode) {
      const started = parseTrip(
        await call('/api/v1/trips', { method: 'POST', body: { vehicleCode } }),
      );
      registry.update((current) => ({
        ...current,
        tripIds: [started.id, ...current.tripIds.filter((id) => id !== started.id)],
      }));
      return started;
    },

    trip,

    async endTrip(id, hubId) {
      return parseTrip(
        await call(`/api/v1/trips/${encodeURIComponent(id)}/end`, {
          method: 'POST',
          body: { hubId },
        }),
      );
    },

    async myTrips() {
      const results = await Promise.allSettled(registry.read().tripIds.map(trip));
      return results.flatMap((result) => (result.status === 'fulfilled' ? [result.value] : []));
    },

    async fleet() {
      const hubs = await listHubs();
      const known = registry.read().vehicles;
      const perHub = await Promise.all(
        hubs.map(async (hub) => {
          try {
            return (await hubVehicles(hub.id)).map((vehicle): FleetVehicle => ({
              ...vehicle,
              id: known.find((k) => k.code === vehicle.code)?.id ?? null,
              hubId: hub.id,
              hubName: hub.name,
            }));
          } catch {
            return [];
          }
        }),
      );
      return perHub.flat();
    },

    async registerHub(request) {
      const hub = parseHub(await call('/api/v1/hubs', { method: 'POST', body: request }));
      registry.update((current) => ({
        ...current,
        hubs: upsertBy(current.hubs, hub, (a, b) => a.id === b.id),
      }));
      return hub;
    },

    async registerVehicle(hubId, code) {
      const vehicle = parseVehicle(
        await call(`/api/v1/hubs/${encodeURIComponent(hubId)}/vehicles`, {
          method: 'POST',
          body: { code, type: 'E_BIKE' },
        }),
      );
      registry.update((current) => ({
        ...current,
        vehicles: upsertBy(
          current.vehicles,
          { id: vehicle.id, code: vehicle.code, hubId: vehicle.hubId },
          (a, b) => a.id === b.id,
        ),
      }));
      return vehicle;
    },

    async changeVehicleStatus(vehicleId, status) {
      return parseVehicle(
        await call(`/api/v1/vehicles/${encodeURIComponent(vehicleId)}/status`, {
          method: 'PUT',
          body: { status },
        }),
      );
    },

    async tickets() {
      return registry.read().tickets;
    },

    async openTicket(request) {
      const ticket = parseTicket(await call('/api/v1/tickets', { method: 'POST', body: request }));
      registry.update((current) => ({
        ...current,
        tickets: upsertBy(current.tickets, ticket, (a, b) => a.id === b.id),
      }));
      return ticket;
    },

    async technicians() {
      return list(await call('/api/v1/technicians'), parseTechnician, 'technicians');
    },

    async assignTicket(ticketId, technicianId) {
      const ticket = parseTicket(
        await call(`/api/v1/tickets/${encodeURIComponent(ticketId)}/technician`, {
          method: 'PUT',
          body: { technicianId },
        }),
      );
      registry.update((current) => ({
        ...current,
        tickets: upsertBy(current.tickets, ticket, (a, b) => a.id === b.id),
      }));
      return ticket;
    },

    async myTickets() {
      return list(await call('/api/v1/tickets/assigned-to-me'), parseTicket, 'tickets');
    },

    async closeTicket(ticketId) {
      const ticket = parseTicket(
        await call(`/api/v1/tickets/${encodeURIComponent(ticketId)}/close`, { method: 'POST' }),
      );
      // The list kept in this browser holds open tickets only.
      registry.update((current) => ({
        ...current,
        tickets: current.tickets.filter((t) => t.id !== ticket.id),
      }));
      return ticket;
    },

    async routes() {
      return list(await call('/api/v1/routes'), parseRoute, 'routes');
    },

    async route(id) {
      return parseRoute(await call(`/api/v1/routes/${encodeURIComponent(id)}`));
    },

    async publishRoute(request) {
      return parseRoute(await call('/api/v1/routes', { method: 'POST', body: request }));
    },

    async stays() {
      return registry.read().stays;
    },

    async registerStay(request) {
      const stay = parseStay(await call('/api/v1/stays', { method: 'POST', body: request }));
      registry.update((current) => ({
        ...current,
        stays: upsertBy(current.stays, stay, (a, b) => a.id === b.id),
      }));
      return stay;
    },

    async accounts(search) {
      const query = new URLSearchParams({ search: search.trim(), max: String(ACCOUNTS_PAGE) });
      return list(
        await call(`/api/v1/admin/accounts?${query.toString()}`),
        parseAccount,
        'accounts',
      );
    },

    async changeAccountRoles(accountId, roles) {
      return parseAccount(
        await call(`/api/v1/admin/accounts/${encodeURIComponent(accountId)}/roles`, {
          method: 'PUT',
          body: { roles },
        }),
      );
    },

    async changeAccountStatus(accountId, active) {
      return parseAccount(
        await call(`/api/v1/admin/accounts/${encodeURIComponent(accountId)}/status`, {
          method: 'PUT',
          body: { active },
        }),
      );
    },

    async kpis() {
      return parseKpis(await call('/api/v1/kpis'));
    },

    async techMetrics() {
      return null;
    },
  };
}

export function isActiveTrip(trip: Trip): boolean {
  return ACTIVE_TRIP.has(trip.status);
}
