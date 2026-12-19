package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.VehicleType;
import com.riaride.fleet.internal.application.GbfsFeedService.Place;
import com.riaride.fleet.internal.application.GbfsFeedService.Station;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the hubs and bikes behind the public GBFS feed (RIA-1116). A bike is
// available only when a guest could book it now (BR12); every other docked bike, reserved, in
// maintenance or with low battery, is disabled; the free docks are the hub's free slots (BR10).
class GbfsFeedServiceTest {

  private static final Instant READ_AT = Instant.parse("2026-12-12T10:00:00Z");

  private final HubRepository hubs = mock(HubRepository.class);
  private final VehicleRepository vehicles = mock(VehicleRepository.class);
  private final BookingBatteryPolicy policy = new BookingBatteryPolicy(20);
  // Between two seconds: the feed's times are to the second.
  private final Clock clock = Clock.fixed(READ_AT.plusMillis(750), ZoneOffset.UTC);
  private final GbfsFeedService service = new GbfsFeedService(hubs, vehicles, policy, clock);

  private final Hub farol =
      Hub.register("Farol da Barra", HubKind.TOURIST_SPOT, null, 40.6431, -8.7476, 6);
  private final Hub centro =
      Hub.register("Centro Histórico", HubKind.TOURIST_SPOT, null, 40.64, -8.65, 4);

  private Vehicle at(Hub hub, String code, int percent) {
    var vehicle = Vehicle.register(code, VehicleType.E_BIKE, hub.getId());
    vehicle.recordBattery(BatteryLevel.of(percent), READ_AT, READ_AT);
    return vehicle;
  }

  @Requirement("RIA-53")
  @Test
  void shouldCountOnlyTheBikesAGuestCanBookAsAvailable() {
    var reserved = at(farol, "EB-704", 90);
    reserved.reserve(policy);
    var inMaintenance = at(farol, "EB-705", 90);
    inMaintenance.changeStatusAsOperator(VehicleStatus.MAINTENANCE);
    when(hubs.findAll()).thenReturn(List.of(farol, centro));
    when(vehicles.findByHubIdIn(anyCollection()))
        .thenReturn(
            List.of(
                at(farol, "EB-701", 80),
                at(farol, "EB-702", 20),
                at(farol, "EB-703", 19),
                reserved,
                inMaintenance));

    var snapshot = service.snapshot();

    assertThat(snapshot.readAt()).isEqualTo(READ_AT);
    // Ordered by name: Centro Histórico, then Farol da Barra.
    assertThat(snapshot.stations())
        .containsExactly(
            new Station(
                centro.getId(),
                "Centro Histórico",
                40.64,
                -8.65,
                4,
                0,
                Map.of(VehicleType.E_BIKE, 0, VehicleType.E_SCOOTER, 0),
                0,
                4),
            new Station(
                farol.getId(),
                "Farol da Barra",
                40.6431,
                -8.7476,
                6,
                2,
                Map.of(VehicleType.E_BIKE, 2, VehicleType.E_SCOOTER, 0),
                3,
                1));
  }

  @Requirement("RIA-53")
  @Test
  void shouldReadNoBikeWhenThereIsNoHub() {
    when(hubs.findAll()).thenReturn(List.of());

    assertThat(service.snapshot().stations()).isEmpty();
    verifyNoInteractions(vehicles);
  }

  // The stations' fixed details need no bike.
  @Requirement("RIA-53")
  @Test
  void shouldGiveTheHubsDetailsWithoutReadingTheirBikes() {
    when(hubs.findAll()).thenReturn(List.of(farol, centro));

    var places = service.places();

    assertThat(places.readAt()).isEqualTo(READ_AT);
    assertThat(places.places())
        .containsExactly(
            new Place(centro.getId(), "Centro Histórico", 40.64, -8.65, 4),
            new Place(farol.getId(), "Farol da Barra", 40.6431, -8.7476, 6));
    verifyNoInteractions(vehicles);
  }

  @Requirement("RIA-53")
  @Test
  void shouldGiveTheTimeToTheSecond() {
    assertThat(service.now()).isEqualTo(READ_AT);
  }
}
