// k6 load test of the guest's critical flow, book and start a trip, then end it at the next hub
// (T5; QA Manual 5.4, workload model). Its thresholds are SLO1 (p95 < 500 ms on the book and the
// start requests) and SLO2 (errors < 1 %, where only 5xx answers and network errors count) of the
// Product Specification, section 4.2. Scenarios (lib/workload.js): smoke, load and peak.
//
// It needs the loadtest data (infra/loadtest/): one guest loadtest.NNN with a stay pass and one
// bike LT-NNN per virtual user, reset before each run, and the simulator answering the unlock and
// lock of those bikes. setup() logs every guest in through Keycloak's login page, as the SPA does,
// because deployed realms have no client that allows the password grant; token requests are tagged
// flow:auth and every threshold reads flow:trip only, so the login is never measured.
//
// Environment: SCENARIO (smoke, load, peak, stress or soak; default smoke), BASE_URL (the API, default
// http://localhost:8080), KEYCLOAK_URL (default http://localhost:8180), REDIRECT_URI (one the
// riaride-spa client allows, default http://localhost:8081/) and LOADTEST_GUEST_PASSWORD (the
// password of the loadtest users, required). See load/README.md.
import http from 'k6/http';
import exec from 'k6/execution';
import { check, sleep } from 'k6';
import { Trend } from 'k6/metrics';
import { fresh, login } from './lib/session.js';
import { HUBS, bookOutcome, guestFor, nextHubIndex, resumeAction, scenario, tripOutcome } from './lib/workload.js';

const SCENARIO = __ENV.SCENARIO || 'smoke';
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const AUTH_CONFIG = {
  keycloakUrl: __ENV.KEYCLOAK_URL || 'http://localhost:8180',
  clientId: 'riaride-spa',
  redirectUri: __ENV.REDIRECT_URI || 'http://localhost:8081/',
};
const POLL_INTERVAL_SECONDS = 0.5;

// maxVUs is how many guests setup() logs in, not a k6 option.
// thinkSeconds is the guest's pause between cycles, [min, max]; the stress scenario shortens it.
const { maxVUs, thinkSeconds = [2, 5], ...k6Options } = scenario(SCENARIO);
export const options = { ...k6Options, setupTimeout: '5m' };

// SLO2: a 4xx answer is the API refusing a request, not an error; only 5xx and network errors are.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 499 }));

// From the start request to the telemetry that confirms the unlock (BR13 fails it after 30 s).
const unlockConfirmation = new Trend('unlock_confirmation_ms', true);

const trip = (endpoint) => ({ flow: 'trip', endpoint });

export function setup() {
  const password = __ENV.LOADTEST_GUEST_PASSWORD;
  if (!password) {
    throw new Error('Set LOADTEST_GUEST_PASSWORD, the password of the loadtest users (infra/loadtest/)');
  }
  const sessions = [];
  for (let vu = 1; vu <= maxVUs; vu++) {
    sessions.push(login(AUTH_CONFIG, guestFor(vu).username, password));
  }
  return { sessions };
}

// Each virtual user's own guest, session and where its bike is docked, whether the bike is held
// for it, and the trip it started and has not seen end: a cycle that broke (a lost answer, an
// unlock still unconfirmed at 35 s, a failed end, an exception) resumes from that trip.
let state;

const think = () => sleep(thinkSeconds[0] + Math.random() * (thinkSeconds[1] - thinkSeconds[0]));

// A fresh token; if the refresh is refused, a new login. If that fails too, the error ends the
// cycle, which counts it as a failed check (see the default function).
function ensureSession() {
  try {
    state.session = fresh(AUTH_CONFIG, state.session);
  } catch (error) {
    console.warn(`VU ${exec.vu.idInTest}: ${error.message}; logging in again`);
    state.session = login(AUTH_CONFIG, state.username, __ENV.LOADTEST_GUEST_PASSWORD);
  }
}

function request(method, path, body, endpoint) {
  ensureSession();
  return http.request(method, `${BASE_URL}${path}`, body === null ? null : JSON.stringify(body), {
    headers: { Authorization: `Bearer ${state.session.accessToken}`, 'Content-Type': 'application/json' },
    tags: trip(endpoint),
  });
}

const readStatus = (tripId) => {
  const polled = request('GET', `/api/v1/trips/${tripId}`, null, 'trip-status');
  return polled.status === 200 ? polled.json('status') : undefined;
};

// Ends the trip at the next hub; if the end fails, the trip stays pending and the next cycle ends it.
function endTrip() {
  const nextHub = nextHubIndex(state.hubIndex);
  const ended = request('POST', `/api/v1/trips/${state.tripId}/end`, { hubId: HUBS[nextHub] }, 'end');
  if (check(ended, { 'end: 200': (r) => r.status === 200 }, trip('end'))) {
    state.hubIndex = nextHub;
    state.tripId = null;
  }
}

// Polls the trip until the unlock is confirmed or failed, or the virtual user stops waiting at
// 35 s. Only a confirmed unlock uses the booking; a failed one leaves it held for the next start,
// and a trip still starting stays pending, so the next cycle reads it again.
function waitForUnlock() {
  for (;;) {
    const status = readStatus(state.tripId);
    const outcome = tripOutcome(status, Date.now() - state.tripStartedAtMs);
    if (outcome === 'wait') {
      sleep(POLL_INTERVAL_SECONDS);
      continue;
    }
    unlockConfirmation.add(Date.now() - state.tripStartedAtMs, trip('trip-status'));
    if (outcome === 'confirmed') {
      state.bookingHeld = false;
    } else if (status === 'FAILED') {
      state.tripId = null;
    }
    return check(outcome, { 'start: unlock confirmed': (o) => o === 'confirmed' }, trip('start'));
  }
}

function rideAndEnd() {
  sleep(3 + Math.random() * 3); // the ride
  endTrip();
}

// The trip a broken cycle left: end it, wait for it, or forget it, as the platform sees it.
function resume() {
  switch (resumeAction(readStatus(state.tripId))) {
    case 'end':
      endTrip();
      break;
    case 'wait':
      if (waitForUnlock()) {
        rideAndEnd();
      }
      break;
    case 'forget':
      state.tripId = null;
      break;
    default: // not read: the next cycle reads it again
  }
}

function cycle() {
  if (state.tripId) {
    resume();
    if (state.tripId) {
      return;
    }
  }

  if (!state.bookingHeld) {
    const booked = request('POST', '/api/v1/reservations', { vehicleCode: state.vehicleCode }, 'book');
    const title = booked.status === 201 ? undefined : booked.json('title');
    if (!check(bookOutcome(booked.status, title), { 'book: bike held': (o) => o === 'held' }, trip('book'))) {
      console.warn(`VU ${exec.vu.idInTest}: book of ${state.vehicleCode} refused, HTTP ${booked.status} ${title}`);
      return;
    }
    state.bookingHeld = true;
  }

  // The start reuses the booking still held, or reserves the bike again if the hold expired (BR11).
  const started = request('POST', '/api/v1/trips', { vehicleCode: state.vehicleCode }, 'start');
  if (!check(started, { 'start: 202': (r) => r.status === 202 }, trip('start'))) {
    return;
  }
  state.tripId = started.json('id');
  state.tripStartedAtMs = Date.now();

  if (waitForUnlock()) {
    rideAndEnd();
  }
}

export default function (data) {
  if (!state) {
    const guest = guestFor(exec.vu.idInTest);
    state = {
      username: guest.username,
      vehicleCode: guest.vehicleCode,
      hubIndex: guest.startHubIndex,
      session: data.sessions[exec.vu.idInTest - 1],
      bookingHeld: false,
      tripId: null,
      tripStartedAtMs: 0,
    };
  }
  try {
    cycle();
  } catch (error) {
    // A login that failed again, or an answer that could not be read: a failed check, not an
    // aborted iteration, so the thresholds see it and the virtual user does not retry at once.
    console.warn(`VU ${exec.vu.idInTest}: ${error.message}`);
    check(null, { 'cycle: completed': () => false }, trip('cycle'));
  }
  think(); // the guest's think time
}
