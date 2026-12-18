// The workload model of book-and-start.js (QA Manual 5.4) and its scenarios. Pure, with no k6
// import, so Node can test it.

/** Guests, stay passes and bikes in infra/loadtest/seed.sql: one each per virtual user. */
export const GUESTS = 50;

/** The five loadtest hubs, md5('riaride-loadtest:hub:' || n) in infra/loadtest/seed.sql. */
export const HUBS = [
  '0def007f-1466-1da4-14cb-01562e944ddb',
  'b0d42d22-21ce-bf39-02db-7f0504f3e7be',
  '53112070-431b-5fc7-c722-1478c5fef0cd',
  'e7c83d1d-c381-789b-9847-9d10a58de790',
  'e1d07f52-bfc4-b041-6bbc-748e3530ff1b',
];

/** Virtual user n (from 1) is guest loadtest.NNN, rides LT-NNN, and starts at its seeded hub. */
export function guestFor(vuId) {
  if (!Number.isInteger(vuId) || vuId < 1 || vuId > GUESTS) {
    throw new Error(`Virtual user ${vuId} has no guest: the seed has ${GUESTS}, one per virtual user`);
  }
  const number = String(vuId).padStart(3, '0');
  return { username: `loadtest.${number}`, vehicleCode: `LT-${number}`, startHubIndex: (vuId - 1) % HUBS.length };
}

/** Each trip ends at the next hub, so the bike goes round the five. */
export function nextHubIndex(i) {
  return (i + 1) % HUBS.length;
}

/**
 * Whether a started trip's unlock was confirmed. The platform fails it after 30 s without
 * confirmation (BR13); the virtual user stops waiting at 35 s either way.
 */
export function tripOutcome(status, elapsedMs, timeoutMs = 35000) {
  if (status === 'IN_USE') {
    return 'confirmed';
  }
  if (status === 'FAILED' || elapsedMs >= timeoutMs) {
    return 'failed';
  }
  return 'wait';
}

/**
 * What a virtual user does with the trip a broken cycle left, from the platform's view of it: end
 * a trip in use, keep waiting for one starting, forget one failed or ended (a failed start leaves
 * the booking held, so the next start reuses it), and read it again if the read failed.
 */
export function resumeAction(status) {
  switch (status) {
    case 'IN_USE':
      return 'end';
    case 'STARTING':
      return 'wait';
    case 'FAILED':
    case 'ENDED':
      return 'forget';
    default:
      return 'retry';
  }
}

/** Whether a booking leaves the bike held for the guest: booked now, or still held from before. */
export function bookOutcome(status, problemTitle) {
  return status === 201 || (status === 409 && problemTitle === 'Booking already held') ? 'held' : 'refused';
}

// SLO1: p95 < 500 ms on book and on start. SLO2: errors < 1 % (5xx and network errors only). The
// checks (each cycle's book, start, unlock and end) are reported in the summary, not a threshold:
// the SLOs do not set one.
const SLO_THRESHOLDS = {
  'http_req_duration{endpoint:book}': ['p(95)<500'],
  'http_req_duration{endpoint:start}': ['p(95)<500'],
  'http_req_failed{flow:trip}': ['rate<0.01'],
};

// A cycle takes up to about 50 s when an unlock is never confirmed, so a virtual user that is
// ramped down or stopped finishes it.
const GRACE = { gracefulRampDown: '60s', gracefulStop: '60s' };

const SCENARIOS = {
  // Checks the stack and the data before a longer run: nothing may fail.
  smoke: () => ({
    scenarios: { smoke: { executor: 'constant-vus', vus: 1, duration: '1m', gracefulStop: '60s' } },
    thresholds: {
      'http_req_duration{endpoint:book}': ['p(95)<500'],
      'http_req_duration{endpoint:start}': ['p(95)<500'],
      'http_req_failed{flow:trip}': ['rate==0'],
      'checks{flow:trip}': ['rate==1'],
    },
    maxVUs: 1,
  }),
  // SLO1 and SLO2 at 50 virtual users, 10 minutes.
  load: () => ({
    scenarios: {
      load: {
        executor: 'ramping-vus',
        startVUs: 0,
        stages: [
          { duration: '2m', target: 50 },
          { duration: '7m30s', target: 50 },
          { duration: '30s', target: 0 },
        ],
        ...GRACE,
      },
    },
    thresholds: { ...SLO_THRESHOLDS },
    maxVUs: 50,
  }),
  // The high-season morning surge: an ordinary morning (15 guests riding), then the hotels are
  // full and guests leave after breakfast (50), then back to ordinary.
  peak: () => ({
    scenarios: {
      peak: {
        executor: 'ramping-vus',
        startVUs: 15,
        stages: [
          { duration: '1m', target: 15 },
          { duration: '1m', target: 50 },
          { duration: '5m', target: 50 },
          { duration: '1m', target: 15 },
          { duration: '1m', target: 15 },
        ],
        ...GRACE,
      },
    },
    thresholds: { ...SLO_THRESHOLDS },
    maxVUs: 50,
  }),
};

/** The k6 scenarios and thresholds of a run, and how many virtual users it logs in. */
export function scenario(name) {
  const build = SCENARIOS[name];
  if (!build) {
    throw new Error(`Unknown scenario '${name}': use ${Object.keys(SCENARIOS).join(', ')}`);
  }
  return build();
}
