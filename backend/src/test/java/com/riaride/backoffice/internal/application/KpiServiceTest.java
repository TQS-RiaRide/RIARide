package com.riaride.backoffice.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.backoffice.internal.domain.KpiCalculator;
import com.riaride.fleet.HotelBike;
import com.riaride.fleet.HotelFleet;
import com.riaride.fleet.HotelHub;
import com.riaride.maintenance.RepairHistory;
import com.riaride.maintenance.RepairedTicket;
import com.riaride.trips.HubTripTotals;
import com.riaride.trips.TripStatistics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// Unit test (Surefire): the service KPIs per hotel for a month (RIA-122). Trips count for the hotel
// of the hub they started at; bikes, and their tickets, for the hotel of the hub they are docked
// at. A manager sees their own hotel; an admin, every hotel. The current month is computed up to
// now
// (RIA-1151); a month that has not started is refused.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Requirement("RIA-122")
class KpiServiceTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), LISBON);
  private static final Instant FROM = Instant.parse("2026-11-01T00:00:00Z");
  private static final Instant TO = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant REGISTERED = Instant.parse("2026-10-15T00:00:00Z");
  private static final Instant NOV_3 = Instant.parse("2026-11-03T09:00:00Z");

  private static final UUID CENTRO = UUID.randomUUID();
  private static final UUID SALINAS = UUID.randomUUID();
  private static final UUID CENTRO_HUB = UUID.randomUUID();
  private static final UUID SALINAS_HUB = UUID.randomUUID();
  private static final UUID FAROL_SPOT = UUID.randomUUID();
  private static final UUID BIKE_401 = UUID.randomUUID();
  private static final UUID BIKE_402 = UUID.randomUUID();
  private static final UUID BIKE_403 = UUID.randomUUID();
  private static final UUID BIKE_101 = UUID.randomUUID();
  private static final UUID RIDDEN_BIKE = UUID.randomUUID();

  @Mock private HotelDirectory hotels;
  @Mock private HotelFleet fleet;
  @Mock private TripStatistics trips;
  @Mock private RepairHistory repairs;

  private KpiService service;

  private static RepairedTicket repaired(UUID bike, Instant openedAt, int hours) {
    return new RepairedTicket(
        bike,
        openedAt,
        openedAt.plus(Duration.ofHours(hours)),
        openedAt.plus(Duration.ofHours(24)));
  }

  @BeforeEach
  void novemberAtTwoHotels() {
    service = new KpiService(hotels, fleet, trips, repairs, new KpiCalculator(), CLOCK);
    when(hotels.findAll())
        .thenReturn(
            List.of(
                new HotelSummary(SALINAS, "Marés Salinas"),
                new HotelSummary(CENTRO, "Marés Centro")));
    when(fleet.hotelHubs())
        .thenReturn(List.of(new HotelHub(CENTRO_HUB, CENTRO), new HotelHub(SALINAS_HUB, SALINAS)));
    when(fleet.bikesAtHotelHubs())
        .thenReturn(
            List.of(
                new HotelBike(BIKE_401, SALINAS, REGISTERED),
                new HotelBike(BIKE_402, SALINAS, REGISTERED),
                new HotelBike(BIKE_403, SALINAS, REGISTERED),
                new HotelBike(BIKE_101, CENTRO, REGISTERED)));
    when(trips.tripsStartedByStartHub(FROM, TO))
        .thenReturn(
            List.of(
                new HubTripTotals(SALINAS_HUB, 72, Duration.ofHours(216)),
                new HubTripTotals(CENTRO_HUB, 30, Duration.ofHours(30)),
                new HubTripTotals(FAROL_SPOT, 5, Duration.ofHours(5))));
    when(repairs.repairedBetween(FROM, TO))
        .thenReturn(
            List.of(
                repaired(BIKE_401, NOV_3, 2),
                repaired(BIKE_401, NOV_3.plus(Duration.ofDays(7)), 4),
                repaired(BIKE_402, NOV_3.plus(Duration.ofDays(14)), 6),
                repaired(BIKE_403, NOV_3.plus(Duration.ofDays(21)), 30),
                repaired(RIDDEN_BIKE, NOV_3, 10)));
  }

  @Test
  void shouldShowAManagerLastMonthsKpisOfTheirHotelOnly() {
    ServiceKpis kpis = service.kpis(KpiViewer.managerOf(SALINAS), null);

    assertThat(kpis.month()).isEqualTo(YearMonth.of(2026, 11));
    assertThat(kpis.hotels())
        .singleElement()
        .satisfies(hotel -> {
          assertThat(hotel.hotelId()).isEqualTo(SALINAS);
          assertThat(hotel.hotelName()).isEqualTo("Marés Salinas");
          assertThat(hotel.kpis().trips()).isEqualTo(72);
          assertThat(hotel.kpis().utilizationPct()).isEqualByComparingTo("10.0");
          assertThat(hotel.kpis().availabilityPct()).isEqualByComparingTo("75.0");
          assertThat(hotel.kpis().tripsPerDay()).isEqualByComparingTo("2.4");
          assertThat(hotel.kpis().avgHoursToRepair()).isEqualByComparingTo("10.5");
        });
  }

  @Test
  void shouldShowAnAdminEveryHotelByName() {
    ServiceKpis kpis = service.kpis(KpiViewer.admin(), null);

    assertThat(kpis.hotels())
        .extracting(HotelServiceKpis::hotelName)
        .containsExactly("Marés Centro", "Marés Salinas");
  }

  @Test
  void shouldNotCountTheTripsOrTicketsOfOtherHotelsOrNoHotel() {
    ServiceKpis kpis = service.kpis(KpiViewer.managerOf(CENTRO), null);

    var centro = kpis.hotels().getFirst().kpis();
    // 30 trip hours of one bike's 720; the ridden bike's ticket counts for no hotel.
    assertThat(centro.trips()).isEqualTo(30);
    assertThat(centro.utilizationPct()).isEqualByComparingTo("4.2");
    assertThat(centro.tripsPerDay()).isEqualByComparingTo("1.0");
    assertThat(centro.availabilityPct()).isEqualByComparingTo("0.0");
    assertThat(centro.avgHoursToRepair()).isEqualByComparingTo("0.0");
  }

  @Test
  void shouldShowAManagerWithoutAHotelNoKpis() {
    ServiceKpis kpis = service.kpis(KpiViewer.managerOf(null), null);

    assertThat(kpis.hotels()).isEmpty();
    verifyNoInteractions(trips, repairs);
  }

  @Test
  void shouldShowTheRequestedMonth() {
    Instant octoberFrom = Instant.parse("2026-09-30T23:00:00Z");
    when(trips.tripsStartedByStartHub(octoberFrom, FROM)).thenReturn(List.of());
    when(repairs.repairedBetween(octoberFrom, FROM)).thenReturn(List.of());

    ServiceKpis kpis = service.kpis(KpiViewer.managerOf(SALINAS), YearMonth.of(2026, 10));

    assertThat(kpis.month()).isEqualTo(YearMonth.of(2026, 10));
    assertThat(kpis.hotels().getFirst().kpis().tripsPerDay()).isEqualByComparingTo("0.0");
  }

  @Test
  void shouldRefuseAMonthThatHasNotStarted() {
    assertThatThrownBy(() -> service.kpis(KpiViewer.admin(), YearMonth.of(2027, 1)))
        .isInstanceOf(MonthNotStartedException.class);
    verifyNoInteractions(trips, repairs);
  }

  // The clock is 1 December 2026, 10:00: one day of December has begun, ten hours of it.
  @Test
  @Requirement("RIA-1151")
  void shouldComputeTheCurrentMonthUpToNow() {
    Instant now = CLOCK.instant();
    when(trips.tripsStartedByStartHub(TO, now))
        .thenReturn(List.of(new HubTripTotals(CENTRO_HUB, 2, Duration.ofHours(1))));
    when(repairs.repairedBetween(TO, now)).thenReturn(List.of());

    ServiceKpis kpis = service.kpis(KpiViewer.managerOf(CENTRO), YearMonth.of(2026, 12));

    var centro = kpis.hotels().getFirst().kpis();
    assertThat(kpis.month()).isEqualTo(YearMonth.of(2026, 12));
    assertThat(centro.tripsPerDay()).isEqualByComparingTo("2.0");
    assertThat(centro.utilizationPct()).isEqualByComparingTo("10.0");
  }
}
