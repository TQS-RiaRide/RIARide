// Unit tests of the login helpers of book-and-start.js, run with `npm test` (node:test).
import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  authorizeUrl,
  codeFromRedirect,
  extractLoginAction,
  isExpiring,
  sessionFrom,
  tokenUrl,
} from '../lib/oidc.js';

// Keycloak's login page for riaride-spa, from the local stack (Keycloakify theme). The form is
// rendered in the browser, so the action is only in the page's kcContext, as "loginAction".
const loginPage = readFileSync(new URL('./fixtures/keycloak-login.html', import.meta.url), 'utf8');

describe('authorizeUrl', () => {
  it('asks the realm for a code with PKCE', () => {
    const url = new URL(
      authorizeUrl({
        keycloakUrl: 'https://h/auth',
        clientId: 'riaride-spa',
        redirectUri: 'https://h/',
        state: 's1',
        codeChallenge: 'c1',
      }),
    );

    assert.equal(url.origin + url.pathname, 'https://h/auth/realms/riaride/protocol/openid-connect/auth');
    assert.deepEqual(Object.fromEntries(url.searchParams), {
      client_id: 'riaride-spa',
      redirect_uri: 'https://h/',
      response_type: 'code',
      scope: 'openid',
      state: 's1',
      code_challenge: 'c1',
      code_challenge_method: 'S256',
    });
  });
});

describe('tokenUrl', () => {
  it('is the realm token endpoint', () => {
    assert.equal(tokenUrl('https://h/auth'), 'https://h/auth/realms/riaride/protocol/openid-connect/token');
  });
});

describe('extractLoginAction', () => {
  it('reads the action from the kcContext of the Keycloakify page', () => {
    const action = extractLoginAction(loginPage);

    const url = new URL(action);
    assert.equal(url.pathname, '/realms/riaride/login-actions/authenticate');
    for (const parameter of ['session_code', 'execution', 'tab_id']) {
      assert.ok(url.searchParams.get(parameter), `${parameter} in ${action}`);
    }
    assert.equal(url.searchParams.get('client_id'), 'riaride-spa');
    assert.ok(!action.includes('&amp;'), action);
    assert.ok(!action.includes('\\u0026'), action);
    assert.ok(!action.includes('\\/'), action);
  });

  it('decodes the entities of a plain form action', () => {
    const html =
      '<form id="kc-form-login" action="https://h/auth/realms/riaride/login-actions/authenticate?a=1&amp;b=2">';

    assert.equal(extractLoginAction(html), 'https://h/auth/realms/riaride/login-actions/authenticate?a=1&b=2');
  });

  it('decodes the JSON escapes of a kcContext action', () => {
    const html = '"loginAction": "https:\\/\\/h\\/authenticate?a=1\\u0026b=2",';

    assert.equal(extractLoginAction(html), 'https://h/authenticate?a=1&b=2');
  });

  it('refuses a page without a login form', () => {
    assert.throws(() => extractLoginAction('<html></html>'), (error) => {
      assert.ok(error instanceof Error);
      assert.match(error.message, /login form/);
      return true;
    });
  });
});

describe('codeFromRedirect', () => {
  it('returns the code of a redirect with the expected state', () => {
    assert.equal(codeFromRedirect('http://localhost:8081/?state=s&session_state=x&code=abc', 's'), 'abc');
  });

  it('refuses a redirect with another state', () => {
    assert.throws(() => codeFromRedirect('http://localhost:8081/?state=t&code=abc', 's'), /state/);
  });

  it('reports the error of a refused login', () => {
    assert.throws(
      () => codeFromRedirect('http://localhost:8081/?state=s&error=invalid_grant', 's'),
      /invalid_grant/,
    );
  });

  it('refuses a missing redirect', () => {
    assert.throws(() => codeFromRedirect(undefined, 's'), /redirect/);
  });
});

describe('isExpiring', () => {
  it('is false more than 30 s before expiry', () => {
    assert.equal(isExpiring({ expiresAtMs: 100000 }, 69999), false);
  });

  it('is true from 30 s before expiry', () => {
    assert.equal(isExpiring({ expiresAtMs: 100000 }, 70000), true);
  });

  it('is true after expiry', () => {
    assert.equal(isExpiring({ expiresAtMs: 100000 }, 200000), true);
  });
});

describe('sessionFrom', () => {
  it('keeps the tokens and when the access token expires', () => {
    assert.deepEqual(sessionFrom({ access_token: 'a', refresh_token: 'r', expires_in: 300 }, 1000), {
      accessToken: 'a',
      refreshToken: 'r',
      expiresAtMs: 301000,
    });
  });
});
