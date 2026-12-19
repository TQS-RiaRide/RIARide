package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.FaultHandling;
import com.riaride.fleet.FaultyVehicle;
import com.riaride.fleet.ServiceReturn;
import com.riaride.fleet.VehicleCondition;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.VehicleRetiredException;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): the fleet API that the maintenance module uses when a ticket is opened for
// a faulty bike (RIA-92). The bike is read with a lock, so a guest cannot book it at the same time;
// the rules per lifecycle state are in VehicleFaultTest.
@ExtendWith(MockitoExtension.class)
class VehicleMaintenanceServiceTest {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

  @Mock private VehicleRepository vehicles;

  @Mock private HubRepository hubs;

  @Mock private ApplicationEventPublisher events;

  private VehicleMaintenanceService service;

  @BeforeEach
  void setUp() {
    service =
        new VehicleMaintenanceService(vehicles, hubs, events, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Requirement("RIA-3822")
  @Test
  void shouldSwapBatteryTo100PercentAndPublishEvent() {
    var bike = Vehicle.register("EB-951", VehicleType.E_BIKE, HUB);
    bike.recordBattery(BatteryLevel.of(15), NOW.minusSeconds(60), NOW.minusSeconds(60));
    when(vehicles.findByIdForUpdate(bike.getId())).thenReturn(Optional.of(bike));

    service.swapBattery(bike.getId());

    assertThat(bike.battery()).isEqualTo(BatteryLevel.of(100));
    verify(events).publishEvent(new VehicleBatterySwapped("EB-951"));
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseBatterySwapOnARetiredBikeWithPublicException() {
    var bike = Vehicle.register("EB-951", VehicleType.E_BIKE, HUB);
    bike.changeStatusAsOperator(VehicleStatus.RETIRED);
    when(vehicles.findByIdForUpdate(bike.getId())).thenReturn(Optional.of(bike));

    assertThatThrownBy(() -> service.swapBattery(bike.getId()))
        .isInstanceOf(VehicleRetiredException.class);
  }

  @Requirement("RIA-92")
  @Test
  void shouldTakeTheLockedBikeOutOfServiceByCode() {
    var bike = Vehicle.register("EB-901", VehicleType.E_BIKE, HUB);
    when(vehicles.findByCodeForUpdate("eb-901")).thenReturn(Optional.of(bike));

    var faulty = service.reportFault("eb-901");

    assertThat(faulty)
        .isEqualTo(new FaultyVehicle(bike.getId(), "EB-901", FaultHandling.OUT_OF_SERVICE));
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.MAINTENANCE);
  }

  @Requirement("RIA-92")
  @Test
  void shouldThrowNotFoundForUnknownCode() {
    when(vehicles.findByCodeForUpdate("EB-999")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.reportFault("EB-999"))
        .isInstanceOf(VehicleNotFoundException.class)
        .hasMessage("No bike has this code.");
  }

  // The maintenance module only sees the fleet's public types.
  @Requirement("RIA-92")
  @Test
  void shouldRefuseARetiredBikeWithAPublicException() {
    var bike = Vehicle.register("EB-901", VehicleType.E_BIKE, HUB);
    bike.changeStatusAsOperator(VehicleStatus.RETIRED);
    when(vehicles.findByCodeForUpdate("EB-901")).thenReturn(Optional.of(bike));

    assertThatThrownBy(() -> service.reportFault("EB-901"))
        .isInstanceOf(VehicleRetiredException.class);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.RETIRED);
  }

  // RIA-94: the bike's last open ticket was closed. The bike is read with a lock, by id, since the
  // ticket names its bike by id; the rules per lifecycle state are in VehicleReturnToServiceTest.
  @Requirement("RIA-94")
  @Test
  void shouldReturnTheLockedBikeToServiceById() {
    var bike = Vehicle.register("EB-901", VehicleType.E_BIKE, HUB);
    bike.reportFault();
    when(vehicles.findByIdForUpdate(bike.getId())).thenReturn(Optional.of(bike));

    var result = service.returnToService(bike.getId());

    assertThat(result).isEqualTo(ServiceReturn.BACK_IN_SERVICE);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
  }

  // RIA-94: the maintenance module holds the bike's row while it decides whether the bike returns
  // to service.
  @Requirement("RIA-94")
  @Test
  void shouldLockTheBikeById() {
    var bike = Vehicle.register("EB-901", VehicleType.E_BIKE, HUB);
    when(vehicles.findByIdForUpdate(bike.getId())).thenReturn(Optional.of(bike));

    service.lock(bike.getId());

    verify(vehicles).findByIdForUpdate(bike.getId());
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
  }

  @Requirement("RIA-94")
  @Test
  void shouldThrowNotFoundWhenLockingAnUnknownBike() {
    var unknown = UUID.fromString("00000000-0000-0000-0000-0000000e0998");
    when(vehicles.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

    // RIA-1127: looked up by id, so the message names the id, not a code.
    assertThatThrownBy(() -> service.lock(unknown))
        .isInstanceOf(VehicleNotFoundException.class)
        .hasMessage("No bike has this id.");
  }

  @Requirement("RIA-94")
  @Test
  void shouldThrowNotFoundForAnUnknownBikeId() {
    var unknown = UUID.fromString("00000000-0000-0000-0000-0000000e0999");
    when(vehicles.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

    // RIA-1127: looked up by id, so the message names the id, not a code.
    assertThatThrownBy(() -> service.returnToService(unknown))
        .isInstanceOf(VehicleNotFoundException.class)
        .hasMessage("No bike has this id.");
  }

  // RIA-1145: the technician reads where the bike is.
  @Requirement("RIA-1145")
  @Test
  void shouldNameTheHubOfADockedBike() {
    var hub = Hub.register("Marés Centro", HubKind.TOURIST_SPOT, null, 40.64, -8.65, 5);
    var bike = Vehicle.register("EB-901", VehicleType.E_BIKE, hub.getId());
    when(vehicles.findAllById(List.of(bike.getId()))).thenReturn(List.of(bike));
    when(hubs.findAllById(List.of(hub.getId()))).thenReturn(List.of(hub));

    assertThat(service.conditions(List.of(bike.getId())))
        .containsExactly(
            new VehicleCondition(bike.getId(), "EB-901", "AVAILABLE", false, "Marés Centro"));
  }

  @Requirement("RIA-1145")
  @Test
  void shouldNameNoHubForABikeThatHasNone() {
    var bike = Vehicle.register("EB-901", VehicleType.E_BIKE, HUB);
    bike.changeStatusAsOperator(VehicleStatus.RETIRED);
    when(vehicles.findAllById(List.of(bike.getId()))).thenReturn(List.of(bike));

    assertThat(service.conditions(List.of(bike.getId())))
        .extracting(VehicleCondition::hubName)
        .containsOnlyNulls();
  }
}
