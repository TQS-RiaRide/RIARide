// Loads the public pass price list at the SLO1 load (50 virtual users) so the
// backend's technical metrics can be compared with k6's own numbers (RIA-123).
// It is not the book-and-start load test: see load/README.md.
import http from 'k6/http';
import { check, sleep } from 'k6';
import { textSummary } from 'https://jslib.k6.io/k6-summary/0.1.0/index.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

// Same rule as SLO2: 4xx answers are not failures, only 5xx and network errors.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 499 }));

export const options = {
  scenarios: {
    prices: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '30s', target: 50 },
        { duration: '3m', target: 50 },
        { duration: '15s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_duration: ['p(95)<500'],
    http_req_failed: ['rate<0.01'],
  },
};

export default function () {
  const response = http.get(`${BASE_URL}/api/v1/pass-prices`);
  check(response, { 'status is 200': (r) => r.status === 200 });
  sleep(0.2);
}

export function handleSummary(data) {
  return {
    stdout: textSummary(data, { indent: ' ', enableColors: false }),
    '/load/results/api-metrics-summary.json': JSON.stringify(data, null, 2),
  };
}
