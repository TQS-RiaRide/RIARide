import Keycloak from 'keycloak-js';
import type { AuthClient, LoginOptions } from './authClient';

export interface KeycloakConfig {
  url: string;
  realm: string;
  clientId: string;
}

// Refresh the access token when it expires within this many seconds.
const MIN_TOKEN_VALIDITY_SECONDS = 30;

// Authorization Code with PKCE; keycloak-js keeps the tokens in memory only, never in storage
// (ADR 0009, architecture section 10).
export function createKeycloakClient(config: KeycloakConfig): AuthClient {
  const keycloak = new Keycloak(config);
  // keycloak-js can only be initialized once, and React runs effects twice in StrictMode.
  let initialized: Promise<boolean> | undefined;

  return {
    init() {
      // check-sso: a page reload keeps the Keycloak session instead of asking to log in again.
      // The check runs in a hidden iframe that loads silent-check-sso.html, so the page does
      // not redirect to Keycloak and back on every load.
      initialized ??= keycloak.init({
        onLoad: 'check-sso',
        silentCheckSsoRedirectUri: window.location.origin + '/silent-check-sso.html',
        pkceMethod: 'S256',
        checkLoginIframe: false,
        enableLogging: false,
      });
      return initialized;
    },
    async login(options: LoginOptions = {}) {
      await keycloak.login({ redirectUri: window.location.href, ...options });
    },
    async logout() {
      await keycloak.logout({ redirectUri: window.location.origin + '/' });
    },
    async getToken() {
      await keycloak.updateToken(MIN_TOKEN_VALIDITY_SECONDS);
      if (!keycloak.token) {
        throw new Error('Not logged in');
      }
      return keycloak.token;
    },
  };
}
