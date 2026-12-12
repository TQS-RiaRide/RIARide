package com.riaride.backoffice.internal.application;

import com.riaride.telemetry.VehicleTelemetryReceived;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Observes the platform for the technical metrics (RIA-123): the latency and outcome of each API
 * request, and the lag of each telemetry reading. The three are Micrometer meters, exposed in
 * Prometheus format. The latency percentile covers Micrometer's recent window, so it follows the
 * platform's current state; the error rate covers the time since startup.
 */
@Component
public class ServiceMetrics {

  private static final double LATENCY_PERCENTILE = 0.95;
  private static final int FIRST_SERVER_ERROR = 500;
  private static final int PERCENT = 100;

  private final Timer latency;
  private final Counter requests;
  private final Counter serverErrors;
  private final Clock clock;
  private final AtomicReference<Duration> telemetryLag = new AtomicReference<>(Duration.ZERO);

  ServiceMetrics(MeterRegistry registry, Clock clock) {
    this.clock = clock;
    this.latency =
        Timer.builder("riaride.api.latency")
            .publishPercentiles(LATENCY_PERCENTILE)
            .register(registry);
    this.requests = Counter.builder("riaride.api.requests").register(registry);
    this.serverErrors = Counter.builder("riaride.api.server.errors").register(registry);
    Gauge.builder(
            "riaride.telemetry.lag", this, metrics -> metrics.currentLag().toMillis() / 1000.0)
        .baseUnit("seconds")
        .description(
            "Seconds between the emission and the reception of the latest telemetry reading")
        .register(registry);
  }

  /** Records one answered API request. */
  public void recordRequest(Duration duration, int status) {
    latency.record(duration);
    requests.increment();
    if (status >= FIRST_SERVER_ERROR) {
      serverErrors.increment();
    }
  }

  /** Keeps the lag of the latest telemetry reading, never negative. */
  @EventListener
  void on(VehicleTelemetryReceived reading) {
    var lag = Duration.between(reading.emittedAt(), clock.instant());
    telemetryLag.set(lag.isNegative() ? Duration.ZERO : lag);
  }

  /** The metrics as observed now. */
  public TechMetrics snapshot() {
    return new TechMetrics(p95Millis(), errorRatePct(), (long) serverErrors.count(), lagSeconds());
  }

  private long p95Millis() {
    for (var point : latency.takeSnapshot().percentileValues()) {
      if (point.percentile() == LATENCY_PERCENTILE) {
        return Math.round(point.value(TimeUnit.MILLISECONDS));
      }
    }
    return 0;
  }

  private BigDecimal errorRatePct() {
    if (requests.count() == 0) {
      return BigDecimal.ZERO.setScale(1);
    }
    return BigDecimal.valueOf(serverErrors.count() * PERCENT / requests.count())
        .setScale(1, RoundingMode.HALF_UP);
  }

  private BigDecimal lagSeconds() {
    return BigDecimal.valueOf(currentLag().toMillis())
        .divide(BigDecimal.valueOf(1000), 1, RoundingMode.HALF_UP);
  }

  // The one calculation of the lag, read by both the gauge and the snapshot, so Grafana and the
  // metrics page cannot disagree.
  private Duration currentLag() {
    return telemetryLag.get();
  }
}
