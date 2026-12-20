// Unit tests of the workload model and scenarios of book-and-start.js (QA Manual 5.4), run with
// `npm test` (node:test).
import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import {
  GUESTS,
  HUBS,
  bookOutcome,
  guestFor,
  nextHubIndex,
  resumeAction,
  scenario,
  tripOutcome,
} from '../lib/workload.js';

const LOAD_THRESHOLDS = {
  'http_req_duration{endpoint:book}': ['p(95)<500'],
  'http_req_duration{endpoint:start}': ['p(95)<500'],
  'http_req_failed{flow:trip}': ['rate<0.01'],
};

const minutes = (duration) => {
  const match = /^(?:(\d+)m)?(?:(\d+)s)?$/.exec(duration);
  return Number(match[1] ?? 0) + Number(match[2] ?? 0) / 60;
};

describe('the seed', () => {
  it('has one guest per virtual user', () => {
    assert.equal(GUESTS, 50);
  });

  it('has the five hubs of infra/loadtest/seed.sql', () => {
    const expected = [1, 2, 3, 4, 5].map((n) => {
      const hex = createHash('md5').update(`riaride-loadtest:hub:${n}`).digest('hex');
      return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
    });

    assert.deepEqual(HUBS, expected);
  });
});

describe('guestFor', () => {
  it('gives the first virtual user the first guest, bike and hub', () => {
    assert.deepEqual(guestFor(1), { username: 'loadtest.001', vehicleCode: 'LT-001', startHubIndex: 0 });
  });

  it('gives the last virtual user the last bike, on the fifth hub', () => {
    assert.equal(guestFor(50).vehicleCode, 'LT-050');
    assert.equal(guestFor(50).startHubIndex, 4);
  });

  it('refuses more virtual users than seeded guests', () => {
    assert.throws(() => guestFor(0), /50/);
    assert.throws(() => guestFor(51), /50/);
  });
});

describe('nextHubIndex', () => {
  it('rides on to the next hub', () => {
    assert.equal(nextHubIndex(0), 1);
  });

  it('comes back to the first hub after the last', () => {
    assert.equal(nextHubIndex(4), 0);
  });
});

describe('tripOutcome', () => {
  it('is confirmed once the bike is in use', () => {
    assert.equal(tripOutcome('IN_USE', 0), 'confirmed');
  });

  it('is failed when the unlock was not confirmed (BR13)', () => {
    assert.equal(tripOutcome('FAILED', 0), 'failed');
  });

  it('waits while the trip is starting', () => {
    assert.equal(tripOutcome('STARTING', 34999), 'wait');
  });

  it('gives up after 35 s', () => {
    assert.equal(tripOutcome('STARTING', 35000), 'failed');
  });
});

// A cycle that broke (a lost answer, a client timeout, a failed end) leaves a trip the virtual
// user resumes from the platform's view of it, instead of failing every later cycle.
describe('resumeAction', () => {
  it('ends a trip still in use', () => {
    assert.equal(resumeAction('IN_USE'), 'end');
  });

  it('keeps waiting for a trip still starting', () => {
    assert.equal(resumeAction('STARTING'), 'wait');
  });

  it('forgets a trip that failed, so the next start reuses the held booking', () => {
    assert.equal(resumeAction('FAILED'), 'forget');
  });

  it('forgets a trip already ended', () => {
    assert.equal(resumeAction('ENDED'), 'forget');
  });

  it('asks again when the trip could not be read', () => {
    assert.equal(resumeAction(undefined), 'retry');
  });
});

describe('bookOutcome', () => {
  it('holds the bike once booked', () => {
    assert.equal(bookOutcome(201, undefined), 'held');
  });

  it('holds the bike when the guest already holds it, after a start that failed', () => {
    assert.equal(bookOutcome(409, 'Booking already held'), 'held');
  });

  it('is refused otherwise', () => {
    assert.equal(bookOutcome(409, 'Bike not available'), 'refused');
    assert.equal(bookOutcome(500, undefined), 'refused');
  });
});

describe('scenario', () => {
  it('smoke runs one virtual user for a minute without any failure', () => {
    const { scenarios, thresholds, maxVUs } = scenario('smoke');

    const all = Object.values(scenarios);
    assert.equal(all.length, 1);
    assert.equal(all[0].executor, 'constant-vus');
    assert.equal(all[0].vus, 1);
    assert.equal(all[0].duration, '1m');
    assert.deepEqual(thresholds['http_req_failed{flow:trip}'], ['rate==0']);
    assert.deepEqual(thresholds['checks{flow:trip}'], ['rate==1']);
    assert.equal(maxVUs, 1);
  });

  // Only SLO1 and SLO2: the checks are reported in the summary, not a threshold.
  it('load ramps to 50 virtual users for 10 minutes with the SLO1 and SLO2 thresholds only', () => {
    const { scenarios, thresholds, maxVUs } = scenario('load');

    const [load] = Object.values(scenarios);
    assert.equal(load.executor, 'ramping-vus');
    assert.equal(load.stages.reduce((sum, stage) => sum + minutes(stage.duration), 0), 10);
    assert.equal(Math.max(...load.stages.map((stage) => stage.target)), 50);
    assert.deepEqual(thresholds, LOAD_THRESHOLDS);
    assert.equal(maxVUs, 50);
  });

  it('peak is the high-season morning surge, with the load thresholds', () => {
    const { scenarios, thresholds, maxVUs } = scenario('peak');

    const [peak] = Object.values(scenarios);
    assert.equal(peak.executor, 'ramping-vus');
    assert.equal(peak.startVUs, 15);
    assert.deepEqual(peak.stages, [
      { duration: '1m', target: 15 },
      { duration: '1m', target: 50 },
      { duration: '5m', target: 50 },
      { duration: '1m', target: 15 },
      { duration: '1m', target: 15 },
    ]);
    assert.deepEqual(thresholds, LOAD_THRESHOLDS);
    assert.equal(maxVUs, 50);
  });

  // T10 (QA Manual 5.4): past the SLO load, to see where it bends and that it recovers.
  it('stress steps up to 50 virtual users that barely think, then comes back down', () => {
    const { scenarios, thresholds, maxVUs, thinkSeconds } = scenario('stress');

    const [stress] = Object.values(scenarios);
    assert.equal(stress.executor, 'ramping-vus');
    assert.equal(Math.max(...stress.stages.map((stage) => stage.target)), 50);
    assert.equal(stress.stages.at(-1).target, 10);
    assert.deepEqual(thinkSeconds, [0.2, 0.5]);
    assert.deepEqual(thresholds, {
      'http_req_duration{endpoint:book}': ['p(95)<1500'],
      'http_req_duration{endpoint:start}': ['p(95)<1500'],
      'http_req_failed{flow:trip}': ['rate<0.05'],
    });
    assert.equal(maxVUs, 50);
  });

  it('soak holds 25 virtual users for an hour with the SLO1 and SLO2 thresholds', () => {
    const { scenarios, thresholds, maxVUs, thinkSeconds } = scenario('soak');

    const [soak] = Object.values(scenarios);
    assert.equal(soak.executor, 'ramping-vus');
    assert.equal(soak.stages.reduce((sum, stage) => sum + minutes(stage.duration), 0), 60);
    assert.equal(Math.max(...soak.stages.map((stage) => stage.target)), 25);
    assert.deepEqual(thinkSeconds, [2, 5]);
    assert.deepEqual(thresholds, LOAD_THRESHOLDS);
    assert.equal(maxVUs, 25);
  });

  it('refuses an unknown scenario', () => {
    assert.throws(() => scenario('endurance'), /Unknown scenario/);
  });
});
