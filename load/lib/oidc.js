// Pure helpers of the login in book-and-start.js: the authorization code flow with PKCE on the
// SPA's client, as a browser runs it, since deployed realms have no client that allows the
// password grant (infra/deploy/create-demo-users.sh). No k6 import, so Node can test them, and no
// URL class, which k6 does not have.

const REALM_PATH = '/realms/riaride/protocol/openid-connect';

const query = (parameters) =>
  Object.entries(parameters)
    .map(([name, value]) => `${encodeURIComponent(name)}=${encodeURIComponent(value)}`)
    .join('&');

/** The address that starts a login of `clientId`, which comes back to `redirectUri` with a code. */
export function authorizeUrl({ keycloakUrl, clientId, redirectUri, state, codeChallenge }) {
  return `${keycloakUrl}${REALM_PATH}/auth?${query({
    client_id: clientId,
    redirect_uri: redirectUri,
    response_type: 'code',
    scope: 'openid',
    state,
    code_challenge: codeChallenge,
    code_challenge_method: 'S256',
  })}`;
}

/** The realm's token endpoint. */
export function tokenUrl(keycloakUrl) {
  return `${keycloakUrl}${REALM_PATH}/token`;
}

/**
 * Where the login page posts the username and password: a plain form's action (HTML entities), or
 * the "loginAction" of the kcContext a Keycloakify page renders the form from (JSON escapes).
 */
export function extractLoginAction(html) {
  const form = /<form[^>]*\saction="([^"]+)"/.exec(html);
  if (form) {
    return form[1].replace(/&amp;/g, '&');
  }
  const context = /"loginAction"\s*:\s*"((?:[^"\\]|\\.)*)"/.exec(html);
  if (context) {
    return JSON.parse(`"${context[1]}"`);
  }
  throw new Error('No login form in the login page: is it the Keycloak login page of the realm?');
}

/** The code in the redirect back to the client, once its state is the one the login sent. */
export function codeFromRedirect(location, expectedState) {
  if (!location) {
    throw new Error('The login did not redirect back to the client');
  }
  const queryString = location.split('#')[0].split('?')[1] ?? '';
  const parameters = {};
  for (const pair of queryString.split('&')) {
    const [name, value = ''] = pair.split('=');
    parameters[decodeURIComponent(name)] = decodeURIComponent(value.replace(/\+/g, ' '));
  }
  if (parameters.error) {
    throw new Error(`The login was refused: ${parameters.error} ${parameters.error_description ?? ''}`.trim());
  }
  if (parameters.state !== expectedState) {
    throw new Error(`The redirect has the state ${parameters.state}, not ${expectedState}`);
  }
  if (!parameters.code) {
    throw new Error('The redirect has no code');
  }
  return parameters.code;
}

/** Whether the access token expires within `marginMs`, so it must be refreshed before use. */
export function isExpiring(session, nowMs, marginMs = 30000) {
  return nowMs >= session.expiresAtMs - marginMs;
}

/** The session a token response gives at `nowMs`. */
export function sessionFrom(tokenResponseBody, nowMs) {
  return {
    accessToken: tokenResponseBody.access_token,
    refreshToken: tokenResponseBody.refresh_token,
    expiresAtMs: nowMs + tokenResponseBody.expires_in * 1000,
  };
}
