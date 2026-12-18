package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.UnknownHubException;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleNotRelocatableException;
import com.riaride.fleet.internal.domain.VehicleType;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): the operator moves a docked bike to another hub (RIA-133). The vehicle row
// is locked first and the hub row second (as VehicleDockingService does), the destination's docked
// bikes are counted against its capacity (BR10), and the move is announced so that the bike is
// sent LOCK at the new hub once it commits. The persisted cases are in RelocateVehicleApiIT.
@ExtendWith(MockitoExtension.class)
class RelocateVehicleServiceTest {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a091");

  @Mock private VehicleRepository vehicles;

  @Mock private HubRepository hubs;

  @Mock private ApplicationEventPublisher events;

  private RelocateVehicleService service;

  @BeforeEach
  void setUp() {
    service = new RelocateVehicleService(vehicles, hubs, events);
  }

  private Vehicle givenAvailableBike() {
    var vehicle = Vehicle.register("EB-701", VehicleType.E_BIKE, HUB);
    when(vehicles.findByIdForUpdate(vehicle.getId())).thenReturn(Optional.of(vehicle));
    return vehicle;
  }

  private Hub givenHubWithDockedBikes(long docked, int capacity) {
    var hub = Hub.register("Marés Praia", HubKind.HOTEL, UUID.randomUUID(), 40.64, -8.75, capacity);
    when(hubs.findByIdForUpdate(hub.getId())).thenReturn(Optional.of(hub));
    when(vehicles.countByHubId(hub.getId())).thenReturn(docked);
    return hub;
  }

  @Requirement("RIA-133")
  @Test
  void shouldMoveTheBikeToAHubWithAFreeSlotAndAnnounceIt() {
    var vehicle = givenAvailableBike();
    var hub = givenHubWithDockedBikes(9, 10);

    var moved = service.relocate(vehicle.getId(), hub.getId());

    assertThat(moved.getHubId()).isEqualTo(hub.getId());
    verify(events).publishEvent(new VehicleRelocated("EB-701", hub.getId()));
  }

  @Requirement("RIA-133")
  @Test
  void shouldRefuseAFullHubAndLeaveTheBikeWhereItIs() {
    var vehicle = givenAvailableBike();
    var hub = givenHubWithDockedBikes(10, 10);

    assertThatThrownBy(() -> service.relocate(vehicle.getId(), hub.getId()))
        .isInstanceOf(HubFullException.class);

    assertThat(vehicle.getHubId()).isEqualTo(HUB);
    verify(events, never()).publishEvent(any(Object.class));
  }

  @Requirement("RIA-133")
  @Test
  void shouldLockTheBikeBeforeTheHub() {
    var vehicle = givenAvailableBike();
    var hub = givenHubWithDockedBikes(0, 10);

    service.relocate(vehicle.getId(), hub.getId());

    var order = inOrder(vehicles, hubs);
    order.verify(vehicles).findByIdForUpdate(vehicle.getId());
    order.verify(hubs).findByIdForUpdate(hub.getId());
  }

  @Requirement("RIA-133")
  @Test
  void shouldRefuseABikeThatIsReserved() {
    var vehicle = Vehicle.register("EB-701", VehicleType.E_BIKE, HUB);
    var readAt = Instant.parse("2026-11-30T10:00:00Z");
    vehicle.recordBattery(BatteryLevel.of(80), readAt, readAt);
    vehicle.reserve(new BookingBatteryPolicy(20));
    when(vehicles.findByIdForUpdate(vehicle.getId())).thenReturn(Optional.of(vehicle));
    var hub = givenHubWithDockedBikes(0, 10);

    assertThatThrownBy(() -> service.relocate(vehicle.getId(), hub.getId()))
        .isInstanceOf(VehicleNotRelocatableException.class);

    verify(events, never()).publishEvent(any(Object.class));
  }

  @Requirement("RIA-133")
  @Test
  void shouldAnswerUnknownBikeAndUnknownHub() {
    var unknownBike = UUID.randomUUID();
    when(vehicles.findByIdForUpdate(unknownBike)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.relocate(unknownBike, HUB))
        .isInstanceOf(VehicleNotFoundException.class);

    var vehicle = givenAvailableBike();
    var unknownHub = UUID.randomUUID();
    when(hubs.findByIdForUpdate(unknownHub)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.relocate(vehicle.getId(), unknownHub))
        .isInstanceOf(UnknownHubException.class);
  }

  @Requirement("RIA-133")
  @Test
  void shouldChangeNothingWhenTheBikeIsAlreadyAtTheHub() {
    var vehicle = givenAvailableBike();

    var same = service.relocate(vehicle.getId(), HUB);

    assertThat(same.getHubId()).isEqualTo(HUB);
    verifyNoInteractions(hubs, events);
  }
}
