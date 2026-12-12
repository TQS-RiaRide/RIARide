import { randomUUID } from 'node:crypto';
import { APP_URL } from './env';
import { call, tokenFor } from './api';

// Arrange steps for the guest flows, through the public API (docs/reports/product-specification/
// 05-api.md). Every guest is new and unique to the run, so tests never share a pass or a trip.

/** Hotel ids fixed by the backend's first migration (infra/README.md). */
export const HOTELS = {
  centro: { id: '00000000-0000-0000-0000-000000000001', name: 'Marés Centro' },
  praia: { id: '00000000-0000-0000-0000-000000000002', name: 'Marés Praia' },
  salinas: { id: '00000000-0000-0000-0000-000000000003', name: 'Marés Salinas' },
} as const;

/** A password for the throwaway guests of this run, new each run, so none is known in advance. */
export const GUEST_PASSWORD = `Ria-${randomUUID()}`;

export interface Stay {
  id: string;
  stayCode: string;
  guestName: string;
  checkIn: string;
  checkOut: string;
}

export interface Guest {
  email: string;
  password: string;
  stay: Stay;
}

/** A date in Vila Ria (Europe/Lisbon) as yyyy-mm-dd, days from today. */
export function lisbonDate(daysFromToday: number): string {
  const date = new Date(Date.now() + daysFromToday * 24 * 60 * 60 * 1000);
  return date.toLocaleDateString('en-CA', { timeZone: 'Europe/Lisbon' });
}

/** A readable name no other worker or run uses: the prefix plus 8 random characters. */
export function unique(prefix: string): string {
  return `${prefix}-${randomUUID().slice(0, 8)}`.toUpperCase();
}

/**
 * A code for a bike a test registers. The simulator of the local stack ignores its prefix
 * (IGNORED_VEHICLE_PREFIXES in infra/compose.yaml), so only the test stands in for the bike.
 */
export function uniqueBikeCode(): string {
  return unique('E2E');
}

export async function stayAt(
  managerToken: string,
  hotelId: string,
  checkIn = lisbonDate(-1),
  checkOut = lisbonDate(3),
  guestName = 'Rita Almeida',
): Promise<Stay> {
  return (await call(managerToken, 'POST', '/api/v1/stays', {
    hotelId,
    guestName,
    checkIn,
    checkOut,
  })) as Stay;
}

/** Signs up through the public endpoint, as the sign-up form does; answers the raw response. */
export async function signUp(email: string, password: string, stayCode: string): Promise<Response> {
  return fetch(`${APP_URL}/api/v1/guests`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
    body: JSON.stringify({ email, password, stayCode }),
  });
}

export function newGuestEmail(): string {
  return `${unique('e2e-guest').toLowerCase()}@example.test`;
}

/** A guest with an active stay at the hotel and an account, not logged in anywhere yet. */
export async function guestWithStay(managerToken: string, hotelId: string): Promise<Guest> {
  const stay = await stayAt(managerToken, hotelId);
  const email = newGuestEmail();
  const response = await signUp(email, GUEST_PASSWORD, stay.stayCode);
  if (response.status !== 201) {
    throw new Error(`Sign-up of ${email} failed with status ${response.status}`);
  }
  return { email, password: GUEST_PASSWORD, stay };
}

export async function guestToken(guest: Guest): Promise<string> {
  return tokenFor(guest.email, guest.password);
}

export type PassType = 'ONE_DAY' | 'THREE_DAY' | 'STAY';

export interface Pass {
  id: string;
  passType: PassType;
  status: 'PENDING' | 'INACTIVE' | 'ACTIVE' | 'CLOSED';
  priceCents: number;
  depositCents: number;
  expiresAt: string | null;
  stayEndsAt: string | null;
}

export async function buyPass(
  token: string,
  passType: PassType,
  paymentMethod = 'pm_card_visa',
): Promise<Pass> {
  return (await call(
    token,
    'POST',
    '/api/v1/passes',
    { passType, paymentMethod },
    { 'Idempotency-Key': randomUUID() },
  )) as Pass;
}

export async function currentPass(token: string): Promise<Pass | null> {
  const response = await fetch(`${APP_URL}/api/v1/passes/current`, {
    headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' },
  });
  if (response.status === 404) return null;
  if (!response.ok) throw new Error(`GET /api/v1/passes/current failed: ${response.status}`);
  return (await response.json()) as Pass;
}

export interface Trip {
  id: string;
  status: string;
  vehicleCode: string;
}

export async function startTrip(token: string, vehicleCode: string): Promise<Trip> {
  return (await call(token, 'POST', '/api/v1/trips', { vehicleCode })) as Trip;
}

export async function trip(token: string, id: string): Promise<Trip> {
  return (await call(token, 'GET', `/api/v1/trips/${id}`)) as Trip;
}

export async function endTrip(token: string, id: string, hubId: string): Promise<Trip> {
  return (await call(token, 'POST', `/api/v1/trips/${id}/end`, { hubId })) as Trip;
}

export interface Hub {
  id: string;
  name: string;
  capacity: number;
}

/** A hub unique to the run; a hotel hub needs the hotel's name. */
export async function newHub(
  operatorToken: string,
  name: string,
  capacity: number,
  position = { latitude: 40.6443, longitude: -8.6455 },
  hotel?: string,
): Promise<Hub> {
  return (await call(operatorToken, 'POST', '/api/v1/hubs', {
    name,
    kind: hotel ? 'HOTEL' : 'TOURIST_SPOT',
    hotel,
    ...position,
    capacity,
  })) as Hub;
}

export async function registerBike(
  operatorToken: string,
  hubId: string,
  code: string,
): Promise<{ id: string; code: string }> {
  return (await call(operatorToken, 'POST', `/api/v1/hubs/${hubId}/vehicles`, {
    code,
    type: 'E_BIKE',
  })) as { id: string; code: string };
}

export async function setVehicleStatus(
  operatorToken: string,
  vehicleId: string,
  status: 'AVAILABLE' | 'MAINTENANCE' | 'RETIRED',
): Promise<void> {
  await call(operatorToken, 'PUT', `/api/v1/vehicles/${vehicleId}/status`, { status });
}

export async function setCapacity(token: string, hubId: string, capacity: number): Promise<void> {
  await call(token, 'PUT', `/api/v1/hubs/${hubId}/capacity`, { capacity });
}

export interface HubVehicle {
  code: string;
  status: string;
  batteryPct: number | null;
  bookable: boolean;
}

export async function vehiclesAt(token: string, hubId: string): Promise<HubVehicle[]> {
  return (await call(token, 'GET', `/api/v1/hubs/${hubId}/vehicles`)) as HubVehicle[];
}
