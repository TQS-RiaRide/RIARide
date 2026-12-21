import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { describe, it } from 'node:test';
import { compareMetrics } from '../compare-tech-metrics.mjs';

const REAL_API_METRICS_SUMMARY = JSON.parse(
  readFileSync(new URL('./fixtures/api-metrics-summary.json', import.meta.url), 'utf8'),
);

describe('compareMetrics (RIA-123)', () => {
  it('passes for real k6 --summary-export fixture within 20 ms or 25% tolerance', () => {
    const api = { apiP95Ms: 12, errorRatePct: 0.0, serverErrors: 0, telemetryLagSeconds: 1.2 };

    const result = compareMetrics(REAL_API_METRICS_SUMMARY, api);

    assert.equal(result.ok, true);
    assert.deepEqual(result.issues, []);
    assert.equal(
      result.summary.k6P95Ms,
      REAL_API_METRICS_SUMMARY.metrics.http_req_duration['p(95)'],
    );
    assert.equal(result.summary.k6ErrorRatePct, 0);
  });

  it('treats an API p95 of 0 as missing', () => {
    const api = { apiP95Ms: 0, errorRatePct: 0.0, serverErrors: 0, telemetryLagSeconds: 0 };

    const result = compareMetrics(REAL_API_METRICS_SUMMARY, api);

    assert.equal(result.ok, false);
    assert.equal(result.issues.length, 1);
    assert.match(result.issues[0], /Missing p95/);
  });

  it('passes for handleSummary nested values layout within tolerance', () => {
    const k6 = {
      metrics: {
        http_req_duration: { values: { 'p(95)': 120.0 } },
        http_req_failed: { values: { rate: 0.001 } },
      },
    };
    // 25% of 100 ms = 25 ms (> 20 ms floor), so drift of 20 ms passes.
    const api = { apiP95Ms: 100, errorRatePct: 0.05, serverErrors: 0, telemetryLagSeconds: 1.2 };

    const result = compareMetrics(k6, api);

    assert.equal(result.ok, true);
    assert.deepEqual(result.issues, []);
  });

  it('fails when p95 latency or error rate diverge beyond documented tolerance', () => {
    const k6 = {
      metrics: {
        http_req_duration: { 'p(95)': 40.0 },
        http_req_failed: { value: 0.005 },
      },
    };
    // 25% of 20 ms = 5 ms (< 20 ms floor), so tolerance is 20 ms; drift of 20 ms passes at edge,
    // use 65 ms vs 40 ms (drift 25 ms > 20 ms) and 0.5% vs 0.0% (> 0.1 pp).
    const api = { apiP95Ms: 20, errorRatePct: 0.0, serverErrors: 0, telemetryLagSeconds: 1.2 };
    k6.metrics.http_req_duration['p(95)'] = 41.0;

    const result = compareMetrics(k6, api);

    assert.equal(result.ok, false);
    assert.equal(result.issues.length, 2);
  });

  it('reports missing fields when k6 summary lacks expected metrics', () => {
    const result = compareMetrics(
      { metrics: {} },
      { apiP95Ms: 50, errorRatePct: 0.0 },
    );

    assert.equal(result.ok, false);
    assert.equal(result.issues.length, 2);
  });
});
