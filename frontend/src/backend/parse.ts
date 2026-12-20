import type {
  Account,
  AccountRole,
  CreatedAccount,
  GuestStay,
  HotelKpis,
  HotelVehicleTypeRule,
  DashboardHub,
  FleetDashboard,
  Hub,
  HubCapacity,
  HubVehicle,
  ListedVehicle,
  Kpis,
  TechMetrics,
  Pass,
  PassPrice,
  PassRecord,
  PassStatus,
  PassType,
  Reservation,
  ReservationStatus,
  Stay,
  SuggestedRoute,
  Technician,
  Ticket,
  Trip,
  TripStatus,
  UsageRule,
  Vehicle,
  VehicleStatus,
  VehicleType,
} from './types';
import {
  ACCOUNT_ROLES,
  OCCUPANCY_LEVELS,
  DEPOSIT_STATUSES,
  OVERTIME_STATUSES,
  PASS_TYPES,
  VEHICLE_STATUSES,
  VEHICLE_TYPES,
} from './types';
import type { ApiFields, ApiSchemas } from './api';

// Bodies come from outside the app, so each one is checked before the UI uses it. Each parser
// names the OpenAPI schema it reads (api.ts), so it can only read fields the API documents.

export class InvalidResponseError extends Error {
  constructor(what: string) {
    super(`The backend returned an invalid ${what}`);
    this.name = 'InvalidResponseError';
  }
}

function object<K extends keyof ApiSchemas>(value: unknown, what: string): ApiFields<K> {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) {
    throw new InvalidResponseError(what);
  }
  return value as ApiFields<K>;
}

type Fields = Readonly<Record<string, unknown>>;

function str<R extends Fields>(record: R, key: keyof R & string, what: string): string {
  const value = record[key];
  if (typeof value !== 'string') throw new InvalidResponseError(what);
  return value;
}

function optStr<R extends Fields>(record: R, key: keyof R & string): string | null {
  const value = record[key];
  return typeof value === 'string' ? value : null;
}

function num<R extends Fields>(record: R, key: keyof R & string, what: string): number {
  const value = record[key];
  if (typeof value !== 'number' || !Number.isFinite(value)) throw new InvalidResponseError(what);
  return value;
}

function optNum<R extends Fields>(record: R, key: keyof R & string): number | null {
  const value = record[key];
  return typeof value === 'number' && Number.isFinite(value) ? value : null;
}

function oneOf<T extends string, R extends Fields = Fields>(
  record: R,
  key: keyof R & string,
  allowed: readonly T[],
  what: string,
): T {
  const value = record[key];
  if (typeof value !== 'string' || !(allowed as readonly string[]).includes(value)) {
    throw new InvalidResponseError(what);
  }
  return value as T;
}

export function list<T>(value: unknown, item: (entry: unknown) => T, what: string): T[] {
  if (!Array.isArray(value)) throw new InvalidResponseError(what);
  return value.map(item);
}

const PASS_STATUSES: readonly PassStatus[] = ['PENDING', 'INACTIVE', 'ACTIVE', 'CLOSED'];
const TRIP_STATUSES: readonly TripStatus[] = ['STARTING', 'IN_USE', 'FAILED', 'ENDED'];

export function parsePass(value: unknown): Pass {
  const r = object<'PassResponse'>(value, 'pass');
  return {
    id: str(r, 'id', 'pass'),
    passType: oneOf<PassType>(r, 'passType', PASS_TYPES, 'pass'),
    status: oneOf(r, 'status', PASS_STATUSES, 'pass'),
    priceCents: num(r, 'priceCents', 'pass'),
    depositCents: num(r, 'depositCents', 'pass'),
    currency: str(r, 'currency', 'pass'),
    activatedAt: optStr(r, 'activatedAt') ?? undefined,
    expiresAt: optStr(r, 'expiresAt') ?? undefined,
    stayEndsAt: optStr(r, 'stayEndsAt') ?? undefined,
  };
}

export function parsePassRecord(value: unknown): PassRecord {
  const r = object<'PassResponse'>(value, 'pass');
  const refunded = r.depositRefundedCents;
  return {
    ...parsePass(value),
    depositStatus: oneOf(r, 'depositStatus', DEPOSIT_STATUSES, 'pass'),
    ...(refunded === undefined || refunded === null
      ? {}
      : { depositRefundedCents: num(r, 'depositRefundedCents', 'pass') }),
  };
}

export function parsePassPrice(value: unknown): PassPrice {
  const r = object<'PassPriceResponse'>(value, 'pass price');
  return {
    passType: oneOf<PassType>(r, 'passType', PASS_TYPES, 'pass price'),
    priceCents: num(r, 'priceCents', 'pass price'),
    depositCents: num(r, 'depositCents', 'pass price'),
    currency: str(r, 'currency', 'pass price'),
  };
}

export function parseHub(value: unknown): Hub {
  const r = object<'HubResponse'>(value, 'hub');
  const capacity = num(r, 'capacity', 'hub');
  return {
    id: str(r, 'id', 'hub'),
    name: str(r, 'name', 'hub'),
    kind: oneOf(r, 'kind', ['HOTEL', 'TOURIST_SPOT'] as const, 'hub'),
    hotel: optStr(r, 'hotel'),
    latitude: num(r, 'latitude', 'hub'),
    longitude: num(r, 'longitude', 'hub'),
    capacity,
    dockedBikes: optNum(r, 'dockedBikes') ?? 0,
    // Never negative, even if a lowered capacity leaves more bikes docked than it allows (RIA-96).
    freeSlots: Math.max(optNum(r, 'freeSlots') ?? capacity, 0),
  };
}

export function parseHubVehicle(value: unknown): HubVehicle {
  const r = object<'HubVehicle'>(value, 'vehicle');
  return {
    id: optStr(r, 'id'),
    code: str(r, 'code', 'vehicle'),
    type: oneOf<VehicleType>(r, 'type', VEHICLE_TYPES, 'vehicle'),
    status: oneOf<VehicleStatus>(r, 'status', VEHICLE_STATUSES, 'vehicle'),
    batteryPct: optNum(r, 'batteryPct'),
    bookable: r.bookable === true,
  };
}

/** A bike as the whole fleet lists it (GET /api/v1/vehicles); no hubId when it is at no hub. */
export function parseListedVehicle(value: unknown): ListedVehicle {
  const r = object<'ListedVehicle'>(value, 'vehicle');
  return {
    ...parseHubVehicle(value),
    hubId: optStr(r, 'hubId'),
    lockState: r.lockState === 'LOCKED' || r.lockState === 'UNLOCKED' ? r.lockState : null,
    reportedHubId: optStr(r, 'reportedHubId'),
    lastTelemetryAt: optStr(r, 'lastTelemetryAt'),
  };
}

export function parseVehicle(value: unknown): Vehicle {
  const r = object<'VehicleResponse'>(value, 'vehicle');
  return {
    id: str(r, 'id', 'vehicle'),
    code: str(r, 'code', 'vehicle'),
    type: oneOf<VehicleType>(r, 'type', VEHICLE_TYPES, 'vehicle'),
    status: oneOf<VehicleStatus>(r, 'status', VEHICLE_STATUSES, 'vehicle'),
    hubId: optStr(r, 'hubId'),
    batteryPct: optNum(r, 'batteryPct'),
  };
}

export function parseTrip(value: unknown): Trip {
  const r = object<'TripResponse'>(value, 'trip');
  return {
    id: str(r, 'id', 'trip'),
    status: oneOf(r, 'status', TRIP_STATUSES, 'trip'),
    vehicleCode: str(r, 'vehicleCode', 'trip'),
    requestedAt: str(r, 'requestedAt', 'trip'),
    startedAt: optStr(r, 'startedAt'),
    endedAt: optStr(r, 'endedAt'),
    endHubId: optStr(r, 'endHubId'),
    ...overtimeOf(r),
  };
}

// RIA-88: absent until the trip is in use (the start) or ended (the charge).
function overtimeOf(r: ApiFields<'TripResponse'>): Pick<Trip, 'overtimeStartsAt' | 'overtime'> {
  const startsAt = optStr(r, 'overtimeStartsAt');
  const overtime =
    r.overtime === null || r.overtime === undefined
      ? null
      : (() => {
          const o = object<'Overtime'>(r.overtime, 'trip');
          return {
            blocks: num(o, 'blocks', 'trip'),
            amountCents: num(o, 'amountCents', 'trip'),
            status: oneOf(o, 'status', OVERTIME_STATUSES, 'trip'),
          };
        })();
  return {
    ...(startsAt ? { overtimeStartsAt: startsAt } : {}),
    ...(overtime ? { overtime } : {}),
  };
}

// The list, assignment and close answers (AssignedTicketResponse); opening a ticket answers the
// same body without the assignment fields (TicketResponse).
export function parseTicket(value: unknown): Ticket {
  const r = object<'AssignedTicketResponse'>(value, 'ticket');
  return {
    id: str(r, 'id', 'ticket'),
    vehicleCode: str(r, 'vehicleCode', 'ticket'),
    status: str(r, 'status', 'ticket'),
    description: str(r, 'description', 'ticket'),
    openedAt: str(r, 'openedAt', 'ticket'),
    slaDueAt: str(r, 'slaDueAt', 'ticket'),
    vehicleStatus: oneOf<VehicleStatus>(r, 'vehicleStatus', VEHICLE_STATUSES, 'ticket'),
    maintenancePending: r.maintenancePending === true,
    ...assignmentOf(r),
    ...resolutionOf(r),
    ...slaBreachOf(r),
    ...hubOf(r),
    ...batterySwapOf(r),
    ...guestLinkOf(r),
  };
}

function batterySwapOf(
  r: ApiFields<'AssignedTicketResponse'>,
): Pick<Ticket, 'faultCode' | 'batterySwapped'> {
  const faultCode = optStr(r, 'faultCode');
  return {
    ...(faultCode ? { faultCode } : {}),
    ...(r.batterySwapped === true ? { batterySwapped: true } : {}),
  };
}

// Present only when true (RIA-114): most tickets are linked to no guest.
function guestLinkOf(
  r: ApiFields<'AssignedTicketResponse'>,
): Pick<Ticket, 'linkedToGuest' | 'damageAttributedToGuest'> {
  return {
    ...(r.linkedToGuest === true ? { linkedToGuest: true } : {}),
    ...(r.damageAttributedToGuest === true ? { damageAttributedToGuest: true } : {}),
  };
}

function hubOf(r: ApiFields<'AssignedTicketResponse'>): Pick<Ticket, 'hubName'> {
  const hubName = optStr(r, 'hubName');
  return hubName ? { hubName } : {};
}

// The technician and the time of the assignment come together, or not at all (RIA-93).
function assignmentOf(
  r: ApiFields<'AssignedTicketResponse'>,
): Pick<Ticket, 'technicianId' | 'assignedAt'> {
  const technicianId = optStr(r, 'technicianId');
  const assignedAt = optStr(r, 'assignedAt');
  return technicianId && assignedAt ? { technicianId, assignedAt } : {};
}

// Set once the technician closed the ticket (RIA-94); the note is optional (RIA-1145).
function resolutionOf(
  r: ApiFields<'AssignedTicketResponse'>,
): Pick<Ticket, 'resolvedAt' | 'resolutionNote'> {
  const resolvedAt = optStr(r, 'resolvedAt');
  const resolutionNote = optStr(r, 'resolutionNote');
  return resolvedAt ? { resolvedAt, ...(resolutionNote ? { resolutionNote } : {}) } : {};
}

// The out-of-SLA mark the platform stored (RIA-95); a ticket without it is within its deadline.
function slaBreachOf(
  r: ApiFields<'AssignedTicketResponse'>,
): Pick<Ticket, 'outOfSla' | 'outOfSlaAt'> {
  const outOfSlaAt = optStr(r, 'outOfSlaAt');
  return { outOfSla: r.outOfSla === true, ...(outOfSlaAt ? { outOfSlaAt } : {}) };
}

function isAccountRole(value: unknown): value is AccountRole {
  return typeof value === 'string' && (ACCOUNT_ROLES as readonly string[]).includes(value);
}

// A role this version of the app does not know is left out instead of failing the whole list.
export function parseAccount(value: unknown): Account {
  const r = object<'AccountResponse'>(value, 'account');
  const { active, roles } = r;
  if (typeof active !== 'boolean' || !Array.isArray(roles))
    throw new InvalidResponseError('account');
  return {
    id: str(r, 'id', 'account'),
    username: str(r, 'username', 'account'),
    name: str(r, 'name', 'account'),
    email: optStr(r, 'email'),
    active,
    roles: roles.filter(isAccountRole),
  };
}

export function parseCreatedAccount(value: unknown): CreatedAccount {
  const r = object<'CreatedAccountResponse'>(value, 'new account');
  return {
    account: parseAccount(r.account),
    temporaryPassword: str(r, 'temporaryPassword', 'new account'),
  };
}

export function parseTechnician(value: unknown): Technician {
  const r = object<'TechnicianResponse'>(value, 'technician');
  return { id: str(r, 'id', 'technician'), name: str(r, 'name', 'technician') };
}

export function parseRoute(value: unknown): SuggestedRoute {
  const r = object<'RouteResponse'>(value, 'route');
  return {
    id: str(r, 'id', 'route'),
    name: str(r, 'name', 'route'),
    hotelId: str(r, 'hotelId', 'route'),
    publishedAt: str(r, 'publishedAt', 'route'),
    stops: list(
      r.stops,
      (stop) => {
        const s = object<'Stop'>(stop, 'route stop');
        return { hubId: str(s, 'hubId', 'route stop'), name: str(s, 'name', 'route stop') };
      },
      'route',
    ),
    bookableBikesAtStart: num(r, 'bookableBikesAtStart', 'route'),
  };
}

export function parseGuestStay(value: unknown): GuestStay {
  const r = object<'CurrentStay'>(value, 'guest stay');
  if (typeof r.ended !== 'boolean') throw new InvalidResponseError('guest stay');
  return {
    checkIn: str(r, 'checkIn', 'guest stay'),
    checkOut: str(r, 'checkOut', 'guest stay'),
    ended: r.ended,
  };
}

export function parseStay(value: unknown): Stay {
  const r = object<'StayResponse'>(value, 'stay');
  return {
    id: str(r, 'id', 'stay'),
    hotelId: str(r, 'hotelId', 'stay'),
    guestName: str(r, 'guestName', 'stay'),
    stayCode: str(r, 'stayCode', 'stay'),
    checkIn: str(r, 'checkIn', 'stay'),
    checkOut: str(r, 'checkOut', 'stay'),
    status: oneOf(r, 'status', ['ACTIVE', 'CHECKED_OUT', 'CANCELLED'] as const, 'stay'),
  };
}

function parseHotelKpis(value: unknown): HotelKpis {
  const r = object<'HotelKpiResponse'>(value, 'hotel KPIs');
  return {
    hotelId: str(r, 'hotelId', 'hotel KPIs'),
    hotelName: str(r, 'hotelName', 'hotel KPIs'),
    trips: num(r, 'trips', 'hotel KPIs'),
    utilizationPct: num(r, 'utilizationPct', 'hotel KPIs'),
    availabilityPct: num(r, 'availabilityPct', 'hotel KPIs'),
    tripsPerDay: num(r, 'tripsPerDay', 'hotel KPIs'),
    avgHoursToRepair: num(r, 'avgHoursToRepair', 'hotel KPIs'),
  };
}

export function parseKpis(value: unknown): Kpis {
  const r = object<'KpiResponse'>(value, 'KPIs');
  return {
    month: str(r, 'month', 'KPIs'),
    hotels: list(r.hotels, parseHotelKpis, 'KPIs'),
  };
}

export function parseTechMetrics(value: unknown): TechMetrics {
  const r = object<'TechMetrics'>(value, 'technical metrics');
  return {
    apiP95Ms: num(r, 'apiP95Ms', 'technical metrics'),
    errorRatePct: num(r, 'errorRatePct', 'technical metrics'),
    telemetryLagSeconds: num(r, 'telemetryLagSeconds', 'technical metrics'),
  };
}

const RESERVATION_STATUSES: readonly ReservationStatus[] = ['ACTIVE', 'USED', 'EXPIRED'];

export function parseReservation(value: unknown): Reservation {
  const r = object<'ReservationResponse'>(value, 'booking');
  return {
    id: str(r, 'id', 'booking'),
    status: oneOf<ReservationStatus>(r, 'status', RESERVATION_STATUSES, 'booking'),
    vehicleCode: str(r, 'vehicleCode', 'booking'),
    hubId: str(r, 'hubId', 'booking'),
    createdAt: str(r, 'createdAt', 'booking'),
    expiresAt: str(r, 'expiresAt', 'booking'),
  };
}

export function parseUsageRule(value: unknown): UsageRule {
  const r = object<'UsageRuleResponse'>(value, 'rules of use');
  return {
    maxTripDurationMinutes: num(r, 'maxTripDurationMinutes', 'rules of use'),
    effectiveFrom: str(r, 'effectiveFrom', 'rules of use'),
  };
}

export function parseHotelVehicleTypeRule(value: unknown): HotelVehicleTypeRule {
  if (!value || typeof value !== 'object') {
    throw new InvalidResponseError('hotel vehicle type rule');
  }
  const r = value as Record<string, unknown>;
  const allowed = Array.isArray(r.allowedTypes) ? r.allowedTypes : [];
  const allowedTypes = allowed.filter((item): item is VehicleType =>
    VEHICLE_TYPES.includes(item as VehicleType),
  );
  if (typeof r.hotelId !== 'string' || typeof r.hotelName !== 'string') {
    throw new InvalidResponseError('hotel vehicle type rule');
  }
  return {
    hotelId: r.hotelId,
    hotelName: r.hotelName,
    allowedTypes,
    updatedAt: typeof r.updatedAt === 'string' ? r.updatedAt : '',
  };
}

function parseDashboardHub(value: unknown): DashboardHub {
  const r = object<'HubOccupancyResponse'>(value, 'fleet dashboard');
  return {
    id: str(r, 'id', 'fleet dashboard'),
    name: str(r, 'name', 'fleet dashboard'),
    hotel: optStr(r, 'hotel'),
    capacity: num(r, 'capacity', 'fleet dashboard'),
    dockedBikes: num(r, 'dockedBikes', 'fleet dashboard'),
    freeSlots: num(r, 'freeSlots', 'fleet dashboard'),
    occupancy: oneOf(r, 'occupancy', OCCUPANCY_LEVELS, 'fleet dashboard'),
  };
}

export function parseFleetDashboard(value: unknown): FleetDashboard {
  const r = object<'FleetDashboardResponse'>(value, 'fleet dashboard');
  return {
    hubs: list(r.hubs, parseDashboardHub, 'fleet dashboard'),
    openTickets: list(r.openTickets, parseTicket, 'fleet dashboard'),
  };
}

export function parseHubCapacity(value: unknown): HubCapacity {
  const r = object<'HubCapacityResponse'>(value, 'hub capacity');
  return {
    id: str(r, 'id', 'hub capacity'),
    name: str(r, 'name', 'hub capacity'),
    capacity: num(r, 'capacity', 'hub capacity'),
    dockedBikes: num(r, 'dockedBikes', 'hub capacity'),
    freeSlots: num(r, 'freeSlots', 'hub capacity'),
  };
}
