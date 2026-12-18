package com.riaride.backoffice.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestClock;
import com.riaride.telemetry.VehicleTelemetryReceived;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the technical metrics of the platform (RIA-123): API latency (p95), error
// rate and telemetry lag, from what the platform itself observed.
class ServiceMetricsTest {

  private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final ServiceMetrics metrics =
      new ServiceMetrics(registry, Clock.fixed(NOW, ZoneOffset.UTC));

  private static VehicleTelemetryReceived reading(Instant emittedAt) {
    return new VehicleTelemetryReceived(
        "EB-601",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b",
        emittedAt,
        64,
        null,
        "UNLOCKED",
        40.6405,
        -8.7538);
  }

  @Test
  @Requirement("RIA-123")
  void shouldReportZerosBeforeAnythingWasObserved() {
    var snapshot = metrics.snapshot();

    assertThat(snapshot.apiP95Ms()).isZero();
    assertThat(snapshot.serverErrors()).isZero();
    assertThat(snapshot.errorRatePct()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(snapshot.telemetryLagSeconds()).isEqualByComparingTo(BigDecimal.ZERO);
  }

  @Test
  @Requirement("RIA-123")
  void shouldReportTheNinetyFifthPercentileOfTheApiLatency() {
    for (var millis = 1; millis <= 100; millis++) {
      metrics.recordRequest(Duration.ofMillis(millis), 200);
    }

    assertThat(metrics.snapshot().apiP95Ms()).isBetween(90L, 100L);
  }

  @Test
  @Requirement("RIA-123")
  void shouldReportTheShareOfServerErrorsAsAPercentageWithOneDecimal() {
    for (var request = 0; request < 7; request++) {
      metrics.recordRequest(Duration.ofMillis(10), 200);
    }
    metrics.recordRequest(Duration.ofMillis(10), 404);
    metrics.recordRequest(Duration.ofMillis(10), 500);
    metrics.recordRequest(Duration.ofMillis(10), 503);

    assertThat(metrics.snapshot().errorRatePct()).isEqualByComparingTo("20.0");
    assertThat(metrics.snapshot().serverErrors()).isEqualTo(2);
  }

  @Test
  @Requirement("RIA-123")
  void shouldNotCountClientErrorsAsErrors() {
    metrics.recordRequest(Duration.ofMillis(10), 401);
    metrics.recordRequest(Duration.ofMillis(10), 422);

    assertThat(metrics.snapshot().errorRatePct()).isEqualByComparingTo(BigDecimal.ZERO);
  }

  @Test
  @Requirement("RIA-123")
  void shouldReportTheLagOfTheLatestTelemetryReading() {
    metrics.on(reading(NOW.minusMillis(3500)));
    metrics.on(reading(NOW.minusMillis(1400)));

    assertThat(metrics.snapshot().telemetryLagSeconds()).isEqualByComparingTo("1.4");
  }

  @Test
  @Requirement("RIA-123")
  void shouldReportZeroLagForAReadingStampedInTheFuture() {
    metrics.on(reading(NOW.plusSeconds(5)));

    assertThat(metrics.snapshot().telemetryLagSeconds()).isEqualByComparingTo(BigDecimal.ZERO);
  }

  // RIA-1136: the simulator reports every 5 s. After more than 30 s with no reading the feed has
  // stopped, and the lag is the age of the latest reading, growing until readings come back. The
  // Prometheus gauge grows with it, so Grafana and the metrics page agree.
  @Test
  @Requirement("RIA-123")
  void shouldLetTheLagGrowOnceNoReadingArrivedForMoreThan30Seconds() {
    var clock = new TestClock();
    var observedRegistry = new SimpleMeterRegistry();
    var observed = new ServiceMetrics(observedRegistry, clock);
    observed.on(reading(clock.instant().minusMillis(1400)));

    clock.advance(Duration.ofSeconds(30));
    var stillQuiet = observed.snapshot().telemetryLagSeconds();
    clock.advance(Duration.ofSeconds(1));
    var stopped = observed.snapshot().telemetryLagSeconds();
    clock.advance(Duration.ofMinutes(2));
    var later = observed.snapshot().telemetryLagSeconds();

    assertThat(stillQuiet).isEqualByComparingTo("1.4");
    assertThat(stopped).isEqualByComparingTo("32.4");
    assertThat(later).isEqualByComparingTo("152.4");
    assertThat(observedRegistry.get("riaride.telemetry.lag").gauge().value()).isEqualTo(152.4);
  }

  // RIA-1159: a reading stamped ahead of the server clock, within the minute the fleet accepts,
  // counts as received now, so once the feed stops the lag grows from its reception, not from its
  // future emission time.
  @Test
  @Requirement("RIA-123")
  void shouldLetTheLagGrowAfterAReadingStampedInTheFutureOnceTelemetryStops() {
    var clock = new TestClock();
    var observedRegistry = new SimpleMeterRegistry();
    var observed = new ServiceMetrics(observedRegistry, clock);
    observed.on(reading(clock.instant().plusSeconds(50)));

    var received = observed.snapshot().telemetryLagSeconds();
    clock.advance(Duration.ofSeconds(31));
    var stopped = observed.snapshot().telemetryLagSeconds();
    clock.advance(Duration.ofMinutes(2));
    var later = observed.snapshot().telemetryLagSeconds();

    assertThat(received).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(stopped).isEqualByComparingTo("31.0");
    assertThat(later).isEqualByComparingTo("151.0");
    assertThat(observedRegistry.get("riaride.telemetry.lag").gauge().value()).isEqualTo(151.0);
  }

  // RIA-1159: a reading from more than a minute ahead is dropped by the fleet, so it is not a
  // reading for the lag either. With the simulator's clock that far ahead, no vehicle state changes
  // and the lag grows from the last reading the fleet could use, as if the feed had stopped.
  @Test
  @Requirement("RIA-123")
  void shouldLeaveOutOfTheLagAReadingStampedMoreThanAMinuteAhead() {
    var clock = new TestClock();
    var observedRegistry = new SimpleMeterRegistry();
    var observed = new ServiceMetrics(observedRegistry, clock);
    observed.on(reading(clock.instant().minusMillis(1400)));

    clock.advance(Duration.ofSeconds(20));
    observed.on(reading(clock.instant().plus(Duration.ofMinutes(3))));
    clock.advance(Duration.ofSeconds(11));

    assertThat(observed.snapshot().telemetryLagSeconds()).isEqualByComparingTo("32.4");
    assertThat(observedRegistry.get("riaride.telemetry.lag").gauge().value()).isEqualTo(32.4);
  }

  @Test
  @Requirement("RIA-123")
  void shouldKeepInTheLagAReadingStampedExactlyAMinuteAhead() {
    var clock = new TestClock();
    var observed = new ServiceMetrics(new SimpleMeterRegistry(), clock);
    observed.on(reading(clock.instant().minusMillis(1400)));

    clock.advance(Duration.ofSeconds(20));
    observed.on(reading(clock.instant().plus(Duration.ofMinutes(1))));
    clock.advance(Duration.ofSeconds(11));

    assertThat(observed.snapshot().telemetryLagSeconds()).isEqualByComparingTo(BigDecimal.ZERO);
  }

  @Test
  @Requirement("RIA-123")
  void shouldPublishTheTelemetryLagAsAGaugeInSeconds() {
    metrics.on(reading(NOW.minusMillis(2250)));

    var gauge = registry.get("riaride.telemetry.lag").gauge();
    assertThat(gauge.value()).isEqualTo(2.25);
    assertThat(gauge.getId().getBaseUnit()).isEqualTo("seconds");
    assertThat(metrics.snapshot().telemetryLagSeconds()).isEqualByComparingTo("2.3");
  }

  @Test
  @Requirement("RIA-123")
  void shouldGoBackToTheLatestReadingsLagOnceReadingsArriveAgain() {
    var clock = new TestClock();
    var observed = new ServiceMetrics(new SimpleMeterRegistry(), clock);
    observed.on(reading(clock.instant()));
    clock.advance(Duration.ofMinutes(5));

    observed.on(reading(clock.instant().minusMillis(800)));

    assertThat(observed.snapshot().telemetryLagSeconds()).isEqualByComparingTo("0.8");
  }

  @Test
  @Requirement("RIA-123")
  void shouldPublishAZeroLagGaugeBeforeAnyReading() {
    assertThat(registry.get("riaride.telemetry.lag").gauge().value()).isZero();
  }

  @Test
  @Requirement("RIA-123")
  void shouldPublishZeroLagForAReadingStampedInTheFuture() {
    metrics.on(reading(NOW.plusSeconds(5)));

    assertThat(registry.get("riaride.telemetry.lag").gauge().value()).isZero();
  }

  // RIA-143: SLO3 is the p95 of the telemetry lag, so every reading's lag goes into a histogram,
  // which Prometheus turns into a percentile; the gauge alone only knows the latest reading.
  @Test
  @Requirement("RIA-123")
  void shouldRecordTheLagOfEveryReadingInAHistogram() {
    metrics.on(reading(NOW.minusSeconds(2)));
    metrics.on(reading(NOW.minusSeconds(7)));

    var timer = registry.get("riaride.telemetry.reading.lag").timer();
    assertThat(timer.count()).isEqualTo(2);
    assertThat(timer.totalTime(TimeUnit.SECONDS)).isEqualTo(9.0);
  }

  @Test
  @Requirement("RIA-123")
  void shouldRecordAReadingStampedInTheFutureAsZeroLagInTheHistogram() {
    metrics.on(reading(NOW.plusSeconds(3)));

    var timer = registry.get("riaride.telemetry.reading.lag").timer();
    assertThat(timer.count()).isEqualTo(1);
    assertThat(timer.totalTime(TimeUnit.SECONDS)).isZero();
  }

  @Test
  @Requirement("RIA-123")
  void shouldPublishAHistogramBucketAtTheFiveSecondTarget() {
    metrics.on(reading(NOW.minusSeconds(2)));

    var buckets =
        registry.get("riaride.telemetry.reading.lag").timer().takeSnapshot().histogramCounts();

    assertThat(buckets).extracting(bucket -> bucket.bucket(TimeUnit.SECONDS)).contains(5.0);
  }
}
