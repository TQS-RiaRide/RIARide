// Where the stack runs and how the synthetic users log in. The password is the one
// infra/keycloak/create-dev-users.sh gives every dev user (DEV_USER_PASSWORD in infra/.env);
// it is read from the environment, never written in the tests.
export const APP_URL = process.env.E2E_BASE_URL ?? 'http://localhost:8081';
export const KEYCLOAK_URL = process.env.E2E_KEYCLOAK_URL ?? 'http://localhost:8180';
// Mosquitto, where the tests stand in for the bikes they create (support/bikes.ts).
export const MQTT_URL = process.env.E2E_MQTT_URL ?? 'mqtt://localhost:1883';

export function devUserPassword(): string {
  const password = process.env.DEV_USER_PASSWORD;
  if (!password) {
    throw new Error('Set DEV_USER_PASSWORD to the password of the dev users (infra/.env)');
  }
  return password;
}

export const OPERATOR = 'operator.rodaleve';
export const TECHNICIAN = 'technician.rodaleve';
// Starts with no role (infra/keycloak/create-dev-users.sh); the account administration test gives
// them one (RIA-113) and takes it away again.
export const NEWCOMER = 'newcomer.rodaleve';
export const MANAGER_PRAIA = 'manager.praia';
export const GUEST = 'guest.demo';
export const MANAGER_CENTRO = 'manager.centro';
export const ADMIN = 'admin.riaride';
export const MANAGER_SALINAS = 'manager.salinas';
// Names used by set-base-pass-prices.spec.ts (from dev); same users as above.
export const HOTEL_MANAGER = MANAGER_CENTRO;
export const SALINAS_MANAGER = MANAGER_SALINAS;
