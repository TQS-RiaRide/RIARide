package com.riaride.backoffice.internal.application;

import com.riaride.telemetry.VehicleTelemetryReceived;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Observes the platform for the technical metrics (RIA-123): the latency and outcome of each API
 * request, and the lag of each telemetry reading. The latency percentile covers Micrometer's recent
 * window, so it follows the platform's current state; the error rate covers the time since startup.
 * The telemetry lag is the latest reading's, until more than {@link #QUIET_LIMIT} passes with no
 * reading: then the feed has stopped, and the lag is the age of the latest reading (RIA-1136).
 */
@Component
public class ServiceMetrics {

  private static final double LATENCY_PERCENTILE = 0.95;
  private static final int FIRST_SERVER_ERROR = 500;
  private static final int PERCENT = 100;

  /** How long with no reading counts as a stopped feed; the simulator reports every 5 s. */
  static final Duration QUIET_LIMIT = Duration.ofSeconds(30);

  private final Timer latency;
  private final Counter requests;
  private final Counter serverErrors;
  private final Clock clock;
  private final AtomicReference<LatestReading> latestReading = new AtomicReference<>();

  ServiceMetrics(MeterRegistry registry, Clock clock) {
    this.clock = clock;
    this.latency =
        Timer.builder("riaride.api.latency")
            .publishPercentiles(LATENCY_PERCENTILE)
            .register(registry);
    this.requests = Counter.builder("riaride.api.requests").register(registry);
    this.serverErrors = Counter.builder("riaride.api.server.errors").register(registry);
  }

  /** Records one answered API request. */
  public void recordRequest(Duration duration, int status) {
    latency.record(duration);
    requests.increment();
    if (status >= FIRST_SERVER_ERROR) {
      serverErrors.increment();
    }
  }

  /** Keeps the latest telemetry reading's emission time and when it was received. */
  @EventListener
  void on(VehicleTelemetryReceived reading) {
    latestReading.set(new LatestReading(reading.emittedAt(), clock.instant()));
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
    var latest = latestReading.get();
    var lag = Duration.ZERO;
    if (latest != null) {
      var now = clock.instant();
      var quiet = Duration.between(latest.receivedAt(), now).compareTo(QUIET_LIMIT) > 0;
      lag = Duration.between(latest.emittedAt(), quiet ? now : latest.receivedAt());
    }
    return BigDecimal.valueOf((lag.isNegative() ? Duration.ZERO : lag).toMillis())
        .divide(BigDecimal.valueOf(1000), 1, RoundingMode.HALF_UP);
  }

  private record LatestReading(Instant emittedAt, Instant receivedAt) {}
}
