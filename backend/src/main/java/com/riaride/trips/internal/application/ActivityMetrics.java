package com.riaride.trips.internal.application;

import com.riaride.trips.internal.domain.ReservationStatus;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.ReservationRepository;
import com.riaride.trips.internal.persistence.TripRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// The active trips and bookings as the gauges riaride_trips_active and riaride_reservations_active
// (RIA-143): trips starting or in use, and reservations holding a bike. A trip that is starting
// still holds its reservation, so it counts in both.
//
// The counts are read on a schedule and the gauges show the latest ones, never read during a
// scrape: with the database stopped, a count waits for Hikari's connection timeout (30 s), longer
// than Prometheus waits for a scrape, and every metric would go missing (as in HealthMetrics). A
// count that fails shows no value (NaN) until the next one succeeds, rather than a stale number.
@Component
class ActivityMetrics implements MeterBinder {

  private static final Logger log = LoggerFactory.getLogger(ActivityMetrics.class);

  private final TripRepository trips;
  private final ReservationRepository reservations;
  private volatile double activeTrips = Double.NaN;
  private volatile double activeReservations = Double.NaN;

  ActivityMetrics(TripRepository trips, ReservationRepository reservations) {
    this.trips = trips;
    this.reservations = reservations;
  }

  @Override
  public void bindTo(MeterRegistry registry) {
    Gauge.builder("riaride.trips.active", this, metrics -> metrics.activeTrips)
        .description("Trips starting or in use, as last counted")
        .strongReference(true)
        .register(registry);
    Gauge.builder("riaride.reservations.active", this, metrics -> metrics.activeReservations)
        .description("Reservations holding a bike, as last counted")
        .strongReference(true)
        .register(registry);
  }

  // Every riaride.observability.activity-refresh-interval, after waiting one interval first.
  @Scheduled(
      initialDelayString = "${riaride.observability.activity-refresh-interval}",
      fixedDelayString = "${riaride.observability.activity-refresh-interval}")
  void refresh() {
    activeTrips = count("trips", () -> trips.countByStatusIn(TripStatus.ACTIVE));
    activeReservations =
        count("reservations", () -> reservations.countByStatus(ReservationStatus.ACTIVE));
  }

  private static double count(String what, LongSupplier query) {
    try {
      return query.getAsLong();
    } catch (RuntimeException failure) {
      log.warn("Active {} could not be counted: {}", what, failure.getClass().getSimpleName());
      return Double.NaN;
    }
  }
}
