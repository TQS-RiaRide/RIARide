package com.riaride.fleet.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.VehicleType;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// Unit test (Surefire): an operator moves a docked bike to another hub (RIA-133, redistribution).
// Only a bike docked and not held for anyone moves: available, or in maintenance (a broken bike
// goes
// to the workshop hub). A reserved bike is held for a guest, a bike in use is not docked, and a
// retired bike is out of the network. Asking for the hub it is at changes nothing.
class VehicleRelocationTest {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a091");
  private static final UUID OTHER_HUB = UUID.fromString("00000000-0000-0000-0000-00000000a092");

  private static Vehicle bikeWithStatus(VehicleStatus status) {
    return Vehicle.withStatus("EB-701", VehicleType.E_BIKE, HUB, status);
  }

  @Requirement("RIA-91")
  @ParameterizedTest
  @EnumSource(
      value = VehicleStatus.class,
      names = {"AVAILABLE", "MAINTENANCE"})
  void shouldMoveADockedBikeToAnotherHub(VehicleStatus status) {
    var vehicle = bikeWithStatus(status);

    vehicle.relocateTo(OTHER_HUB);

    assertThat(vehicle.getHubId()).isEqualTo(OTHER_HUB);
    assertThat(vehicle.getStatus()).isEqualTo(status);
  }

  @Requirement("RIA-91")
  @Test
  void shouldChangeNothingWhenTheBikeIsAlreadyAtTheHub() {
    var vehicle = bikeWithStatus(VehicleStatus.AVAILABLE);

    vehicle.relocateTo(HUB);

    assertThat(vehicle.getHubId()).isEqualTo(HUB);
  }

  @Requirement("RIA-91")
  @ParameterizedTest
  @EnumSource(
      value = VehicleStatus.class,
      names = {"RESERVED", "IN_USE", "RETIRED"})
  void shouldRefuseABikeThatIsHeldInUseOrRetired(VehicleStatus status) {
    var vehicle = bikeWithStatus(status);
    var hubBefore = vehicle.getHubId();

    assertThatThrownBy(() -> vehicle.relocateTo(OTHER_HUB))
        .isInstanceOf(VehicleNotRelocatableException.class);

    assertThat(vehicle.getHubId()).isEqualTo(hubBefore);
  }

  @Requirement("RIA-91")
  @Test
  void shouldRefuseAMissingHub() {
    var vehicle = bikeWithStatus(VehicleStatus.AVAILABLE);

    assertThatThrownBy(() -> vehicle.relocateTo(null)).isInstanceOf(IllegalArgumentException.class);
  }
}
