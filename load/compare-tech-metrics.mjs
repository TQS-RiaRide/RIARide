// Compares a k6 summary JSON (e.g. api-metrics-summary.json) against GET /api/v1/tech-metrics
// (RIA-123). Zero external dependencies; runs under Node 24.
import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';

// Reads both k6's --summary-export layout (flat values) and handleSummary()'s nested .values
// layout so the script works with load/README.md, load.yml, and custom summaries alike.
function extractK6P95Ms(k6Summary) {
  const metric = k6Summary?.metrics?.http_req_duration;
  return metric?.values?.['p(95)'] ?? metric?.['p(95)'];
}

function extractK6ErrorRate(k6Summary) {
  const metric = k6Summary?.metrics?.http_req_failed;
  return metric?.values?.rate ?? metric?.value;
}

export function compareMetrics(
  k6Summary,
  techMetrics,
  { p95MinToleranceMs = 20, p95RelativeTolerance = 0.25, errorRatePctTolerance = 0.1 } = {},
) {
  const k6P95Ms = extractK6P95Ms(k6Summary);
  const k6ErrorRate = extractK6ErrorRate(k6Summary);
  const k6ErrorRatePct = typeof k6ErrorRate === 'number' ? k6ErrorRate * 100 : undefined;

  const apiP95Ms = techMetrics?.apiP95Ms;
  const apiErrorRatePct = techMetrics?.errorRatePct;

  const issues = [];
  if (typeof k6P95Ms !== 'number' || typeof apiP95Ms !== 'number' || apiP95Ms <= 0) {
    issues.push('Missing p95 latency value in k6 summary or tech-metrics payload.');
  } else {
    const p95ToleranceMs = Math.max(p95MinToleranceMs, Math.abs(apiP95Ms) * p95RelativeTolerance);
    if (Math.abs(k6P95Ms - apiP95Ms) > p95ToleranceMs) {
      issues.push(
        `p95 latency drift exceeds ${p95ToleranceMs.toFixed(1)} ms (k6=${k6P95Ms.toFixed(1)} ms, api=${apiP95Ms.toFixed(1)} ms).`,
      );
    }
  }

  if (typeof k6ErrorRatePct !== 'number' || typeof apiErrorRatePct !== 'number') {
    issues.push('Missing error rate value in k6 summary or tech-metrics payload.');
  } else if (Math.abs(k6ErrorRatePct - apiErrorRatePct) > errorRatePctTolerance) {
    issues.push(
      `Error rate drift exceeds ${errorRatePctTolerance}% (k6=${k6ErrorRatePct.toFixed(2)}%, api=${apiErrorRatePct.toFixed(2)}%).`,
    );
  }

  return {
    ok: issues.length === 0,
    issues,
    summary: { k6P95Ms, apiP95Ms, k6ErrorRatePct, apiErrorRatePct },
  };
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const [k6Path, techMetricsPath] = process.argv.slice(2);
  if (!k6Path || !techMetricsPath) {
    console.error(
      'Usage: node load/compare-tech-metrics.mjs <k6-summary.json> <tech-metrics.json>',
    );
    process.exit(2);
  }
  const k6Summary = JSON.parse(readFileSync(k6Path, 'utf8'));
  const techMetrics = JSON.parse(readFileSync(techMetricsPath, 'utf8'));
  const result = compareMetrics(k6Summary, techMetrics);
  console.log(JSON.stringify(result, null, 2));
  process.exit(result.ok ? 0 : 1);
}
