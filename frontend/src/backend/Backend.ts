import type {
  Account,
  AccountRole,
  CreatedAccount,
  NewAccountRequest,
  FleetDashboard,
  FleetVehicle,
  GuestStay,
  HotelVehicleTypeRule,
  Hub,
  HubCapacity,
  HubVehicle,
  Kpis,
  OpenTicketRequest,
  Pass,
  PassPrice,
  PassRecord,
  PassType,
  PublishRouteRequest,
  RegisterHubRequest,
  RegisterStayRequest,
  Reservation,
  SignUpRequest,
  Stay,
  SuggestedRoute,
  TechMetrics,
  Technician,
  Ticket,
  Trip,
  UpdateHubRequest,
  UsageRule,
  Vehicle,
  VehicleStatus,
  VehicleType,
} from './types';

export type DataMode = 'live' | 'demo';

/**
 * Everything the screens need from the platform: one port, two adapters.
 *
 * - live: the real REST API. Every list is read from it; nothing is kept in the
 *   browser (RIA-1106).
 * - demo: an in-memory Vila Ria with synthetic data, so the UI runs with no backend.
 */
export interface Backend {
  readonly mode: DataMode;

  signUpGuest(request: SignUpRequest): Promise<void>;
  /** The logged-in guest's stay; null for a user without a guest account. */
  currentStay(): Promise<GuestStay | null>;
  /** Links the account to the stay of a new visit, once the current one has ended (RIA-1142). */
  addStay(stayCode: string): Promise<GuestStay>;

  /** The base price and deposit of each pass type, the same at every hotel (BR3). No login needed. */
  passPrices(): Promise<PassPrice[]>;
  /** A hotel manager or admin changes a base price (RIA-121): new purchases use it, passes already
   * bought keep theirs. */
  changePassPrice(passType: PassType, priceCents: number): Promise<PassPrice>;
  currentPass(): Promise<Pass | null>;
  /** Every pass the guest bought, closed ones included, newest first (RIA-1140). */
  myPasses(): Promise<PassRecord[]>;
  /** Charges the price and the deposit. Retrying with the same key never charges twice, and
   * charges the amount of the first attempt. expectedTotalCents is the total the guest was shown:
   * a first attempt is refused with 409 "Pass price changed" if the price has changed since. */
  buyPass(
    passType: PassType,
    paymentMethod: string,
    idempotencyKey: string,
    expectedTotalCents?: number,
  ): Promise<Pass>;

  hubs(): Promise<Hub[]>;
  hubVehicles(hubId: string, type?: VehicleType): Promise<HubVehicle[]>;

  /** Books a bike in advance; it is held for the guest for 15 minutes (RIA-90, BR11). */
  bookBike(vehicleCode: string): Promise<Reservation>;
  /** The booking that holds a bike for the guest now, or null (RIA-1098). */
  currentReservation(): Promise<Reservation | null>;

  startTrip(vehicleCode: string): Promise<Trip>;
  trip(id: string): Promise<Trip>;
  endTrip(id: string, hubId: string): Promise<Trip>;
  /** The guest reports a problem with the bike of this trip, in use or just ended (RIA-133). */
  reportProblem(tripId: string, description: string): Promise<void>;
  myTrips(): Promise<Trip[]>;

  fleet(): Promise<FleetVehicle[]>;
  /** Hub occupancy and the open tickets in one read, for the operator's dashboard (RIA-120). */
  fleetDashboard(): Promise<FleetDashboard>;
  registerHub(request: RegisterHubRequest): Promise<Hub>;
  /** An operator or admin renames and moves a hub (RIA-1149). */
  updateHub(hubId: string, request: UpdateHubRequest): Promise<Hub>;
  /** Takes a hub with no bikes and on no route out of the network (RIA-1149). */
  removeHub(hubId: string): Promise<void>;
  /** A hotel manager (their hotel's hubs) or admin sets how many bikes a hub takes (RIA-96). */
  changeHubCapacity(hubId: string, capacity: number): Promise<HubCapacity>;
  /** The rules of use of the hotel group (RIA-96): the maximum trip duration (BR7). */
  usageRule(): Promise<UsageRule>;
  /** Applies to trips that start from now on; a trip in progress keeps its rule. */
  changeUsageRule(maxTripDurationMinutes: number): Promise<UsageRule>;
  /** Per-hotel allowed vehicle types visible to the logged-in manager or admin (RIA-3823, BR14). */
  hotelVehicleTypeRules(): Promise<HotelVehicleTypeRule[]>;
  /** Updates the allowed vehicle types for a hotel (at least one required, RIA-3823, BR14). */
  changeHotelVehicleTypeRule(
    hotelId: string,
    allowedTypes: VehicleType[],
  ): Promise<HotelVehicleTypeRule>;
  registerVehicle(hubId: string, code: string, type?: VehicleType): Promise<Vehicle>;
  changeVehicleStatus(vehicleId: string, status: VehicleStatus): Promise<Vehicle>;
  /** An operator or admin moves a docked bike to another hub with a free slot (RIA-91, #329). */
  relocateVehicle(vehicleId: string, hubId: string): Promise<Vehicle>;

  tickets(): Promise<Ticket[]>;
  openTicket(request: OpenTicketRequest): Promise<Ticket>;
  /** The technicians a ticket can be given to, ordered by name (RIA-93). */
  technicians(): Promise<Technician[]>;
  /** Gives an open ticket to a technician, or to another one (RIA-93). */
  assignTicket(ticketId: string, technicianId: string): Promise<Ticket>;
  /** The open tickets assigned to the logged-in technician, nearest deadline first (RIA-93). */
  myTickets(): Promise<Ticket[]>;
  /** The logged-in technician closes their ticket after the repair; its bike returns to service
   * unless another ticket keeps it out (RIA-94). The note on the repair is optional (RIA-1145). */
  closeTicket(
    ticketId: string,
    resolutionNote?: string,
    damageAttributedToGuest?: boolean,
  ): Promise<Ticket>;
  /** The logged-in technician records a battery swap on an open battery ticket, setting the bike's
   * battery to 100 % and closing the ticket (RIA-3822). */
  swapBattery(ticketId: string, resolutionNote?: string): Promise<Ticket>;
  /** Every closed ticket, the last one closed first; for operators and admins (RIA-1145). */
  closedTickets(): Promise<Ticket[]>;
  /** The logged-in technician's closed tickets, the last one closed first (RIA-1145). */
  myClosedTickets(): Promise<Ticket[]>;

  /** The suggested routes; for a guest, those from their hotel first (RIA-116). */
  routes(): Promise<SuggestedRoute[]>;
  route(id: string): Promise<SuggestedRoute>;
  /** A hotel manager, from their own hotel, or an admin publishes a route (RIA-115). */
  publishRoute(request: PublishRouteRequest): Promise<SuggestedRoute>;
  /** The manager of the route's hotel, or an admin, changes its name and stops (RIA-1149). */
  updateRoute(id: string, request: PublishRouteRequest): Promise<SuggestedRoute>;
  deleteRoute(id: string): Promise<void>;

  stays(): Promise<Stay[]>;
  registerStay(request: RegisterStayRequest): Promise<Stay>;
  /** A manager of the stay's hotel makes today its check-out day (RIA-1147). */
  checkOutStay(stayId: string): Promise<Stay>;
  /** Cancels a stay that has not started: its code no longer works (RIA-1147). Refused with 409
   * "Stay has a pass" once its guest bought one. */
  cancelStay(stayId: string): Promise<Stay>;

  /** The accounts whose username, name or email contains the search; all when it is blank
   * (RIA-113, admins only). */
  accounts(search: string): Promise<Account[]>;
  /** Creates a staff or hotel manager account; the answer is the only one with its temporary
   * password (RIA-1148, admins only). */
  createAccount(request: NewAccountRequest): Promise<CreatedAccount>;
  /** Sets the staff roles the account has; the roles that are not given here are kept (RIA-113). */
  changeAccountRoles(accountId: string, roles: AccountRole[]): Promise<Account>;
  /** Deactivates or reactivates an account; a deactivated account cannot log in (RIA-113). */
  changeAccountStatus(accountId: string, active: boolean): Promise<Account>;

  /**
   * The service KPIs of a month (YYYY-MM; last month when left out) per hotel the caller sees
   * (RIA-122, RIA-1151); null when unavailable.
   */
  kpis(month?: string): Promise<Kpis | null>;
  /** Null when the platform cannot report them yet (RIA-123). */
  techMetrics(): Promise<TechMetrics | null>;
}
