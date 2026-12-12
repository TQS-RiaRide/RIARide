package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.HubInfo;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleType;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the hubs another module names, for suggested routes (RIA-115, RIA-116):
// each with its hotel and the bikes a guest can book there now, available with at least 20 %
// battery (BR12). An id that names no hub is left out.
class HubLookupServiceTest {

  private static final UUID MARES_PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final Instant READ_AT = Instant.parse("2026-12-02T10:00:00Z");

  private final HubRepository hubs = mock(HubRepository.class);
  private final VehicleRepository vehicles = mock(VehicleRepository.class);
  private final BookingBatteryPolicy policy = new BookingBatteryPolicy(20);
  private final HubLookupService service = new HubLookupService(hubs, vehicles, policy);

  private final Hub praia =
      Hub.register("Marés Praia", HubKind.HOTEL, MARES_PRAIA, 40.6405, -8.7538, 10);
  private final Hub historic =
      Hub.register("Centro Histórico", HubKind.TOURIST_SPOT, null, 40.64, -8.65, 6);

  private static Vehicle at(Hub hub, String code, int percent) {
    var vehicle = Vehicle.register(code, VehicleType.E_BIKE, hub.getId());
    vehicle.recordBattery(BatteryLevel.of(percent), READ_AT, READ_AT);
    return vehicle;
  }

  @Requirement("RIA-116")
  @Test
  void shouldCountOnlyTheBikesAGuestCanBookAtEachHub() {
    var reserved = at(praia, "EB-504", 90);
    reserved.reserve(policy);
    when(hubs.findAllById(anyCollection())).thenReturn(List.of(praia, historic));
    when(vehicles.findByHubIdIn(anyCollection()))
        .thenReturn(
            List.of(
                at(praia, "EB-501", 80),
                at(praia, "EB-502", 20),
                at(praia, "EB-503", 19),
                reserved,
                at(historic, "EB-505", 50)));

    var found = service.find(List.of(praia.getId(), historic.getId()));

    assertThat(found)
        .extracting(HubInfo::name, HubInfo::hotelId, HubInfo::bookableBikes)
        .containsExactlyInAnyOrder(
            tuple("Marés Praia", MARES_PRAIA, 2), tuple("Centro Histórico", null, 1));
  }

  @Requirement("RIA-115")
  @Test
  void shouldLeaveOutAnIdThatNamesNoHub() {
    when(hubs.findAllById(anyCollection())).thenReturn(List.of(praia));
    when(vehicles.findByHubIdIn(anyCollection())).thenReturn(List.of());

    var found = service.find(List.of(praia.getId(), UUID.randomUUID()));

    assertThat(found).extracting(HubInfo::id).containsExactly(praia.getId());
    assertThat(found.getFirst().bookableBikes()).isZero();
  }

  @Requirement("RIA-115")
  @Test
  void shouldAskNothingForNoIds() {
    assertThat(service.find(List.of())).isEmpty();

    verifyNoInteractions(hubs, vehicles);
  }
}
