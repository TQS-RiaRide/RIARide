package com.riaride.fleet.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.fleet.HotelBike;
import com.riaride.fleet.HotelHub;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): which hubs and bikes belong to each hotel, for the service KPIs
// (RIA-122). A bike belongs to the hotel of the hub it is docked at, from when it was registered; a
// ridden, retired or deactivated bike, or one at a tourist spot, is not in a hotel's fleet.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Requirement("RIA-122")
class HotelFleetRepositoryIT {

  private static final UUID CENTRO = UUID.fromString(TestRows.MARES_CENTRO);
  private static final Instant REGISTERED = Instant.parse("2026-10-15T08:00:00Z");

  @Autowired private HubRepository hubs;

  @Autowired private VehicleRepository vehicles;

  @Autowired private JdbcTemplate jdbc;

  @Test
  void shouldListTheHubsOfTheHotelsOnly() {
    UUID hotelHub = TestRows.hotelHub(jdbc, "Centro KPI", TestRows.MARES_CENTRO);
    UUID spot = TestRows.touristSpot(jdbc, "Farol KPI", 10);

    assertThat(hubs.findHotelHubs())
        .contains(new HotelHub(hotelHub, CENTRO))
        .extracting(HotelHub::hubId)
        .doesNotContain(spot);
  }

  @Test
  void shouldListTheBikesInTheFleetDockedAtHotelHubsWithWhenTheyWereRegistered() {
    UUID hotelHub = TestRows.hotelHub(jdbc, "Centro KPI", TestRows.MARES_CENTRO);
    UUID spot = TestRows.touristSpot(jdbc, "Farol KPI", 10);
    UUID docked = TestRows.vehicle(jdbc, "EB-KPI3", "AVAILABLE", hotelHub, REGISTERED);
    UUID inRepair = TestRows.vehicle(jdbc, "EB-KPI4", "MAINTENANCE", hotelHub, REGISTERED);
    UUID deactivated = TestRows.vehicle(jdbc, "EB-KPI8", "MAINTENANCE", hotelHub, REGISTERED);
    jdbc.update("update vehicle set deactivated_by_operator = true where id = ?", deactivated);
    UUID retired = TestRows.vehicle(jdbc, "EB-KPI5", "RETIRED", hotelHub);
    UUID ridden = TestRows.vehicle(jdbc, "EB-KPI6", "IN_USE", null);
    UUID atSpot = TestRows.vehicle(jdbc, "EB-KPI7", "AVAILABLE", spot);

    assertThat(vehicles.findBikesAtHotelHubs())
        .contains(
            new HotelBike(docked, CENTRO, REGISTERED), new HotelBike(inRepair, CENTRO, REGISTERED))
        .extracting(HotelBike::vehicleId)
        .doesNotContain(deactivated, retired, ridden, atSpot);
  }
}
