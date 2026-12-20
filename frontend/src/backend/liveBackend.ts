import type { Backend } from './Backend';
import { requestJson, type TokenSource } from './http';
import { isProblem } from './problem';
import {
  list,
  parseAccount,
  parseCreatedAccount,
  parseFleetDashboard,
  parseHotelVehicleTypeRule,
  parseHub,
  parseHubCapacity,
  parseHubVehicle,
  parseListedVehicle,
  parseKpis,
  parseTechMetrics,
  parseGuestStay,
  parsePass,
  parsePassRecord,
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
import type { FleetVehicle, Hub, Trip, VehicleType } from './types';

const ACTIVE_TRIP = new Set(['STARTING', 'IN_USE']);

// The admin screen shows one page of accounts; the search narrows it (RIA-113).
const ACCOUNTS_PAGE = 100;

export interface LiveBackendOptions {
  getToken: TokenSource;
  fetchImpl?: typeof fetch;
}

export function createLiveBackend({ getToken, fetchImpl }: LiveBackendOptions): Backend {
  const call = (path: string, options?: Parameters<typeof requestJson>[2]) =>
    requestJson(getToken, path, options, fetchImpl);

  const hubVehicles = async (hubId: string, type?: VehicleType) =>
    list(
      await call(
        `/api/v1/hubs/${encodeURIComponent(hubId)}/vehicles${type ? `?type=${encodeURIComponent(type)}` : ''}`,
      ),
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

    // RIA-1142: the guest's own stay; 404 means this user has no guest account.
    async currentStay() {
      try {
        return parseGuestStay(await call('/api/v1/guests/me/stay'));
      } catch (error) {
        if (isProblem(error, 404)) return null;
        throw error;
      }
    },

    async addStay(stayCode) {
      return parseGuestStay(
        await call('/api/v1/guests/me/stays', {
          method: 'POST',
          body: requestBody('AddStayRequest', { stayCode }),
        }),
      );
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

    // RIA-1140: the history keeps the passes that closed, with their deposit state.
    async myPasses() {
      return list(await call('/api/v1/passes'), parsePassRecord, 'passes');
    },

    async buyPass(passType, paymentMethod, idempotencyKey, expectedTotalCents) {
      return parsePass(
        await call('/api/v1/passes', {
          method: 'POST',
          body: requestBody('PurchasePassRequest', { passType, paymentMethod, expectedTotalCents }),
          headers: { 'Idempotency-Key': idempotencyKey },
        }),
      );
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

    async reportProblem(tripId, description) {
      await call(`/api/v1/trips/${encodeURIComponent(tripId)}/problem`, {
        method: 'POST',
        body: requestBody('ReportProblemRequest', { description }),
      });
    },

    // RIA-1097: every trip of the guest, newest first, whichever device started it.
    async myTrips() {
      return list(await call('/api/v1/trips'), parseTrip, 'trips');
    },

    // Every registered bike (RIA-1139): one in use or retired is at no hub.
    async fleet() {
      const [hubs, vehicles] = await Promise.all([listHubs(), call('/api/v1/vehicles')]);
      const hubNames = new Map(hubs.map((hub) => [hub.id, hub.name]));
      return list(vehicles, parseListedVehicle, 'vehicles').map((vehicle): FleetVehicle => ({
        ...vehicle,
        hubName: hubNames.get(vehicle.hubId ?? '') ?? null,
        // RIA-1135: a hub the bike reports that is not the one it is docked at.
        reportedHubName:
          vehicle.reportedHubId && vehicle.reportedHubId !== vehicle.hubId
            ? (hubNames.get(vehicle.reportedHubId) ?? vehicle.reportedHubId)
            : null,
      }));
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

    async hotelVehicleTypeRules() {
      return list(
        await call('/api/v1/usage-rules/hotels'),
        parseHotelVehicleTypeRule,
        'hotel vehicle type rules',
      );
    },

    async changeHotelVehicleTypeRule(hotelId, allowedTypes) {
      return parseHotelVehicleTypeRule(
        await call(`/api/v1/usage-rules/hotels/${encodeURIComponent(hotelId)}`, {
          method: 'PUT',
          body: JSON.stringify({ allowedTypes }),
        }),
      );
    },

    async registerHub(request) {
      return parseHub(
        await call('/api/v1/hubs', {
          method: 'POST',
          body: requestBody('RegisterHubRequest', request),
        }),
      );
    },

    async updateHub(hubId, request) {
      return parseHub(
        await call(`/api/v1/hubs/${encodeURIComponent(hubId)}`, {
          method: 'PUT',
          body: requestBody('UpdateHubRequest', request),
        }),
      );
    },

    async removeHub(hubId) {
      await call(`/api/v1/hubs/${encodeURIComponent(hubId)}`, { method: 'DELETE' });
    },

    async registerVehicle(hubId, code, type = 'E_BIKE') {
      return parseVehicle(
        await call(`/api/v1/hubs/${encodeURIComponent(hubId)}/vehicles`, {
          method: 'POST',
          body: requestBody('RegisterVehicleRequest', { code, type }),
        }),
      );
    },

    async changeVehicleStatus(vehicleId, status) {
      return parseVehicle(
        await call(`/api/v1/vehicles/${encodeURIComponent(vehicleId)}/status`, {
          method: 'PUT',
          body: requestBody('ChangeVehicleStatusRequest', { status }),
        }),
      );
    },

    async relocateVehicle(vehicleId, hubId) {
      return parseVehicle(
        await call(`/api/v1/vehicles/${encodeURIComponent(vehicleId)}/hub`, {
          method: 'PUT',
          body: requestBody('RelocateVehicleRequest', { hubId }),
        }),
      );
    },

    // The operator dashboard: each hub's occupancy and every open ticket (RIA-120).
    async fleetDashboard() {
      return parseFleetDashboard(await call('/api/v1/fleet-dashboard'));
    },

    // The tickets page's list, with their out-of-SLA mark (RIA-95).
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

    async closeTicket(ticketId, resolutionNote, damageAttributedToGuest) {
      // Nothing to say, no body (RIA-1145, RIA-114).
      const fields = {
        ...(resolutionNote ? { resolutionNote } : {}),
        ...(damageAttributedToGuest ? { damageAttributedToGuest } : {}),
      };
      const body =
        Object.keys(fields).length > 0 ? { body: requestBody('CloseTicketRequest', fields) } : {};
      return parseTicket(
        await call(`/api/v1/tickets/${encodeURIComponent(ticketId)}/close`, {
          method: 'POST',
          ...body,
        }),
      );
    },

    async swapBattery(ticketId, resolutionNote) {
      const body = resolutionNote
        ? { body: requestBody('BatterySwapRequest', { resolutionNote }) }
        : {};
      return parseTicket(
        await call(`/api/v1/tickets/${encodeURIComponent(ticketId)}/battery-swap`, {
          method: 'POST',
          ...body,
        }),
      );
    },

    async closedTickets() {
      return list(await call('/api/v1/tickets/closed'), parseTicket, 'tickets');
    },

    async myClosedTickets() {
      return list(await call('/api/v1/tickets/assigned-to-me/closed'), parseTicket, 'tickets');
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

    // RIA-1106: the stays that have not ended, registered on any device. The codes are only
    // ever held in the query cache, never written to storage (BR1).
    async stays() {
      return list(await call('/api/v1/stays'), parseStay, 'stays');
    },

    async checkOutStay(stayId) {
      return parseStay(
        await call(`/api/v1/stays/${encodeURIComponent(stayId)}/check-out`, { method: 'POST' }),
      );
    },

    async cancelStay(stayId) {
      return parseStay(
        await call(`/api/v1/stays/${encodeURIComponent(stayId)}/cancel`, { method: 'POST' }),
      );
    },

    async registerStay(request) {
      return parseStay(
        await call('/api/v1/stays', {
          method: 'POST',
          body: requestBody('RegisterStayRequest', request),
        }),
      );
    },

    async accounts(search) {
      const query = new URLSearchParams({ search: search.trim(), max: String(ACCOUNTS_PAGE) });
      return list(
        await call(`/api/v1/admin/accounts?${query.toString()}`),
        parseAccount,
        'accounts',
      );
    },

    async createAccount(request) {
      return parseCreatedAccount(
        await call('/api/v1/admin/accounts', {
          method: 'POST',
          body: requestBody('NewAccountRequest', request),
        }),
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

    async kpis(month) {
      const query = month ? `?month=${encodeURIComponent(month)}` : '';
      return parseKpis(await call(`/api/v1/kpis${query}`));
    },

    async techMetrics() {
      return parseTechMetrics(await call('/api/v1/tech-metrics'));
    },
  };
}

export function isActiveTrip(trip: Trip): boolean {
  return ACTIVE_TRIP.has(trip.status);
}
