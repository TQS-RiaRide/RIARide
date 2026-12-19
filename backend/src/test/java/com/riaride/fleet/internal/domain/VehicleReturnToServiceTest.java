package com.riaride.fleet.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.ServiceReturn;
import com.riaride.fleet.VehicleType;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// Unit test (Surefire): the last open ticket of a bike was closed after the repair, so the bike
// returns to service (RIA-94). A bike in maintenance becomes available at its hub. A bike in use
// whose fault was reported during the trip is no longer flagged, so it becomes available when the
// trip ends. A bike an operator activated, a reserved bike and a retired bike stay as they are: a
// retired bike never returns to the lifecycle.
class VehicleReturnToServiceTest {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final UUID END_HUB = UUID.fromString("00000000-0000-0000-0000-00000000a002");

  @Requirement("RIA-94")
  @Test
  void shouldMakeABikeInMaintenanceAvailableAtItsHub() {
    var bike = bike(VehicleStatus.MAINTENANCE, HUB);

    var result = bike.returnToService();

    assertThat(result).isEqualTo(ServiceReturn.BACK_IN_SERVICE);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
    assertThat(bike.getHubId()).isEqualTo(HUB);
  }

  @Requirement("RIA-94")
  @Test
  void shouldClearTheFlagOfABikeInUseSoThatItIsAvailableWhenItsTripEnds() {
    var bike = bike(VehicleStatus.IN_USE, null);
    bike.reportFault();

    var result = bike.returnToService();

    assertThat(result).isEqualTo(ServiceReturn.PENDING_CLEARED);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.IN_USE);
    assertThat(bike.isMaintenancePending()).isFalse();
    bike.endRide(END_HUB);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
  }

  @Requirement("RIA-94")
  @Test
  void shouldLeaveABikeInUseWithoutAFlagAsItIs() {
    var bike = bike(VehicleStatus.IN_USE, null);

    var result = bike.returnToService();

    assertThat(result).isEqualTo(ServiceReturn.UNCHANGED);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.IN_USE);
    assertThat(bike.isMaintenancePending()).isFalse();
  }

  @Requirement("RIA-94")
  @ParameterizedTest
  @EnumSource(
      value = VehicleStatus.class,
      names = {"AVAILABLE", "RESERVED"})
  void shouldLeaveABikeThatIsAlreadyInServiceAsItIs(VehicleStatus status) {
    var bike = bike(status, HUB);

    var result = bike.returnToService();

    assertThat(result).isEqualTo(ServiceReturn.UNCHANGED);
    assertThat(bike.getStatus()).isEqualTo(status);
    assertThat(bike.getHubId()).isEqualTo(HUB);
  }

  // An operator took the bike out of service (RIA-91) before the fault was reported: the repair
  // does not undo that decision, so only the operator makes the bike available again.
  @Requirement("RIA-94")
  @Test
  void shouldLeaveABikeAnOperatorDeactivatedInMaintenance() {
    var bike = bike(VehicleStatus.AVAILABLE, HUB);
    bike.changeStatusAsOperator(VehicleStatus.MAINTENANCE);
    bike.reportFault();

    var result = bike.returnToService();

    assertThat(result).isEqualTo(ServiceReturn.UNCHANGED);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.MAINTENANCE);
    assertThat(bike.isDeactivatedByOperator()).isTrue();
  }

  @Requirement("RIA-94")
  @Test
  void shouldReturnABikeTheOperatorActivatedAgainBeforeItsFault() {
    var bike = bike(VehicleStatus.AVAILABLE, HUB);
    bike.changeStatusAsOperator(VehicleStatus.MAINTENANCE);
    bike.changeStatusAsOperator(VehicleStatus.AVAILABLE);
    bike.reportFault();

    var result = bike.returnToService();

    assertThat(result).isEqualTo(ServiceReturn.BACK_IN_SERVICE);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
    assertThat(bike.isDeactivatedByOperator()).isFalse();
  }

  @Requirement("RIA-94")
  @Test
  void shouldNeverReturnARetiredBikeToService() {
    var bike = bike(VehicleStatus.RETIRED, null);

    var result = bike.returnToService();

    assertThat(result).isEqualTo(ServiceReturn.UNCHANGED);
    assertThat(bike.getStatus()).isEqualTo(VehicleStatus.RETIRED);
    assertThat(bike.getHubId()).isNull();
  }

  private static Vehicle bike(VehicleStatus status, UUID hubId) {
    return Vehicle.withStatus("EB-901", VehicleType.E_BIKE, hubId, status);
  }
}
