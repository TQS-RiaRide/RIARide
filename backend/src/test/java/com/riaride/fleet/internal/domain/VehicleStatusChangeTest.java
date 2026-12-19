package com.riaride.fleet.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.VehicleType;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;

// Unit test (Surefire): an operator activates (maintenance -> available), deactivates (available ->
// maintenance) or retires (available or maintenance -> retired) a bike (RIA-91). Every other change
// is refused and leaves the bike as it was: bookings, trips and faults move a bike through the
// other transitions of the lifecycle, not the operator. Asking for the status the bike already has
// changes nothing. A retired bike leaves its hub, so guests no longer see it and its slot is free.
class VehicleStatusChangeTest {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a091");

  private static Vehicle bikeWithStatus(VehicleStatus status) {
    return Vehicle.withStatus("EB-701", VehicleType.E_BIKE, HUB, status);
  }

  @Requirement("RIA-91")
  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource({
    "AVAILABLE,   AVAILABLE",
    "AVAILABLE,   MAINTENANCE",
    "AVAILABLE,   RETIRED",
    "MAINTENANCE, AVAILABLE",
    "MAINTENANCE, MAINTENANCE",
    "MAINTENANCE, RETIRED",
    "RETIRED,     RETIRED"
  })
  void shouldApplyAnOperatorTransitionOrKeepTheSameStatus(VehicleStatus from, VehicleStatus to) {
    var vehicle = bikeWithStatus(from);

    vehicle.changeStatusAsOperator(to);

    assertThat(vehicle.getStatus()).isEqualTo(to);
  }

  @Requirement("RIA-91")
  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource({
    "RESERVED,    AVAILABLE",
    "RESERVED,    MAINTENANCE",
    "RESERVED,    RETIRED",
    "IN_USE,      AVAILABLE",
    "IN_USE,      MAINTENANCE",
    "IN_USE,      RETIRED",
    "RETIRED,     AVAILABLE",
    "RETIRED,     MAINTENANCE"
  })
  void shouldRefuseAnyOtherChangeAndKeepTheBikeAsItWas(VehicleStatus from, VehicleStatus to) {
    var vehicle = bikeWithStatus(from);

    assertThatThrownBy(() -> vehicle.changeStatusAsOperator(to))
        .isInstanceOf(VehicleStatusChangeRefusedException.class);
    assertThat(vehicle.getStatus()).isEqualTo(from);
  }

  @Requirement("RIA-91")
  @ParameterizedTest
  @EnumSource(
      value = VehicleStatus.class,
      names = {"AVAILABLE", "MAINTENANCE"})
  void shouldLeaveItsHubWhenRetired(VehicleStatus from) {
    var vehicle = bikeWithStatus(from);

    vehicle.changeStatusAsOperator(VehicleStatus.RETIRED);

    assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.RETIRED);
    assertThat(vehicle.getHubId()).isNull();
  }

  @Requirement("RIA-91")
  @Test
  void shouldStayDockedWhenDeactivated() {
    var vehicle = bikeWithStatus(VehicleStatus.AVAILABLE);

    vehicle.changeStatusAsOperator(VehicleStatus.MAINTENANCE);

    assertThat(vehicle.getHubId()).isEqualTo(HUB);
  }

  // The bike records that the operator took it out of service, so closing its tickets does not
  // make it available again (RIA-94). Activating or retiring it ends that decision.
  @Requirement("RIA-94")
  @Test
  void shouldRecordThatTheOperatorDeactivatedTheBike() {
    var vehicle = bikeWithStatus(VehicleStatus.AVAILABLE);

    vehicle.changeStatusAsOperator(VehicleStatus.MAINTENANCE);

    assertThat(vehicle.isDeactivatedByOperator()).isTrue();
  }

  @Requirement("RIA-94")
  @ParameterizedTest
  @EnumSource(
      value = VehicleStatus.class,
      names = {"AVAILABLE", "RETIRED"})
  void shouldForgetTheDeactivationWhenTheOperatorActivatesOrRetiresTheBike(VehicleStatus target) {
    var vehicle = bikeWithStatus(VehicleStatus.AVAILABLE);
    vehicle.changeStatusAsOperator(VehicleStatus.MAINTENANCE);

    vehicle.changeStatusAsOperator(target);

    assertThat(vehicle.isDeactivatedByOperator()).isFalse();
  }

  @Requirement("RIA-91")
  @Test
  void shouldStayDockedWhenActivated() {
    var vehicle = bikeWithStatus(VehicleStatus.MAINTENANCE);

    vehicle.changeStatusAsOperator(VehicleStatus.AVAILABLE);

    assertThat(vehicle.getHubId()).isEqualTo(HUB);
  }

  @Requirement("RIA-91")
  @Test
  void shouldRefuseToRetireABikeInUse() {
    var vehicle = bikeWithStatus(VehicleStatus.IN_USE);

    assertThatThrownBy(() -> vehicle.changeStatusAsOperator(VehicleStatus.RETIRED))
        .isInstanceOf(VehicleStatusChangeRefusedException.class)
        .hasMessage("A bike that is in use cannot be changed to retired.");
    assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.IN_USE);
  }

  // Reserved and in use are reached by booking and riding, never set by the operator.
  @Requirement("RIA-91")
  @ParameterizedTest
  @EnumSource(
      value = VehicleStatus.class,
      names = {"RESERVED", "IN_USE"})
  @NullSource
  void shouldRejectAStatusTheOperatorCannotSet(VehicleStatus target) {
    var vehicle = bikeWithStatus(VehicleStatus.AVAILABLE);

    assertThatThrownBy(() -> vehicle.changeStatusAsOperator(target))
        .isInstanceOf(InvalidVehicleException.class)
        .extracting(exception -> ((InvalidVehicleException) exception).getField())
        .isEqualTo("status");
    assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
  }
}
