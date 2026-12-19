import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { compareMetrics } from '../compare-tech-metrics.mjs';

describe('compareMetrics (RIA-123)', () => {
  it('passes when k6 summary and tech metrics agree within tolerance', () => {
    const k6 = {
      metrics: {
        http_req_duration: { values: { 'p(95)': 42.5 } },
        http_req_failed: { values: { rate: 0.0 } },
      },
    };
    const api = { apiP95Ms: 55, errorRatePct: 0.0, serverErrors: 0, telemetryLagSeconds: 1.2 };

    const result = compareMetrics(k6, api);

    assert.equal(result.ok, true);
    assert.deepEqual(result.issues, []);
  });

  it('fails when p95 latency or error rate diverge beyond tolerance', () => {
    const k6 = {
      metrics: {
        http_req_duration: { values: { 'p(95)': 10.0 } },
        http_req_failed: { values: { rate: 0.0 } },
      },
    };
    const api = { apiP95Ms: 300, errorRatePct: 5.0, serverErrors: 5, telemetryLagSeconds: 1.2 };

    const result = compareMetrics(k6, api);

    assert.equal(result.ok, false);
    assert.equal(result.issues.length, 2);
  });
});
