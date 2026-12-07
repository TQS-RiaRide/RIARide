import type {
  Account,
  AccountRole,
  FleetVehicle,
  Hub,
  HubVehicle,
  Kpis,
  OpenTicketRequest,
  Pass,
  PassPrice,
  PassType,
  PublishRouteRequest,
  RegisterHubRequest,
  RegisterStayRequest,
  SignUpRequest,
  Stay,
  TechMetrics,
  SuggestedRoute,
  Technician,
  Ticket,
  Trip,
  Vehicle,
  VehicleStatus,
} from './types';

export type DataMode = 'live' | 'demo';

/**
 * Everything the screens need from the platform: one port, two adapters.
 *
 * - live: the real REST API. Where the API has no read endpoint yet (trip
 *   history, ticket list, technical metrics: RIA-118, RIA-120, RIA-123), it lists what this
 *   browser created or read, and returns null where nothing can be known.
 * - demo: an in-memory Vila Ria with synthetic data, so the UI runs with no backend.
 *
 * Replacing a stopgap with a real endpoint only changes liveBackend.ts.
 */
export interface Backend {
  readonly mode: DataMode;

  signUpGuest(request: SignUpRequest): Promise<void>;

  /** The base price and deposit of each pass type, the same at every hotel (BR3). No login needed. */
  passPrices(): Promise<PassPrice[]>;
  /** A hotel manager or admin changes a base price (RIA-121): new purchases use it, passes already
   * bought keep theirs. */
  changePassPrice(passType: PassType, priceCents: number): Promise<PassPrice>;
  currentPass(): Promise<Pass | null>;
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
  hubVehicles(hubId: string): Promise<HubVehicle[]>;

  startTrip(vehicleCode: string): Promise<Trip>;
  trip(id: string): Promise<Trip>;
  endTrip(id: string, hubId: string): Promise<Trip>;
  myTrips(): Promise<Trip[]>;

  fleet(): Promise<FleetVehicle[]>;
  registerHub(request: RegisterHubRequest): Promise<Hub>;
  registerVehicle(hubId: string, code: string): Promise<Vehicle>;
  changeVehicleStatus(vehicleId: string, status: VehicleStatus): Promise<Vehicle>;

  tickets(): Promise<Ticket[]>;
  openTicket(request: OpenTicketRequest): Promise<Ticket>;
  /** The technicians a ticket can be given to, ordered by name (RIA-93). */
  technicians(): Promise<Technician[]>;
  /** Gives an open ticket to a technician, or to another one (RIA-93). */
  assignTicket(ticketId: string, technicianId: string): Promise<Ticket>;
  /** The open tickets assigned to the logged-in technician, nearest deadline first (RIA-93). */
  myTickets(): Promise<Ticket[]>;
  /** The logged-in technician closes their ticket after the repair; its bike returns to service
   * unless another ticket keeps it out (RIA-94). */
  closeTicket(ticketId: string): Promise<Ticket>;

  /** The suggested routes; for a guest, those from their hotel first (RIA-116). */
  routes(): Promise<SuggestedRoute[]>;
  route(id: string): Promise<SuggestedRoute>;
  /** A hotel manager, from their own hotel, or an admin publishes a route (RIA-115). */
  publishRoute(request: PublishRouteRequest): Promise<SuggestedRoute>;

  stays(): Promise<Stay[]>;
  registerStay(request: RegisterStayRequest): Promise<Stay>;

  /** The accounts whose username, name or email contains the search; all when it is blank
   * (RIA-113, admins only). */
  accounts(search: string): Promise<Account[]>;
  /** Sets the staff roles the account has; the roles that are not given here are kept (RIA-113). */
  changeAccountRoles(accountId: string, roles: AccountRole[]): Promise<Account>;
  /** Deactivates or reactivates an account; a deactivated account cannot log in (RIA-113). */
  changeAccountStatus(accountId: string, active: boolean): Promise<Account>;

  /** Last month's service KPIs per hotel the caller sees (RIA-122); null when unavailable. */
  kpis(): Promise<Kpis | null>;
  /** Null when the platform cannot report them yet (RIA-123). */
  techMetrics(): Promise<TechMetrics | null>;
}
