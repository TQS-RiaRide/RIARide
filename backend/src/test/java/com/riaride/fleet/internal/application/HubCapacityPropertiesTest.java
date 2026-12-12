package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.riaride.fleet.HubWithoutFreeSlotException;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

// Property-based test (jqwik, Surefire): a hub never takes more bikes than its capacity (BR10,
// RIA-1114). For any capacity, any number of bikes already docked within it and any number of
// trips ending there one after the other, the hub takes bikes until it is full and refuses every
// later one, which stays in use. The repositories are in-memory stand-ins: the count of bikes at
// the hub is read from the bikes themselves, so each docked bike takes a slot. That two ends at
// once cannot both take the last slot is checked against PostgreSQL in EndTripApiIT.
class HubCapacityPropertiesTest {

  private static final UUID START_HUB = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final Instant READ_AT = Instant.parse("2026-11-30T10:00:00Z");

  private static Vehicle bikeInUse(int number) {
    var bike = Vehicle.register("EB-%03d".formatted(number), VehicleType.E_BIKE, START_HUB);
    bike.recordBattery(BatteryLevel.of(80), READ_AT, READ_AT);
    bike.reserve(new BookingBatteryPolicy(20));
    bike.startRide();
    return bike;
  }

  @Property
  void shouldNeverDockMoreBikesThanTheHubHasSlots(
      @ForAll @IntRange(min = 1, max = 30) int capacity,
      @ForAll @IntRange(min = 0, max = 30) int alreadyDocked,
      @ForAll @IntRange(min = 0, max = 40) int returns) {
    var hub = Hub.register("Praia", HubKind.TOURIST_SPOT, null, 40.6405, -8.7538, capacity);
    var bikes = new ArrayList<Vehicle>();
    for (var number = 0; number < returns; number++) {
      bikes.add(bikeInUse(number));
    }
    var vehicles = mock(VehicleRepository.class);
    var hubs = mock(HubRepository.class);
    var docked = Math.min(alreadyDocked, capacity);
    when(hubs.findByIdForUpdate(hub.getId())).thenReturn(Optional.of(hub));
    when(vehicles.findByIdForUpdate(any()))
        .thenAnswer(call ->
            bikes.stream().filter(bike -> bike.getId().equals(call.getArgument(0))).findFirst());
    when(vehicles.countByHubId(hub.getId())).thenAnswer(call -> docked + atTheHub(bikes, hub));
    var service = new VehicleDockingService(vehicles, hubs);

    var refused = 0;
    for (var bike : bikes) {
      try {
        service.dock(bike.getId(), hub.getId());
      } catch (HubWithoutFreeSlotException full) {
        refused++;
      }
    }

    var taken = atTheHub(bikes, hub);
    assertThat(docked + taken).isLessThanOrEqualTo(capacity);
    assertThat(taken).isEqualTo(Math.min(returns, capacity - docked));
    assertThat(refused).isEqualTo(returns - taken);
    assertThat(bikes.stream().filter(bike -> bike.getStatus() == VehicleStatus.IN_USE).count())
        .isEqualTo(refused);
  }

  private static long atTheHub(List<Vehicle> bikes, Hub hub) {
    return bikes.stream().filter(bike -> hub.getId().equals(bike.getHubId())).count();
  }
}
