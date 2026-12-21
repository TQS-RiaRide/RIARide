import { useEffect } from 'react';
import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query';
import { useBackend } from './BackendContext';
import { isProblem } from './problem';
import type {
  Account,
  AccountRole,
  NewAccountRequest,
  FleetVehicle,
  OpenTicketRequest,
  PassPrice,
  PublishRouteRequest,
  PassType,
  RegisterHubRequest,
  RegisterStayRequest,
  Ticket,
  Trip,
  UpdateHubRequest,
  VehicleStatus,
} from './types';

// Server state lives in React Query only: stale-while-revalidate (cached data shows at once and
// refreshes in the background), and mutations update or invalidate the queries they touch.

export const keys = {
  prices: ['passes', 'prices'] as const,
  pass: ['passes', 'current'] as const,
  guestStay: ['guests', 'stay'] as const,
  passHistory: ['passes', 'history'] as const,
  reservation: ['reservations', 'current'] as const,
  hubs: ['hubs'] as const,
  hubVehicles: (hubId: string, type?: import('./types').VehicleType) =>
    type ? (['hubs', hubId, 'vehicles', type] as const) : (['hubs', hubId, 'vehicles'] as const),
  trips: ['trips'] as const,
  trip: (id: string) => ['trips', id] as const,
  fleet: ['fleet'] as const,
  fleetDashboard: ['fleetDashboard'] as const,
  tickets: ['tickets'] as const,
  myTickets: ['tickets', 'mine'] as const,
  // Under 'tickets', so whatever refreshes the tickets refreshes these too (RIA-1145).
  closedTickets: (own: boolean) => ['tickets', 'closed', own ? 'mine' : 'all'] as const,
  technicians: ['technicians'] as const,
  stays: ['stays'] as const,
  routes: ['routes'] as const,
  route: (id: string) => ['routes', id] as const,
  kpis: (month: string) => ['kpis', month] as const,
  usageRule: ['usageRule'] as const,
  hotelVehicleTypeRules: ['hotelVehicleTypeRules'] as const,
  accounts: ['accounts'] as const,
  accountSearch: (search: string) => ['accounts', search] as const,
  techMetrics: ['techMetrics'] as const,
};

/** Telemetry changes every few seconds; lists that show it refresh on this beat while visible. */
export const LIVE_REFRESH_MS = 15_000;
const TRIP_POLL_MS = 1_000;

/** A manager may change them (RIA-121), so they are read again after a minute. */
export function usePassPrices() {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.prices,
    queryFn: () => backend.passPrices(),
    staleTime: 60_000,
  });
}

/** The price the platform saved shows at once; the refetch then brings any other change. */
export function useChangePassPrice() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ passType, priceCents }: { passType: PassType; priceCents: number }) =>
      backend.changePassPrice(passType, priceCents),
    onSuccess: (price) => {
      client.setQueryData<PassPrice[]>(keys.prices, (current) =>
        current?.map((p) => (p.passType === price.passType ? price : p)),
      );
      void client.invalidateQueries({ queryKey: keys.prices });
    },
  });
}

export function useCurrentPass() {
  const backend = useBackend();
  return useQuery({ queryKey: keys.pass, queryFn: () => backend.currentPass() });
}

export function useCurrentStay() {
  const backend = useBackend();
  return useQuery({ queryKey: keys.guestStay, queryFn: () => backend.currentStay() });
}

/** Adds the stay of a new visit; the pass card and the routes then read it (RIA-1142). */
export function useAddStay() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (stayCode: string) => backend.addStay(stayCode),
    onSuccess: (stay) => {
      client.setQueryData(keys.guestStay, stay);
      void client.invalidateQueries({ queryKey: keys.pass });
      void client.invalidateQueries({ queryKey: keys.routes });
    },
  });
}

/** Every pass the guest bought, closed ones included (RIA-1140). */
export function useMyPasses() {
  const backend = useBackend();
  return useQuery({ queryKey: keys.passHistory, queryFn: () => backend.myPasses() });
}

/** The booking that holds a bike for the guest now (RIA-1098); refreshed so a hold that ends shows. */
export function useCurrentReservation(enabled = true) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.reservation,
    queryFn: () => backend.currentReservation(),
    refetchInterval: LIVE_REFRESH_MS,
    enabled,
  });
}

/** Books a bike in advance (RIA-90, BR11). */
export function useBookBike() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (vehicleCode: string) => backend.bookBike(vehicleCode),
    onSuccess: (booking) => {
      client.setQueryData(keys.reservation, booking);
      void client.invalidateQueries({ queryKey: keys.hubs });
    },
  });
}

export function useHubs(enabled = true) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.hubs,
    queryFn: () => backend.hubs(),
    refetchInterval: LIVE_REFRESH_MS,
    enabled,
  });
}

export function useHubVehicles(hubId: string | undefined, type?: import('./types').VehicleType) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.hubVehicles(hubId ?? '', type),
    queryFn: () => backend.hubVehicles(hubId ?? '', type),
    enabled: hubId !== undefined,
    refetchInterval: LIVE_REFRESH_MS,
  });
}

/**
 * How many bikes a guest can book at each hub, by hub id. A hub is missing from the result while
 * its bikes load and when they could not be read, so callers never show a false zero.
 */
export function useBookableCounts(hubIds: readonly string[]): ReadonlyMap<string, number> {
  const backend = useBackend();
  return useQueries({
    queries: hubIds.map((hubId) => ({
      queryKey: keys.hubVehicles(hubId),
      queryFn: () => backend.hubVehicles(hubId),
      refetchInterval: LIVE_REFRESH_MS,
    })),
    combine: (results) =>
      new Map(
        results.flatMap((result, index) =>
          result.data
            ? [[hubIds[index], result.data.filter((vehicle) => vehicle.bookable).length] as const]
            : [],
        ),
      ),
  });
}

export function useMyTrips() {
  const backend = useBackend();
  return useQuery({ queryKey: keys.trips, queryFn: () => backend.myTrips() });
}

/** Polls every second until telemetry confirms the unlock (BR13), then while the trip runs. */
export function useTrip(id: string | undefined) {
  const backend = useBackend();
  const client = useQueryClient();
  const query = useQuery({
    queryKey: keys.trip(id ?? ''),
    queryFn: () => backend.trip(id ?? ''),
    enabled: id !== undefined,
    refetchInterval: (query) => {
      const status = query.state.data?.status;
      if (status === 'STARTING') return TRIP_POLL_MS;
      if (status === 'IN_USE') return LIVE_REFRESH_MS;
      return false;
    },
  });
  // The first trip activates the pass when telemetry confirms the unlock (BR4), after the read made
  // when the trip was requested: read the pass again so its card does not say "not started".
  const status = query.data?.status;
  useEffect(() => {
    if (status === 'IN_USE') void client.invalidateQueries({ queryKey: keys.pass });
  }, [status, client]);
  return query;
}

export function useFleet(enabled = true) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.fleet,
    queryFn: () => backend.fleet(),
    refetchInterval: LIVE_REFRESH_MS,
    enabled,
  });
}

/** Hub occupancy and open tickets for the operator's dashboard (RIA-120). */
export function useFleetDashboard(enabled = true) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.fleetDashboard,
    queryFn: () => backend.fleetDashboard(),
    refetchInterval: LIVE_REFRESH_MS,
    enabled,
  });
}

export function useTickets(enabled = true) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.tickets,
    queryFn: () => backend.tickets(),
    refetchInterval: LIVE_REFRESH_MS,
    enabled,
  });
}

/** The open tickets assigned to the logged-in technician (RIA-93). */
export function useMyTickets(enabled = true) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.myTickets,
    queryFn: () => backend.myTickets(),
    refetchInterval: LIVE_REFRESH_MS,
    enabled,
  });
}

/** The closed tickets (RIA-1145): the technician's own, or every one. */
export function useClosedTickets(own: boolean) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.closedTickets(own),
    queryFn: () => (own ? backend.myClosedTickets() : backend.closedTickets()),
  });
}

/** The technicians a ticket can be given to (RIA-93); only operators and admins may read them. */
export function useTechnicians(enabled: boolean) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.technicians,
    queryFn: () => backend.technicians(),
    enabled,
    retry: false,
  });
}

export function useAssignTicket() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ ticketId, technicianId }: { ticketId: string; technicianId: string }) =>
      backend.assignTicket(ticketId, technicianId),
    // The ticket as the platform stored it shows at once; the refetch then brings any other change.
    onSuccess: (ticket) => {
      client.setQueryData<Ticket[]>(keys.tickets, (current) =>
        current?.map((t) => (t.id === ticket.id ? ticket : t)),
      );
      void client.invalidateQueries({ queryKey: keys.tickets });
      void client.invalidateQueries({ queryKey: keys.fleetDashboard });
    },
  });
}

function useTicketResolutionMutation(
  resolve: (
    backend: ReturnType<typeof useBackend>,
    ticketId: string,
    note: string | undefined,
    damageAttributedToGuest?: boolean,
  ) => Promise<Ticket>,
) {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({
      ticketId,
      note,
      damageAttributedToGuest,
    }: {
      ticketId: string;
      note: string | undefined;
      damageAttributedToGuest?: boolean;
    }) => resolve(backend, ticketId, note, damageAttributedToGuest),
    onSuccess: (ticket) => {
      client.setQueryData<Ticket[]>(keys.myTickets, (current) =>
        current?.filter((t) => t.id !== ticket.id),
      );
      void client.invalidateQueries({ queryKey: keys.myTickets });
      void client.invalidateQueries({ queryKey: keys.tickets });
      void client.invalidateQueries({ queryKey: keys.closedTickets(true) });
      void client.invalidateQueries({ queryKey: keys.closedTickets(false) });
      void client.invalidateQueries({ queryKey: keys.fleet });
      void client.invalidateQueries({ queryKey: keys.fleetDashboard });
    },
  });
}

/** The technician closes their ticket (RIA-94): it leaves their list, and the fleet changes. */
export function useCloseTicket() {
  return useTicketResolutionMutation((backend, ticketId, note, damageAttributedToGuest) =>
    damageAttributedToGuest
      ? backend.closeTicket(ticketId, note, true)
      : backend.closeTicket(ticketId, note),
  );
}

/** The technician records a battery swap on an open battery ticket (RIA-3822). */
export function useSwapBattery() {
  return useTicketResolutionMutation((backend, ticketId, note) =>
    backend.swapBattery(ticketId, note),
  );
}

export function useStays() {
  const backend = useBackend();
  return useQuery({ queryKey: keys.stays, queryFn: () => backend.stays() });
}

export function useKpis(month: string) {
  const backend = useBackend();
  return useQuery({ queryKey: keys.kpis(month), queryFn: () => backend.kpis(month) });
}

export function useTechMetrics() {
  const backend = useBackend();
  return useQuery({ queryKey: keys.techMetrics, queryFn: () => backend.techMetrics() });
}

export interface BuyPassInput {
  passType: PassType;
  paymentMethod: string;
  idempotencyKey: string;
  /** The total the guest was shown, so a price changed since is refused, not charged. */
  expectedTotalCents?: number;
}

export function useBuyPass() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ passType, paymentMethod, idempotencyKey, expectedTotalCents }: BuyPassInput) =>
      backend.buyPass(passType, paymentMethod, idempotencyKey, expectedTotalCents),
    onSuccess: (pass) => {
      client.setQueryData(keys.pass, pass);
      void client.invalidateQueries({ queryKey: keys.passHistory });
    },
  });
}

export function useStartTrip() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (vehicleCode: string) => backend.startTrip(vehicleCode),
    onSuccess: (trip) => {
      client.setQueryData(keys.trip(trip.id), trip);
      void client.invalidateQueries({ queryKey: keys.trips });
      void client.invalidateQueries({ queryKey: keys.hubs });
      void client.invalidateQueries({ queryKey: keys.pass });
      // A trip on the booked bike uses the booking.
      void client.invalidateQueries({ queryKey: keys.reservation });
    },
  });
}

export function useEndTrip() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ tripId, hubId }: { tripId: string; hubId: string }) =>
      backend.endTrip(tripId, hubId),
    onSuccess: (trip: Trip) => {
      client.setQueryData(keys.trip(trip.id), trip);
      void client.invalidateQueries({ queryKey: keys.trips });
      void client.invalidateQueries({ queryKey: keys.hubs });
    },
  });
}

export function useReportProblem() {
  const backend = useBackend();
  return useMutation({
    mutationFn: ({ tripId, description }: { tripId: string; description: string }) =>
      backend.reportProblem(tripId, description),
  });
}

export function useRegisterHub() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (request: RegisterHubRequest) => backend.registerHub(request),
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: keys.hubs });
      void client.invalidateQueries({ queryKey: keys.fleetDashboard });
    },
  });
}

/** Renames and moves a hub (RIA-1149); the routes and the fleet show its name. */
export function useUpdateHub() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ hubId, ...request }: UpdateHubRequest & { hubId: string }) =>
      backend.updateHub(hubId, request),
    onSuccess: () =>
      Promise.all(
        [keys.hubs, keys.routes, keys.fleet].map((queryKey) =>
          client.invalidateQueries({ queryKey }),
        ),
      ),
  });
}

export function useRemoveHub() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (hubId: string) => backend.removeHub(hubId),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.hubs }),
  });
}

export function useRegisterVehicle() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({
      hubId,
      code,
      type,
    }: {
      hubId: string;
      code: string;
      type?: import('./types').VehicleType;
    }) => backend.registerVehicle(hubId, code, type),
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: keys.fleet });
      void client.invalidateQueries({ queryKey: keys.hubs });
      void client.invalidateQueries({ queryKey: keys.fleetDashboard });
    },
  });
}

interface StatusChange {
  vehicleId: string;
  status: VehicleStatus;
}

/**
 * Optimistic: the table shows the new status at once. If the backend refuses, the snapshot is
 * put back and the caller shows why.
 */
export function useChangeVehicleStatus() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ vehicleId, status }: StatusChange) =>
      backend.changeVehicleStatus(vehicleId, status),
    onMutate: async ({ vehicleId, status }) => {
      await client.cancelQueries({ queryKey: keys.fleet });
      const previous = client.getQueryData<FleetVehicle[]>(keys.fleet);
      client.setQueryData<FleetVehicle[]>(keys.fleet, (current) =>
        current?.map((v) => (v.id === vehicleId ? { ...v, status, bookable: false } : v)),
      );
      return { previous };
    },
    onError: (_error, _change, context) => {
      if (context?.previous) client.setQueryData(keys.fleet, context.previous);
    },
    onSettled: () => {
      void client.invalidateQueries({ queryKey: keys.fleet });
      void client.invalidateQueries({ queryKey: keys.hubs });
      void client.invalidateQueries({ queryKey: keys.fleetDashboard });
    },
  });
}

interface RelocateVehicle {
  vehicleId: string;
  hubId: string;
}

export function useRelocateVehicle() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ vehicleId, hubId }: RelocateVehicle) =>
      backend.relocateVehicle(vehicleId, hubId),
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: keys.fleet });
      void client.invalidateQueries({ queryKey: keys.hubs });
      void client.invalidateQueries({ queryKey: keys.fleetDashboard });
    },
  });
}

export function useOpenTicket() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (request: OpenTicketRequest) => backend.openTicket(request),
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: keys.tickets });
      void client.invalidateQueries({ queryKey: keys.fleet });
      void client.invalidateQueries({ queryKey: keys.fleetDashboard });
    },
  });
}

/** The suggested routes (RIA-116). The bikes at each first hub change, so they are read again. */
export function useRoutes() {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.routes,
    queryFn: () => backend.routes(),
    refetchInterval: LIVE_REFRESH_MS,
  });
}

export function useRoute(id: string) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.route(id),
    queryFn: () => backend.route(id),
    refetchInterval: LIVE_REFRESH_MS,
    // A route that does not exist will not appear on a second try.
    retry: (failures, error) => !isProblem(error, 404) && failures < 1,
  });
}

/** A hotel manager or admin publishes a route (RIA-115); the route lists read it again. */
export function usePublishRoute() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (request: PublishRouteRequest) => backend.publishRoute(request),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.routes }),
  });
}

/** Checks a guest out early or cancels a stay (RIA-1147). */
export function useChangeStay() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ stayId, kind }: { stayId: string; kind: 'checkOut' | 'cancel' }) =>
      kind === 'checkOut' ? backend.checkOutStay(stayId) : backend.cancelStay(stayId),
    // Also after a refusal: the list may be what was out of date.
    onSettled: () => client.invalidateQueries({ queryKey: keys.stays }),
  });
}

/** The manager of the route's hotel, or an admin, changes it (RIA-1149). */
export function useUpdateRoute() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, ...request }: PublishRouteRequest & { id: string }) =>
      backend.updateRoute(id, request),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.routes }),
  });
}

export function useDeleteRoute() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => backend.deleteRoute(id),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.routes }),
  });
}

export function useRegisterStay() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (request: RegisterStayRequest) => backend.registerStay(request),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.stays }),
  });
}

/** The rules of use of the hotel group (RIA-96). */
export function useUsageRule() {
  const backend = useBackend();
  return useQuery({ queryKey: keys.usageRule, queryFn: () => backend.usageRule() });
}

export function useChangeUsageRule() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (maxTripDurationMinutes: number) => backend.changeUsageRule(maxTripDurationMinutes),
    onSuccess: (rule) => client.setQueryData(keys.usageRule, rule),
  });
}

/** Per-hotel allowed vehicle types visible to the manager or admin (RIA-3823, BR14). */
export function useHotelVehicleTypeRules() {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.hotelVehicleTypeRules,
    queryFn: () => backend.hotelVehicleTypeRules(),
  });
}

export function useChangeHotelVehicleTypeRule() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({
      hotelId,
      allowedTypes,
    }: {
      hotelId: string;
      allowedTypes: import('./types').VehicleType[];
    }) => backend.changeHotelVehicleTypeRule(hotelId, allowedTypes),
    onSuccess: () => void client.invalidateQueries({ queryKey: keys.hotelVehicleTypeRules }),
  });
}

/** A hub's capacity (RIA-96, BR10); the hubs are read again with their new free slots. */
export function useChangeHubCapacity() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ hubId, capacity }: { hubId: string; capacity: number }) =>
      backend.changeHubCapacity(hubId, capacity),
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: keys.hubs });
      void client.invalidateQueries({ queryKey: keys.fleetDashboard });
    },
  });
}

/** The accounts an admin manages (RIA-113); the search runs on the platform. */
export function useAccounts(search: string) {
  const backend = useBackend();
  return useQuery({
    queryKey: keys.accountSearch(search.trim()),
    queryFn: () => backend.accounts(search),
    placeholderData: (previous) => previous,
    retry: false,
  });
}

// The account as the platform stored it shows at once in every cached search; the refetch then
// brings any other change.
function useAccountMutation<V>(run: (variables: V) => Promise<Account>) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: run,
    onSuccess: (account) => {
      client.setQueriesData<Account[]>({ queryKey: keys.accounts }, (current) =>
        current?.map((a) => (a.id === account.id ? account : a)),
      );
      void client.invalidateQueries({ queryKey: keys.accounts });
    },
  });
}

// The answer holds a temporary password, so it leaves the cache as soon as nothing shows it.
export function useCreateAccount() {
  const backend = useBackend();
  const client = useQueryClient();
  return useMutation({
    mutationFn: (request: NewAccountRequest) => backend.createAccount(request),
    gcTime: 0,
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: keys.accounts });
    },
  });
}

export function useChangeAccountRoles() {
  const backend = useBackend();
  return useAccountMutation(({ accountId, roles }: { accountId: string; roles: AccountRole[] }) =>
    backend.changeAccountRoles(accountId, roles),
  );
}

export function useChangeAccountStatus() {
  const backend = useBackend();
  return useAccountMutation(({ accountId, active }: { accountId: string; active: boolean }) =>
    backend.changeAccountStatus(accountId, active),
  );
}
