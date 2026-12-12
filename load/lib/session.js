// Logs a guest in as the SPA does, and keeps their access token fresh, for book-and-start.js.
// Deployed realms have no client that allows the password grant (infra/deploy/create-demo-users.sh),
// so the login runs the authorization code flow with PKCE on riaride-spa through Keycloak's login
// page. Every request is tagged flow:auth, so no threshold measures it.
import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import {
  authorizeUrl,
  codeFromRedirect,
  extractLoginAction,
  isExpiring,
  sessionFrom,
  tokenUrl,
} from './oidc.js';

const AUTH = { flow: 'auth' };

const randomUrlSafe = (bytes) => encoding.b64encode(crypto.randomBytes(bytes), 'rawurl');

function tokens(cfg, form, what) {
  const response = http.post(tokenUrl(cfg.keycloakUrl), form, { tags: { ...AUTH, step: what } });
  if (response.status !== 200) {
    throw new Error(`${what} failed with HTTP ${response.status}: ${response.body}`);
  }
  return sessionFrom(response.json(), Date.now());
}

/**
 * Logs `username` in: opens the login page, posts the password to its form and exchanges the code
 * for tokens. Each login has its own cookie jar, so no Keycloak session carries over to the next.
 * cfg = { keycloakUrl, clientId, redirectUri }.
 */
export function login(cfg, username, password) {
  const jar = new http.CookieJar();
  const verifier = randomUrlSafe(32);
  const state = randomUrlSafe(16);
  const page = http.get(
    authorizeUrl({
      keycloakUrl: cfg.keycloakUrl,
      clientId: cfg.clientId,
      redirectUri: cfg.redirectUri,
      state,
      codeChallenge: crypto.sha256(verifier, 'base64rawurl'),
    }),
    { jar, tags: { ...AUTH, step: 'login-page' } },
  );
  if (page.status !== 200) {
    throw new Error(`The login page of ${username} answered HTTP ${page.status}`);
  }
  const submitted = http.post(
    extractLoginAction(page.body),
    { username, password, credentialId: '' },
    { jar, redirects: 0, tags: { ...AUTH, step: 'login-form' } },
  );
  if (submitted.status !== 302) {
    throw new Error(`The login of ${username} answered HTTP ${submitted.status}, not a redirect: wrong password?`);
  }
  const code = codeFromRedirect(submitted.headers.Location, state);
  return tokens(
    cfg,
    {
      grant_type: 'authorization_code',
      client_id: cfg.clientId,
      code,
      redirect_uri: cfg.redirectUri,
      code_verifier: verifier,
    },
    'code exchange',
  );
}

/** The session with an access token valid for at least 30 s more, refreshed if needed. */
export function fresh(cfg, session) {
  if (!isExpiring(session, Date.now())) {
    return session;
  }
  return tokens(
    cfg,
    { grant_type: 'refresh_token', client_id: cfg.clientId, refresh_token: session.refreshToken },
    'token refresh',
  );
}
