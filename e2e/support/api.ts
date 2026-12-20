import { APP_URL, KEYCLOAK_URL, devUserPassword } from './env';

// Test data goes in through the public API, as an operator would enter it, never straight into
// the database. Tokens come from riaride-dev-cli, the dev-only client that allows the password
// grant (infra/keycloak/create-dev-users.sh).
export async function tokenFor(username: string, password = devUserPassword()): Promise<string> {
  const response = await fetch(`${KEYCLOAK_URL}/realms/riaride/protocol/openid-connect/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'password',
      client_id: 'riaride-dev-cli',
      username,
      password,
    }),
  });
  if (!response.ok) {
    throw new Error(`Login of ${username} failed with status ${response.status}`);
  }
  const body = (await response.json()) as { access_token: string };
  return body.access_token;
}

export async function call(
  token: string,
  method: string,
  path: string,
  body?: unknown,
  headers: Record<string, string> = {},
): Promise<unknown> {
  const response = await fetch(`${APP_URL}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/json',
      'Content-Type': 'application/json',
      ...headers,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!response.ok) {
    throw new Error(`${method} ${path} failed with status ${response.status}`);
  }
  return response.status === 204 ? undefined : response.json();
}

export interface Bike {
  id: string;
  code: string;
  hubId: string;
}

// A tourist-spot hub with fresh bikes, unique to this run, so runs never depend on each other.
export async function hubWithBikes(token: string, run: string, codes: string[]): Promise<Bike[]> {
  const hub = (await call(token, 'POST', '/api/v1/hubs', {
    name: `E2E hub ${run}`,
    kind: 'TOURIST_SPOT',
    latitude: 40.6443,
    longitude: -8.6455,
    capacity: 10,
  })) as { id: string };
  const bikes: Bike[] = [];
  for (const code of codes) {
    const bike = (await call(token, 'POST', `/api/v1/hubs/${hub.id}/vehicles`, {
      code,
      type: 'E_BIKE',
    })) as { id: string; code: string };
    bikes.push({ id: bike.id, code: bike.code, hubId: hub.id });
  }
  return bikes;
}

export async function retire(token: string, bike: Bike): Promise<void> {
  await call(token, 'PUT', `/api/v1/vehicles/${bike.id}/status`, { status: 'RETIRED' });
}

// The Keycloak user id of the logged-in user, the token's subject. The token comes from Keycloak
// itself, so it is only decoded, not verified.
export function subjectOf(token: string): string {
  const payload = token.split('.')[1] ?? '';
  return (JSON.parse(Buffer.from(payload, 'base64url').toString('utf8')) as { sub: string }).sub;
}

// An operator opens a ticket for the bike (RIA-92).
export async function openTicket(
  operatorToken: string,
  bikeCode: string,
  description = 'Chain keeps slipping',
): Promise<string> {
  const ticket = (await call(operatorToken, 'POST', '/api/v1/tickets', {
    vehicleCode: bikeCode,
    description,
  })) as { id: string };
  return ticket.id;
}

// An operator opens a ticket for the bike and assigns it to the technician (RIA-92, RIA-93).
export async function ticketAssignedTo(
  operatorToken: string,
  bikeCode: string,
  technicianId: string,
): Promise<string> {
  const ticket = { id: await openTicket(operatorToken, bikeCode) };
  await call(operatorToken, 'PUT', `/api/v1/tickets/${ticket.id}/technician`, { technicianId });
  return ticket.id;
}

// Opens a battery ticket and assigns it to the technician (RIA-3822).
export async function batteryTicketAssignedTo(
  operatorToken: string,
  bikeCode: string,
  technicianId: string,
): Promise<string> {
  const ticket = (await call(operatorToken, 'POST', '/api/v1/tickets', {
    vehicleCode: bikeCode,
    description: 'Battery depleted during E2E test',
    faultCode: 'BATTERY',
  })) as { id: string };
  await call(operatorToken, 'PUT', `/api/v1/tickets/${ticket.id}/technician`, { technicianId });
  return ticket.id;
}

// The technician closes the ticket (RIA-94), so a test leaves no open ticket in their list.
export async function closeTicket(technicianToken: string, ticketId: string): Promise<void> {
  await call(technicianToken, 'POST', `/api/v1/tickets/${ticketId}/close`);
}

// The lifecycle state of a bike, as the hub lists it.
export async function bikeStatus(token: string, hubId: string, code: string): Promise<string> {
  const bikes = (await call(token, 'GET', `/api/v1/hubs/${hubId}/vehicles`)) as {
    code: string;
    status: string;
  }[];
  const bike = bikes.find((b) => b.code === code);
  if (!bike) throw new Error(`Bike ${code} is not listed at its hub`);
  return bike.status;
}

// The latest battery percentage of a bike, as the hub lists it (RIA-3822).
export async function bikeBattery(
  token: string,
  hubId: string,
  code: string,
): Promise<number | null> {
  const bikes = (await call(token, 'GET', `/api/v1/hubs/${hubId}/vehicles`)) as {
    code: string;
    batteryPct: number | null;
  }[];
  const bike = bikes.find((b) => b.code === code);
  if (!bike) throw new Error(`Bike ${code} is not listed at its hub`);
  return bike.batteryPct;
}

interface Account {
  id: string;
  username: string;
}

// The admin sets the staff roles of the account with this username and makes sure it is active
// (RIA-113), so the test starts and ends from the same state whatever an earlier run left.
export async function resetAccount(
  adminToken: string,
  username: string,
  roles: string[],
): Promise<void> {
  const query = new URLSearchParams({ search: username });
  const accounts = (await call(adminToken, 'GET', `/api/v1/admin/accounts?${query}`)) as Account[];
  const account = accounts.find((a) => a.username === username);
  if (!account) throw new Error(`No account ${username}: run infra/keycloak/create-dev-users.sh`);
  await call(adminToken, 'PUT', `/api/v1/admin/accounts/${account.id}/status`, { active: true });
  await call(adminToken, 'PUT', `/api/v1/admin/accounts/${account.id}/roles`, { roles });
}

export interface PassPrice {
  passType: string;
  priceCents: number;
}

// RIA-121: the base prices are public, as the landing page shows them before login.
export async function passPrices(): Promise<PassPrice[]> {
  const response = await fetch(`${APP_URL}/api/v1/pass-prices`, {
    headers: { Accept: 'application/json' },
  });
  if (!response.ok) throw new Error(`GET /api/v1/pass-prices failed with ${response.status}`);
  return (await response.json()) as PassPrice[];
}

export async function setPassPrice(
  token: string,
  passType: string,
  priceCents: number,
): Promise<void> {
  await call(token, 'PUT', `/api/v1/pass-prices/${passType}`, { priceCents });
}

export interface Route {
  id: string;
  name: string;
  stops: { hubId: string; name: string }[];
  bookableBikesAtStart: number;
}

// RIA-115: a hub at Marés Praia unique to this run, and a route a Marés Praia manager publishes
// from it, through the given tourist spot, back to it.
export async function routeFromMaresPraia(
  operatorToken: string,
  managerToken: string,
  run: string,
  throughHubId: string,
): Promise<Route> {
  const hotelHub = (await call(operatorToken, 'POST', '/api/v1/hubs', {
    name: `E2E Marés Praia ${run}`,
    kind: 'HOTEL',
    hotel: 'Marés Praia',
    latitude: 40.6434,
    longitude: -8.7466,
    capacity: 10,
  })) as { id: string };
  return (await call(managerToken, 'POST', '/api/v1/routes', {
    name: `E2E route ${run}`,
    hubIds: [hotelHub.id, throughHubId, hotelHub.id],
  })) as Route;
}
