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
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Observes the platform for the technical metrics (RIA-123): the latency and outcome of each API
 * request, and the lag of each telemetry reading. The three are Micrometer meters, exposed in
 * Prometheus format. The latency percentile covers Micrometer's recent window, so it follows the
 * platform's current state; the error rate covers the time since startup. The telemetry lag is the
 * latest reading's, until more than {@link #QUIET_LIMIT} passes with no reading: then the feed has
 * stopped, and the lag is the age of the latest reading (RIA-1136). A reading stamped after its
 * reception counts as emitted when it was received, so a clock ahead never hides a stopped feed; a
 * reading stamped more than {@link VehicleTelemetryReceived#MAX_CLOCK_AHEAD} ahead is left out, as
 * the fleet ignores it too, so a simulator whose clock is that far ahead shows as a stopped feed
 * (RIA-1159). Every reading's lag also goes into a histogram, with a bucket at the 5 s target, from
 * which Prometheus takes the p95 of the SLO3 alert (RIA-143), and whose count of readings shows a
 * stopped feed, also after a restart.
 */
@Component
public class ServiceMetrics {

  private static final double LATENCY_PERCENTILE = 0.95;
  private static final int FIRST_SERVER_ERROR = 500;
  private static final int PERCENT = 100;

  /** How long with no reading counts as a stopped feed; the simulator reports every 5 s. */
  static final Duration QUIET_LIMIT = Duration.ofSeconds(30);

  /** The SLO3 target: the p95 of the telemetry lag stays below it. */
  private static final Duration LAG_TARGET = Duration.ofSeconds(5);

  private final Timer latency;
  private final Counter requests;
  private final Counter serverErrors;
  private final Timer readingLag;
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
    Gauge.builder(
            "riaride.telemetry.lag", this, metrics -> metrics.currentLag().toMillis() / 1000.0)
        .baseUnit("seconds")
        .description(
            "Seconds between the emission and the reception of the latest telemetry reading, or"
                + " its age once telemetry has stopped")
        .register(registry);
    this.readingLag =
        Timer.builder("riaride.telemetry.reading.lag")
            .description("Time between the emission and the reception of each telemetry reading")
            .publishPercentileHistogram()
            .serviceLevelObjectives(LAG_TARGET)
            .minimumExpectedValue(Duration.ofMillis(10))
            .maximumExpectedValue(Duration.ofMinutes(2))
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

  /**
   * Keeps the latest telemetry reading's emission time and when it was received, and records its
   * lag, unless the reading is stamped too far ahead to be used.
   */
  @EventListener
  void on(VehicleTelemetryReceived reading) {
    var receivedAt = clock.instant();
    if (reading.isStampedTooFarAhead(receivedAt)) {
      return;
    }
    var emittedAt = reading.emittedAt().isAfter(receivedAt) ? receivedAt : reading.emittedAt();
    latestReading.set(new LatestReading(emittedAt, receivedAt));
    readingLag.record(Duration.between(emittedAt, receivedAt));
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
    var latest = latestReading.get();
    if (latest == null) {
      return Duration.ZERO;
    }
    var now = clock.instant();
    var quiet = Duration.between(latest.receivedAt(), now).compareTo(QUIET_LIMIT) > 0;
    var lag = Duration.between(latest.emittedAt(), quiet ? now : latest.receivedAt());
    return lag.isNegative() ? Duration.ZERO : lag;
  }

  private record LatestReading(Instant emittedAt, Instant receivedAt) {}
}
