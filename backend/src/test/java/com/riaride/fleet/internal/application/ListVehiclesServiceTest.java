package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

// Unit test (Surefire): every registered vehicle, docked or not, for the fleet dashboard
// (RIA-1139).
class ListVehiclesServiceTest {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final Instant READ_AT = Instant.parse("2026-11-30T10:00:00Z");

  private final VehicleRepository vehicles = mock(VehicleRepository.class);
  private final ListVehiclesService service =
      new ListVehiclesService(vehicles, new BookingBatteryPolicy(20));

  private static Vehicle withBattery(String code, int percent) {
    var vehicle = Vehicle.register(code, VehicleType.E_BIKE, HUB);
    vehicle.recordBattery(BatteryLevel.of(percent), READ_AT, READ_AT);
    return vehicle;
  }

  @Requirement("RIA-120")
  @Test
  void shouldListEveryVehicleWithItsHubIncludingTheOnesWithoutAHub() {
    var riding = withBattery("EB-2", 55);
    riding.reserve(new BookingBatteryPolicy(20));
    riding.startRide();
    var retired = withBattery("EB-3", 90);
    retired.changeStatusAsOperator(VehicleStatus.RETIRED);
    var docked = withBattery("EB-1", 80);
    when(vehicles.findAll(Sort.by("code"))).thenReturn(List.of(docked, riding, retired));

    assertThat(service.list())
        .extracting(
            ListedVehicle::code,
            ListedVehicle::status,
            ListedVehicle::hubId,
            ListedVehicle::batteryPct,
            ListedVehicle::bookable)
        .containsExactly(
            tuple("EB-1", VehicleStatus.AVAILABLE, HUB, 80, true),
            tuple("EB-2", VehicleStatus.IN_USE, null, 55, false),
            tuple("EB-3", VehicleStatus.RETIRED, null, 90, false));
  }

  @Requirement("RIA-120")
  @Test
  void shouldLeaveTheBatteryUnknownBeforeTheFirstReading() {
    var vehicle = Vehicle.register("EB-4", VehicleType.E_BIKE, HUB);
    when(vehicles.findAll(Sort.by("code"))).thenReturn(List.of(vehicle));

    assertThat(service.list())
        .singleElement()
        .satisfies(listed -> {
          assertThat(listed.id()).isEqualTo(vehicle.getId());
          assertThat(listed.type()).isEqualTo(VehicleType.E_BIKE);
          assertThat(listed.batteryPct()).isNull();
        });
  }
}
