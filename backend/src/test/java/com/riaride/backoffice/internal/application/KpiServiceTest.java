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
import com.riaride.maintenance.TicketPeriod;
import com.riaride.trips.HubTripTotals;
import com.riaride.trips.TripStatistics;
import java.math.BigDecimal;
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
// of their end hub, bikes and their tickets for the hotel of the hub they are docked at. A manager
// sees their own hotel; an admin, every hotel. The month must be over.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Requirement("RIA-122")
class KpiServiceTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-15T10:00:00Z"), LISBON);
  private static final Instant FROM = Instant.parse("2026-09-30T23:00:00Z");
  private static final Instant TO = Instant.parse("2026-11-01T00:00:00Z");
  private static final Instant OCT_10 = Instant.parse("2026-10-10T00:00:00Z");

  private static final UUID CENTRO = UUID.randomUUID();
  private static final UUID SALINAS = UUID.randomUUID();
  private static final UUID CENTRO_HUB = UUID.randomUUID();
  private static final UUID SALINAS_HUB = UUID.randomUUID();
  private static final UUID FAROL_SPOT = UUID.randomUUID();
  private static final UUID BIKE_401 = UUID.randomUUID();
  private static final UUID BIKE_402 = UUID.randomUUID();
  private static final UUID BIKE_101 = UUID.randomUUID();
  private static final UUID RIDDEN_BIKE = UUID.randomUUID();

  @Mock private HotelDirectory hotels;
  @Mock private HotelFleet fleet;
  @Mock private TripStatistics trips;
  @Mock private RepairHistory repairs;

  private KpiService service;

  @BeforeEach
  void octoberAtTwoHotels() {
    service =
        new KpiService(
            hotels, fleet, trips, repairs, new KpiCalculator(new BigDecimal("95")), CLOCK);
    when(hotels.findAll())
        .thenReturn(
            List.of(
                new HotelSummary(CENTRO, "Marés Centro"),
                new HotelSummary(SALINAS, "Marés Salinas")));
    when(fleet.hotelHubs())
        .thenReturn(List.of(new HotelHub(CENTRO_HUB, CENTRO), new HotelHub(SALINAS_HUB, SALINAS)));
    when(fleet.bikesAtHotelHubs())
        .thenReturn(
            List.of(
                new HotelBike(BIKE_401, SALINAS),
                new HotelBike(BIKE_402, SALINAS),
                new HotelBike(BIKE_101, CENTRO)));
    when(trips.endedTripsByEndHub(FROM, TO))
        .thenReturn(
            List.of(
                new HubTripTotals(SALINAS_HUB, 62, Duration.ofHours(62)),
                new HubTripTotals(CENTRO_HUB, 31, Duration.ofHours(10)),
                new HubTripTotals(FAROL_SPOT, 5, Duration.ofHours(5))));
    when(repairs.ticketsOverlapping(FROM, TO))
        .thenReturn(
            List.of(
                new TicketPeriod(BIKE_401, OCT_10, OCT_10.plus(Duration.ofHours(72))),
                new TicketPeriod(RIDDEN_BIKE, OCT_10, OCT_10.plus(Duration.ofHours(10)))));
  }

  @Test
  void shouldShowAManagerLastMonthsKpisOfTheirHotelOnly() {
    ServiceKpis kpis = service.kpis(KpiViewer.managerOf(SALINAS), null);

    assertThat(kpis.month()).isEqualTo(YearMonth.of(2026, 10));
    assertThat(kpis.slaTargetPct()).isEqualByComparingTo("95");
    assertThat(kpis.hotels())
        .singleElement()
        .satisfies(
            hotel -> {
              assertThat(hotel.hotelId()).isEqualTo(SALINAS);
              assertThat(hotel.hotelName()).isEqualTo("Marés Salinas");
              assertThat(hotel.kpis().utilizationPct()).isEqualByComparingTo("4.2");
              assertThat(hotel.kpis().availabilityPct()).isEqualByComparingTo("95.2");
              assertThat(hotel.kpis().tripsPerDay()).isEqualByComparingTo("2.0");
              assertThat(hotel.kpis().avgHoursToRepair()).isEqualByComparingTo("72.0");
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
  void shouldNotCountTheTicketsOfBikesOfOtherHotelsOrNoHotel() {
    ServiceKpis kpis = service.kpis(KpiViewer.admin(), null);

    HotelServiceKpis centro = kpis.hotels().getFirst();
    assertThat(centro.kpis().availabilityPct()).isEqualByComparingTo("100.0");
    assertThat(centro.kpis().avgHoursToRepair()).isEqualByComparingTo("0");
    assertThat(centro.kpis().tripsPerDay()).isEqualByComparingTo("1.0");
  }

  @Test
  void shouldShowAManagerWithoutAHotelNoKpis() {
    ServiceKpis kpis = service.kpis(KpiViewer.managerOf(null), null);

    assertThat(kpis.hotels()).isEmpty();
  }

  @Test
  void shouldShowTheRequestedMonth() {
    when(trips.endedTripsByEndHub(
            Instant.parse("2026-08-31T23:00:00Z"), Instant.parse("2026-09-30T23:00:00Z")))
        .thenReturn(List.of());
    when(repairs.ticketsOverlapping(
            Instant.parse("2026-08-31T23:00:00Z"), Instant.parse("2026-09-30T23:00:00Z")))
        .thenReturn(List.of());

    ServiceKpis kpis = service.kpis(KpiViewer.managerOf(SALINAS), YearMonth.of(2026, 9));

    assertThat(kpis.month()).isEqualTo(YearMonth.of(2026, 9));
    assertThat(kpis.hotels().getFirst().kpis().tripsPerDay()).isEqualByComparingTo("0");
  }

  @Test
  void shouldRefuseAMonthThatIsNotOverYet() {
    assertThatThrownBy(() -> service.kpis(KpiViewer.admin(), YearMonth.of(2026, 11)))
        .isInstanceOf(MonthNotOverException.class);
    verifyNoInteractions(trips, repairs);
  }
}
