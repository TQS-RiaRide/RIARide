package com.riaride.backoffice.internal.application;

import java.math.BigDecimal;

/**
 * The platform's technical metrics (RIA-123).
 *
 * @param apiP95Ms 95th percentile of the API latency, in milliseconds
 * @param errorRatePct share of requests answered with a server error, as a percentage with one
 *     decimal
 * @param telemetryLagSeconds seconds between a telemetry reading's emission and its arrival, with
 *     one decimal
 */
public record TechMetrics(long apiP95Ms, BigDecimal errorRatePct, BigDecimal telemetryLagSeconds) {}
