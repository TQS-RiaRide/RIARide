import type { Backend } from './Backend';
import { requestJson, type TokenSource } from './http';
import { isProblem } from './problem';
import {
  list,
  parseAccount,
  parseHub,
  parseHubCapacity,
  parseHubVehicle,
  parseKpis,
  parseTechMetrics,
  parsePass,
  parseReservation,
  parsePassPrice,
  parseRoute,
  parseStay,
  parseTechnician,
  parseTicket,
  parseTrip,
  parseUsageRule,
  parseVehicle,
} from './parse';
import { requestBody } from './api';
import { upsertBy, type RegistryStore } from './registry';
import type { FleetVehicle, Hub, Trip } from './types';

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
      await call('/api/v1/guests', {
        method: 'POST',
        body: requestBody('SignUpGuestRequest', request),
        anonymous: true,
      });
    },

    // RIA-121: public, as the landing page shows them before login.
    async passPrices() {
      return list(
        await call('/api/v1/pass-prices', { anonymous: true }),
        parsePassPrice,
        'pass prices',
      );
    },

    async changePassPrice(passType, priceCents) {
      return parsePassPrice(
        await call(`/api/v1/pass-prices/${encodeURIComponent(passType)}`, {
          method: 'PUT',
          body: requestBody('PassPriceRequest', { priceCents }),
        }),
      );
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

    async buyPass(passType, paymentMethod, idempotencyKey, expectedTotalCents) {
      const pass = parsePass(
        await call('/api/v1/passes', {
          method: 'POST',
          body: requestBody('PurchasePassRequest', { passType, paymentMethod, expectedTotalCents }),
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

    async bookBike(vehicleCode) {
      return parseReservation(
        await call('/api/v1/reservations', {
          method: 'POST',
          body: requestBody('BookBikeRequest', { vehicleCode }),
        }),
      );
    },

    // RIA-1098: read from the API, so the held bike shows on any device and after a reload.
    async currentReservation() {
      try {
        return parseReservation(await call('/api/v1/reservations/current'));
      } catch (error) {
        if (isProblem(error, 404)) return null;
        throw error;
      }
    },

    async startTrip(vehicleCode) {
      return parseTrip(
        await call('/api/v1/trips', {
          method: 'POST',
          body: requestBody('StartTripRequest', { vehicleCode }),
        }),
      );
    },

    trip,

    async endTrip(id, hubId) {
      return parseTrip(
        await call(`/api/v1/trips/${encodeURIComponent(id)}/end`, {
          method: 'POST',
          body: requestBody('EndTripRequest', { hubId }),
        }),
      );
    },

    // RIA-1097: every trip of the guest, newest first, whichever device started it.
    async myTrips() {
      return list(await call('/api/v1/trips'), parseTrip, 'trips');
    },

    async fleet() {
      const hubs = await listHubs();
      const known = registry.read().vehicles;
      const perHub = await Promise.all(
        hubs.map(async (hub) => {
          try {
            return (await hubVehicles(hub.id)).map((vehicle): FleetVehicle => ({
              ...vehicle,
              id: vehicle.id ?? known.find((k) => k.code === vehicle.code)?.id ?? null,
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

    async changeHubCapacity(hubId, capacity) {
      return parseHubCapacity(
        await call(`/api/v1/hubs/${encodeURIComponent(hubId)}/capacity`, {
          method: 'PUT',
          body: requestBody('ChangeHubCapacityRequest', { capacity }),
        }),
      );
    },

    async usageRule() {
      return parseUsageRule(await call('/api/v1/usage-rules'));
    },

    async changeUsageRule(maxTripDurationMinutes) {
      return parseUsageRule(
        await call('/api/v1/usage-rules', {
          method: 'PUT',
          body: requestBody('UsageRuleRequest', { maxTripDurationMinutes }),
        }),
      );
    },

    async registerHub(request) {
      const hub = parseHub(
        await call('/api/v1/hubs', {
          method: 'POST',
          body: requestBody('RegisterHubRequest', request),
        }),
      );
      registry.update((current) => ({
        ...current,
        hubs: upsertBy(current.hubs, hub, (a, b) => a.id === b.id),
      }));
      return hub;
    },

    async updateHub(hubId, request) {
      const hub = parseHub(
        await call(`/api/v1/hubs/${encodeURIComponent(hubId)}`, {
          method: 'PUT',
          body: requestBody('UpdateHubRequest', request),
        }),
      );
      registry.update((current) => ({
        ...current,
        hubs: upsertBy(current.hubs, hub, (a, b) => a.id === b.id),
      }));
      return hub;
    },

    async removeHub(hubId) {
      await call(`/api/v1/hubs/${encodeURIComponent(hubId)}`, { method: 'DELETE' });
      registry.update((current) => ({
        ...current,
        hubs: current.hubs.filter((hub) => hub.id !== hubId),
      }));
    },

    async registerVehicle(hubId, code) {
      const vehicle = parseVehicle(
        await call(`/api/v1/hubs/${encodeURIComponent(hubId)}/vehicles`, {
          method: 'POST',
          body: requestBody('RegisterVehicleRequest', { code, type: 'E_BIKE' }),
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
          body: requestBody('ChangeVehicleStatusRequest', { status }),
        }),
      );
    },

    // The dashboard's open tickets, with their out-of-SLA mark (RIA-95).
    async tickets() {
      return list(await call('/api/v1/tickets'), parseTicket, 'tickets');
    },

    async openTicket(request) {
      return parseTicket(
        await call('/api/v1/tickets', {
          method: 'POST',
          body: requestBody('OpenTicketRequest', request),
        }),
      );
    },

    async technicians() {
      return list(await call('/api/v1/technicians'), parseTechnician, 'technicians');
    },

    async assignTicket(ticketId, technicianId) {
      return parseTicket(
        await call(`/api/v1/tickets/${encodeURIComponent(ticketId)}/technician`, {
          method: 'PUT',
          body: requestBody('AssignTechnicianRequest', { technicianId }),
        }),
      );
    },

    async myTickets() {
      return list(await call('/api/v1/tickets/assigned-to-me'), parseTicket, 'tickets');
    },

    async closeTicket(ticketId) {
      return parseTicket(
        await call(`/api/v1/tickets/${encodeURIComponent(ticketId)}/close`, { method: 'POST' }),
      );
    },

    async routes() {
      return list(await call('/api/v1/routes'), parseRoute, 'routes');
    },

    async route(id) {
      return parseRoute(await call(`/api/v1/routes/${encodeURIComponent(id)}`));
    },

    async publishRoute(request) {
      return parseRoute(
        await call('/api/v1/routes', {
          method: 'POST',
          body: requestBody('PublishRouteRequest', request),
        }),
      );
    },

    async updateRoute(id, request) {
      return parseRoute(
        await call(`/api/v1/routes/${encodeURIComponent(id)}`, {
          method: 'PUT',
          body: requestBody('PublishRouteRequest', request),
        }),
      );
    },

    async deleteRoute(id) {
      await call(`/api/v1/routes/${encodeURIComponent(id)}`, { method: 'DELETE' });
    },

    async stays() {
      return registry.read().stays;
    },

    async registerStay(request) {
      const stay = parseStay(
        await call('/api/v1/stays', {
          method: 'POST',
          body: requestBody('RegisterStayRequest', request),
        }),
      );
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
          body: requestBody('ChangeRolesRequest', { roles }),
        }),
      );
    },

    async changeAccountStatus(accountId, active) {
      return parseAccount(
        await call(`/api/v1/admin/accounts/${encodeURIComponent(accountId)}/status`, {
          method: 'PUT',
          body: requestBody('ChangeStatusRequest', { active }),
        }),
      );
    },

    async kpis() {
      return parseKpis(await call('/api/v1/kpis'));
    },

    async techMetrics() {
      return parseTechMetrics(await call('/api/v1/tech-metrics'));
    },
  };
}

export function isActiveTrip(trip: Trip): boolean {
  return ACTIVE_TRIP.has(trip.status);
}
