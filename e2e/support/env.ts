// Where the stack runs and how the synthetic users log in. The password is the one
// infra/keycloak/create-dev-users.sh gives every dev user (DEV_USER_PASSWORD in infra/.env);
// it is read from the environment, never written in the tests.
export const APP_URL = process.env.E2E_BASE_URL ?? 'http://localhost:8081';
export const KEYCLOAK_URL = process.env.E2E_KEYCLOAK_URL ?? 'http://localhost:8180';

export function devUserPassword(): string {
  const password = process.env.DEV_USER_PASSWORD;
  if (!password) {
    throw new Error('Set DEV_USER_PASSWORD to the password of the dev users (infra/.env)');
  }
  return password;
}

export const OPERATOR = 'operator.rodaleve';
export const TECHNICIAN = 'technician.rodaleve';
export const ADMIN = 'admin.riaride';
// Starts with no role (infra/keycloak/create-dev-users.sh); the account administration test gives
// them one (RIA-113) and takes it away again.
export const NEWCOMER = 'newcomer.rodaleve';
export const HOTEL_MANAGER = 'manager.centro';
export const SALINAS_MANAGER = 'manager.salinas';
export const MANAGER_PRAIA = 'manager.praia';
export const GUEST = 'guest.demo';
