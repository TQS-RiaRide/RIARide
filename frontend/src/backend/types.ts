// The domain as the web app sees it. Shapes follow the backend's JSON (docs, section 5 of the
// Product Specification), so the live adapter can pass most responses through after checking them.

export type PassType = 'ONE_DAY' | 'THREE_DAY' | 'STAY';
export type PassStatus = 'PENDING' | 'INACTIVE' | 'ACTIVE' | 'CLOSED';
export type VehicleType = 'E_BIKE' | 'E_SCOOTER';
export const VEHICLE_TYPES: readonly VehicleType[] = ['E_BIKE', 'E_SCOOTER'];
export type VehicleStatus = 'AVAILABLE' | 'RESERVED' | 'IN_USE' | 'MAINTENANCE' | 'RETIRED';
export type HubKind = 'HOTEL' | 'TOURIST_SPOT';
export type TripStatus = 'STARTING' | 'IN_USE' | 'FAILED' | 'ENDED';

export const PASS_TYPES: readonly PassType[] = ['ONE_DAY', 'THREE_DAY', 'STAY'];
export const VEHICLE_STATUSES: readonly VehicleStatus[] = [
  'AVAILABLE',
  'RESERVED',
  'IN_USE',
  'MAINTENANCE',
  'RETIRED',
];

/** A bike below this battery level cannot be booked (BR12). */
export const MIN_BOOKABLE_BATTERY = 20;

/** Statuses an operator may set by hand (RIA-91); the others follow from trips and bookings. */
export const SETTABLE_STATUSES: readonly VehicleStatus[] = ['AVAILABLE', 'MAINTENANCE', 'RETIRED'];

export interface Pass {
  id: string;
  passType: PassType;
  status: PassStatus;
  priceCents: number;
  depositCents: number;
  currency: string;
  /** When the first trip activated the pass (BR4); absent until then. */
  activatedAt?: string;
  /** When an active pass ends: its type's duration after activation, never past the stay (BR2). */
  expiresAt?: string;
  /** When the stay ends, midnight after the check-out day (BR9); an unused pass is valid until then. */
  stayEndsAt?: string;
}

export const DEPOSIT_STATUSES = ['HELD', 'REFUNDED', 'WITHHELD', 'REFUND_FAILED'] as const;

/** What happened to the deposit (BR5): held until the pass ends, then settled once. */
export type DepositStatus = (typeof DEPOSIT_STATUSES)[number];

/** A pass in the guest's history, closed ones included (RIA-1140). */
export interface PassRecord extends Pass {
  depositStatus: DepositStatus;
  /** The amount given back once the deposit is settled; absent while it is held. */
  depositRefundedCents?: number;
}

export interface PassPrice {
  passType: PassType;
  priceCents: number;
  depositCents: number;
  currency: string;
}

/** A stop of a suggested route, in the order the route visits it (RIA-115). */
export interface RouteStop {
  hubId: string;
  name: string;
}

/** A route the hotel group suggests (RIA-115, RIA-116): it starts at a hotel's hub and comes back
 * to the same hotel. bookableBikesAtStart counts the bikes a guest can book at the first hub now. */
export interface SuggestedRoute {
  id: string;
  name: string;
  hotelId: string;
  publishedAt: string;
  stops: RouteStop[];
  bookableBikesAtStart: number;
}

export interface PublishRouteRequest {
  name: string;
  /** Every stop in order, the return to the hotel included. */
  hubIds: string[];
}

export interface Hub {
  id: string;
  name: string;
  kind: HubKind;
  hotel: string | null;
  latitude: number;
  longitude: number;
  capacity: number;
  dockedBikes: number;
  freeSlots: number;
}

/** A bike as a hub lists it (GET /api/v1/hubs/{id}/vehicles). */
/** A bike at a hub; id is null only when an older backend does not report it. */
export interface HubVehicle {
  id: string | null;
  code: string;
  type: VehicleType;
  status: VehicleStatus;
  batteryPct: number | null;
  bookable: boolean;
}

export type LockState = 'LOCKED' | 'UNLOCKED';

/** A bike as the operator's fleet list gives it (RIA-1139), with its latest reading (RIA-1135). */
export interface ListedVehicle extends HubVehicle {
  hubId: string | null;
  /** The latest reading's lock state, null when unknown. */
  lockState: LockState | null;
  /** The hub the latest reading named, null when it named none. */
  reportedHubId: string | null;
  /** When the latest reading was taken, null before the first one. */
  lastTelemetryAt: string | null;
}

/** A bike in the operator's fleet view. */
export interface FleetVehicle extends ListedVehicle {
  hubName: string | null;
  /** The name of the hub the bike reports when it is not the one it is docked at (RIA-1135). */
  reportedHubName: string | null;
}

export interface Vehicle {
  id: string;
  code: string;
  type: VehicleType;
  status: VehicleStatus;
  hubId: string | null;
  batteryPct: number | null;
}

export interface Trip {
  id: string;
  status: TripStatus;
  vehicleCode: string;
  requestedAt: string;
  startedAt: string | null;
  endedAt: string | null;
  endHubId: string | null;
  /** When overtime starts (RIA-88): the earliest of the maximum duration, the pass expiry and the
   * end of the stay. Absent until the trip is in use. */
  overtimeStartsAt?: string;
  /** An ended trip's overtime and how it was charged (RIA-88). Absent until the trip ends. */
  overtime?: TripOvertime;
}

export const OVERTIME_STATUSES = ['NONE', 'PENDING', 'CHARGED', 'UNPAID'] as const;
export type OvertimeStatus = (typeof OVERTIME_STATUSES)[number];

export interface TripOvertime {
  blocks: number;
  amountCents: number;
  status: OvertimeStatus;
}

export interface Ticket {
  id: string;
  vehicleCode: string;
  status: string;
  description: string;
  openedAt: string;
  slaDueAt: string;
  /** The bike's current state: in maintenance or on a trip while the ticket is open, and back in
   * service, or still out for another ticket, once it is closed (RIA-94). */
  vehicleStatus: VehicleStatus;
  maintenancePending: boolean;
  /** The Keycloak user id of the technician the ticket is assigned to (RIA-93); absent if none. */
  technicianId?: string;
  assignedAt?: string;
  /** When the technician closed the ticket (RIA-94); absent while it is open. */
  resolvedAt?: string;
  /** Whether the ticket went past its SLA deadline, as the platform marked it (RIA-95). */
  outOfSla: boolean;
  /** When the platform marked it out of SLA; absent while it is within its deadline. */
  outOfSlaAt?: string;
  /** The hub the bike is docked at now; absent for a bike with no hub (RIA-1145). */
  hubName?: string;
  /** What the technician wrote about the repair when closing it; absent if nothing (RIA-1145). */
  resolutionNote?: string;
  /** Fault code from telemetry or BATTERY for an operator battery ticket (RIA-3822). */
  faultCode?: string;
  /** Whether the ticket was closed by recording a battery swap (RIA-3822). */
  batterySwapped?: boolean;
  /** Whether the ticket is linked to the pass of the guest who used the bike (RIA-114). */
  linkedToGuest?: boolean;
  /** Whether the technician attributed the damage to that guest when closing it (RIA-114). */
  damageAttributedToGuest?: boolean;
}

/** The platform roles, in the order the backend lists them (RIA-86). */
export const ACCOUNT_ROLES = ['GUEST', 'OPERATOR', 'TECHNICIAN', 'HOTEL_MANAGER', 'ADMIN'] as const;
export type AccountRole = (typeof ACCOUNT_ROLES)[number];

/** The staff roles an admin gives or takes away (RIA-113); guest comes with a stay and hotel
 * manager with a hotel, so they are only shown. */
export const ASSIGNABLE_ROLES: readonly AccountRole[] = ['OPERATOR', 'TECHNICIAN', 'ADMIN'];

/** A user account as the admin sees it (RIA-113): its Keycloak id, platform roles and state. */
export interface Account {
  id: string;
  username: string;
  name: string;
  email: string | null;
  active: boolean;
  roles: AccountRole[];
}

/** The roles an account is created with (RIA-1148); the platform refuses any other. */
export const CREATABLE_ROLES = ['OPERATOR', 'TECHNICIAN', 'HOTEL_MANAGER'] as const;
export type CreatableRole = (typeof CREATABLE_ROLES)[number];

export interface NewAccountRequest {
  firstName: string;
  lastName: string;
  email: string;
  role: CreatableRole;
  /** A hotel manager's hotel; absent for every other role. */
  hotelId?: string;
}

/** A new account and the password its user logs in with once, then has to change (RIA-1148). */
export interface CreatedAccount {
  account: Account;
  temporaryPassword: string;
}

/** A technician a ticket can be given to (RIA-93): their Keycloak user id and name. */
export interface Technician {
  id: string;
  name: string;
}

export interface Stay {
  id: string;
  hotelId: string;
  guestName: string;
  stayCode: string;
  checkIn: string;
  checkOut: string;
  status: 'ACTIVE' | 'CHECKED_OUT' | 'CANCELLED';
}

/**
 * A hotel's four service indicators for a month, each to one decimal, and the trips that started
 * at its hubs (RIA-122). Availability against the SLA is the share of the tickets closed in the
 * month within their deadline.
 */
export interface HotelKpis {
  hotelId: string;
  hotelName: string;
  trips: number;
  utilizationPct: number;
  availabilityPct: number;
  tripsPerDay: number;
  avgHoursToRepair: number;
}

/** The service KPIs of a month (YYYY-MM) for the hotels the caller sees (RIA-122). */
export interface Kpis {
  month: string;
  hotels: HotelKpis[];
}

/** Technical metrics of the platform (RIA-123). */
export interface TechMetrics {
  apiP95Ms: number;
  errorRatePct: number;
  telemetryLagSeconds: number;
}

export interface RegisterHubRequest {
  name: string;
  kind: HubKind;
  hotel: string | null;
  latitude: number;
  longitude: number;
  capacity: number;
}

/** A hub's new name and position (RIA-1149). */
export interface UpdateHubRequest {
  name: string;
  latitude: number;
  longitude: number;
}

export interface RegisterStayRequest {
  hotelId: string;
  guestName: string;
  checkIn: string;
  checkOut: string;
}

/** The stay a guest's account is linked to; once it has ended a new one can be added (RIA-1142). */
export interface GuestStay {
  checkIn: string;
  checkOut: string;
  ended: boolean;
}

export interface SignUpRequest {
  email: string;
  password: string;
  stayCode: string;
  locale: 'pt' | 'en';
}

export interface OpenTicketRequest {
  vehicleCode: string;
  description: string;
  faultCode?: 'BATTERY';
}

export type ReservationStatus = 'ACTIVE' | 'USED' | 'EXPIRED';

/** A bike booked in advance and held for the guest until expiresAt (RIA-90, BR11). */
export interface Reservation {
  id: string;
  status: ReservationStatus;
  vehicleCode: string;
  hubId: string;
  createdAt: string;
  expiresAt: string;
}

/** The rules of use of the hotel group (RIA-96): one maximum trip duration for every hotel (BR7).
 * effectiveFrom is when it took effect; trips that start from then on follow it. */
export interface UsageRule {
  maxTripDurationMinutes: number;
  effectiveFrom: string;
}

/** Allowed vehicle types for a hotel (RIA-3823, BR14). */
export interface HotelVehicleTypeRule {
  hotelId: string;
  hotelName: string;
  allowedTypes: VehicleType[];
  updatedAt: string;
}

/** How full a hub is, as the backend's HubOccupancyRule classifies it (RIA-120). */
export type OccupancyLevel = 'FULL' | 'ALMOST_EMPTY' | 'NORMAL';

export const OCCUPANCY_LEVELS: readonly OccupancyLevel[] = ['FULL', 'ALMOST_EMPTY', 'NORMAL'];

/** A hub on the operator's fleet dashboard (RIA-120). */
export interface DashboardHub {
  id: string;
  name: string;
  hotel: string | null;
  capacity: number;
  dockedBikes: number;
  freeSlots: number;
  occupancy: OccupancyLevel;
}

/** What the operator's fleet dashboard shows: hub occupancy and the open tickets (RIA-120). */
export interface FleetDashboard {
  hubs: DashboardHub[];
  openTickets: Ticket[];
}

/** A hub after its capacity changed (RIA-96, BR10). */
export interface HubCapacity {
  id: string;
  name: string;
  capacity: number;
  dockedBikes: number;
  freeSlots: number;
}
