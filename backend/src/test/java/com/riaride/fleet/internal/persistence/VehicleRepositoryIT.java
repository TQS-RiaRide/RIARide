package com.riaride.fleet.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

// Integration test (Failsafe): the vehicle table, its constraints and its optimistic
// lock on PostgreSQL in
// Testcontainers.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class VehicleRepositoryIT {

  private static final Instant READ_AT = Instant.parse("2026-11-30T10:00:00Z");

  @Autowired private VehicleRepository vehicles;

  @Autowired private HubRepository hubs;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private EntityManager entityManager;

  private UUID hubId;

  @BeforeEach
  void registerHub() {
    var hub = Hub.register("Miradouro da Ria", HubKind.TOURIST_SPOT, null, 40.64, -8.65, 6);
    hubs.saveAndFlush(hub);
    hubId = hub.getId();
  }

  @Requirement("RIA-59")
  @Test
  void shouldPersistBatteryReadingAndFindVehicleByCode() {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, hubId);
    vehicle.recordBattery(BatteryLevel.of(18), READ_AT, READ_AT);

    vehicles.saveAndFlush(vehicle);

    assertThat(vehicles.findByCode("EB-601"))
        .get()
        .satisfies(found -> {
          assertThat(found.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
          assertThat(found.battery()).isEqualTo(BatteryLevel.of(18));
          assertThat(found.getLastTelemetryAt()).isEqualTo(READ_AT);
        });
  }

  @Requirement("RIA-59")
  @Test
  void shouldListTheVehiclesDockedAtAHubOrderedByCode() {
    vehicles.saveAndFlush(Vehicle.register("EB-602", VehicleType.E_BIKE, hubId));
    vehicles.saveAndFlush(Vehicle.register("EB-601", VehicleType.E_BIKE, hubId));

    assertThat(vehicles.findByHubIdOrderByCode(hubId))
        .extracting(Vehicle::getCode)
        .containsExactly("EB-601", "EB-602");
  }

  @Requirement("RIA-59")
  @Test
  void shouldRejectTwoVehiclesWithTheSameCode() {
    vehicles.saveAndFlush(Vehicle.register("EB-601", VehicleType.E_BIKE, hubId));

    assertThatThrownBy(
            () -> vehicles.saveAndFlush(Vehicle.register("EB-601", VehicleType.E_BIKE, hubId)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Requirement("RIA-59")
  @Test
  void shouldRejectBatteryOutside0To100PercentInTheDatabase() {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, hubId);
    vehicles.saveAndFlush(vehicle);

    assertThatThrownBy(
            () -> jdbc.update("update vehicle set battery_pct = 101 where id = ?", vehicle.getId()))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // The operator's deactivation survives a reload, so a later ticket close still sees it (RIA-94).
  @Requirement("RIA-94")
  @Test
  void shouldPersistThatTheOperatorDeactivatedTheVehicle() {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, hubId);
    vehicle.changeStatusAsOperator(VehicleStatus.MAINTENANCE);
    vehicles.saveAndFlush(vehicle);
    entityManager.clear();

    var loaded = vehicles.findByCode("EB-601").orElseThrow();

    assertThat(loaded.isDeactivatedByOperator()).isTrue();
  }

  // Only a bike in maintenance can be held out of service by the operator.
  @Requirement("RIA-94")
  @Test
  void shouldRejectAnOperatorDeactivationOnAVehicleNotInMaintenance() {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, hubId);
    vehicles.saveAndFlush(vehicle);

    assertThatThrownBy(() ->
            jdbc.update(
                "update vehicle set deactivated_by_operator = true where id = ?", vehicle.getId()))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // A telemetry transaction that loaded the vehicle before another change (a booking or
  // maintenance, in later stories) must not write the old status back.
  @Requirement("RIA-59")
  @Test
  void shouldRejectASaveOfAVehicleChangedSinceItWasLoaded() {
    vehicles.saveAndFlush(Vehicle.register("EB-601", VehicleType.E_BIKE, hubId));
    entityManager.clear();
    var loaded = vehicles.findByCode("EB-601").orElseThrow();
    jdbc.update(
        "update vehicle set status = 'RESERVED', version = version + 1 where id = ?",
        loaded.getId());

    loaded.recordBattery(BatteryLevel.of(18), READ_AT, READ_AT);

    assertThatThrownBy(() -> vehicles.saveAndFlush(loaded))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  // Codes are unique regardless of case (V6), so the trip start finds the bike as the guest typed
  // it.
  @Requirement("RIA-54")
  @Test
  void shouldFindVehicleForUpdateWhateverTheCaseOfItsCode() {
    var vehicle = vehicles.saveAndFlush(Vehicle.register("EB-601", VehicleType.E_BIKE, hubId));

    assertThat(vehicles.findByCodeForUpdate("eb-601"))
        .get()
        .extracting(Vehicle::getId)
        .isEqualTo(vehicle.getId());
  }

  // BR10: the slots a hub has taken are its docked vehicles. A ridden vehicle has no hub and takes
  // no slot, and a hub with no vehicle is left out (all its slots are free).
  @Requirement("RIA-55")
  @Test
  void shouldCountTheVehiclesDockedAtEachHub() {
    var emptyHubId = TestRows.touristSpot(jdbc, "Praia da Barra", 4);
    TestRows.vehicle(jdbc, "EB-601", "AVAILABLE", hubId);
    TestRows.vehicle(jdbc, "EB-602", "MAINTENANCE", hubId);
    TestRows.vehicle(jdbc, "EB-603", "IN_USE", null);

    var occupancy =
        vehicles.countDockedByHub().stream()
            .filter(hub -> hub.getHubId().equals(hubId) || hub.getHubId().equals(emptyHubId))
            .toList();

    assertThat(occupancy)
        .singleElement()
        .satisfies(hub -> {
          assertThat(hub.getHubId()).isEqualTo(hubId);
          assertThat(hub.getDocked()).isEqualTo(2);
        });
    assertThat(vehicles.countByHubId(hubId)).isEqualTo(2);
    assertThat(vehicles.countByHubId(emptyHubId)).isZero();
  }

  // V6: EB-601 and eb-601 are the same code, so the second registration is refused.
  @Requirement("RIA-57")
  @Test
  void shouldTreatCodesThatDifferOnlyInCaseAsTheSameCode() {
    vehicles.saveAndFlush(Vehicle.register("EB-601", VehicleType.E_BIKE, hubId));

    assertThat(vehicles.existsByCodeIgnoreCase("eb-601")).isTrue();
    assertThat(vehicles.existsByCodeIgnoreCase("EB-6010")).isFalse();
    assertThatThrownBy(
            () -> vehicles.saveAndFlush(Vehicle.register("eb-601", VehicleType.E_BIKE, hubId)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
