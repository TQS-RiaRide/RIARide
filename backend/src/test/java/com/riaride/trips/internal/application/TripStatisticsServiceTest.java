package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.trips.HubTripTotals;
import com.riaride.trips.internal.persistence.StartedTripTotals;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the trips started in a month, per start hub, for the service KPIs
// (RIA-122).
// The repository gives seconds; the module's answer gives a duration.
@ExtendWith(MockitoExtension.class)
class TripStatisticsServiceTest {

  private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant TO = Instant.parse("2027-01-01T00:00:00Z");
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final UUID CENTRO = UUID.fromString("00000000-0000-0000-0000-00000000a002");

  @Mock private TripRepository trips;

  private static StartedTripTotals totals(UUID hub, long count, long seconds) {
    var total = mock(StartedTripTotals.class);
    when(total.getHubId()).thenReturn(hub);
    when(total.getTrips()).thenReturn(count);
    when(total.getTripSeconds()).thenReturn(seconds);
    return total;
  }

  @Requirement("RIA-122")
  @Test
  void shouldGiveEachHubItsTripsAndTripTime() {
    var praia = totals(PRAIA, 3, 5400);
    var centro = totals(CENTRO, 1, 600);
    when(trips.totalsOfTripsStartedBetween(FROM, TO)).thenReturn(List.of(praia, centro));

    var result = new TripStatisticsService(trips).tripsStartedByStartHub(FROM, TO);

    assertThat(result)
        .containsExactly(
            new HubTripTotals(PRAIA, 3, Duration.ofMinutes(90)),
            new HubTripTotals(CENTRO, 1, Duration.ofMinutes(10)));
  }

  @Requirement("RIA-122")
  @Test
  void shouldGiveNothingWhenNoTripStartedInThePeriod() {
    when(trips.totalsOfTripsStartedBetween(FROM, TO)).thenReturn(List.of());

    assertThat(new TripStatisticsService(trips).tripsStartedByStartHub(FROM, TO)).isEmpty();
  }
}
