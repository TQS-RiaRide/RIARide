package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.trips.internal.domain.ReservationStatus;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.ReservationRepository;
import com.riaride.trips.internal.persistence.TripRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

// Unit test (Surefire): the active trips and bookings as gauges (RIA-143). The counts are read on a
// schedule and the gauges show the latest ones, so a scrape never waits for the database.
class ActivityMetricsTest {

  private final TripRepository trips = mock(TripRepository.class);
  private final ReservationRepository reservations = mock(ReservationRepository.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final ActivityMetrics metrics = new ActivityMetrics(trips, reservations);

  private double activeTrips() {
    return registry.get("riaride.trips.active").gauge().value();
  }

  private double activeReservations() {
    return registry.get("riaride.reservations.active").gauge().value();
  }

  @Test
  @Requirement("RIA-143")
  void shouldReportNoValueBeforeTheFirstRefresh() {
    metrics.bindTo(registry);

    assertThat(activeTrips()).isNaN();
    assertThat(activeReservations()).isNaN();
  }

  @Test
  @Requirement("RIA-143")
  void shouldReportTheCountsReadAtTheLatestRefresh() {
    metrics.bindTo(registry);
    when(trips.countByStatusIn(TripStatus.ACTIVE)).thenReturn(3L, 1L);
    when(reservations.countByStatus(ReservationStatus.ACTIVE)).thenReturn(2L, 0L);

    metrics.refresh();
    var tripsFirst = activeTrips();
    var reservationsFirst = activeReservations();
    metrics.refresh();

    assertThat(tripsFirst).isEqualTo(3.0);
    assertThat(reservationsFirst).isEqualTo(2.0);
    assertThat(activeTrips()).isEqualTo(1.0);
    assertThat(activeReservations()).isZero();
  }

  @Test
  @Requirement("RIA-143")
  void shouldCountTripsThatAreStartingOrInUse() {
    metrics.refresh();

    verify(trips).countByStatusIn(TripStatus.ACTIVE);
  }

  @Test
  @Requirement("RIA-143")
  void shouldCountReservationsThatHoldABike() {
    metrics.refresh();

    verify(reservations).countByStatus(ReservationStatus.ACTIVE);
  }

  // A count that fails (the database is down) shows no value, not the last one, which would claim
  // trips that may have ended; the other count is still read.
  @Test
  @Requirement("RIA-143")
  void shouldReportNoValueWhenACountFails() {
    metrics.bindTo(registry);
    when(trips.countByStatusIn(TripStatus.ACTIVE))
        .thenReturn(3L)
        .thenThrow(new DataAccessResourceFailureException("database down"));
    when(reservations.countByStatus(ReservationStatus.ACTIVE)).thenReturn(2L, 4L);
    metrics.refresh();

    metrics.refresh();

    assertThat(activeTrips()).isNaN();
    assertThat(activeReservations()).isEqualTo(4.0);
  }

  @Test
  @Requirement("RIA-143")
  void shouldReportNoValueWhenTheReservationCountFails() {
    metrics.bindTo(registry);
    when(trips.countByStatusIn(TripStatus.ACTIVE)).thenReturn(3L);
    when(reservations.countByStatus(ReservationStatus.ACTIVE))
        .thenThrow(new DataAccessResourceFailureException("database down"));

    metrics.refresh();

    assertThat(activeTrips()).isEqualTo(3.0);
    assertThat(activeReservations()).isNaN();
  }

  @Test
  @Requirement("RIA-143")
  void shouldNotQueryTheDatabaseWhenTheGaugeIsRead() {
    metrics.bindTo(registry);

    activeTrips();
    activeReservations();

    verifyNoInteractions(trips, reservations);
  }
}
