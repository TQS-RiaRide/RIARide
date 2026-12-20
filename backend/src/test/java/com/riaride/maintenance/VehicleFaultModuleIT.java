package com.riaride.maintenance;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.telemetry.VehicleCommands;
import com.riaride.telemetry.VehicleFaultDetected;
import com.riaride.telemetry.VehicleRegistrations;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// Module integration test (RIA-97): the maintenance module opens one ticket when the telemetry
// module's VehicleFaultDetected event is published, with PostgreSQL in Testcontainers and the
// fleet module bootstrapped as its direct dependency. No MQTT is involved.
@ApplicationModuleTest(mode = BootstrapMode.DIRECT_DEPENDENCIES)
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class VehicleFaultModuleIT {

  private static final String BIKE = "EB-971";

  @Autowired private JdbcTemplate jdbc;

  // The port fleet announces bikes through (RIA-1143); telemetry is not bootstrapped here.
  @MockitoBean private VehicleRegistrations registrations;

  // The port fleet sends a bike locked at another hub back to its own through (RIA-1135).
  @MockitoBean private VehicleCommands commands;

  private UUID hub;

  @BeforeEach
  void anAvailableBike() {
    hub = TestRows.touristSpot(jdbc, "Cais da Fonte Nova", 4);
    TestRows.vehicle(jdbc, BIKE, "AVAILABLE", hub);
  }

  @AfterEach
  void cleanUp() {
    jdbc.update(
        "delete from maintenance_ticket where vehicle_id"
            + " in (select id from vehicle where code = ?)",
        BIKE);
    jdbc.update("delete from vehicle where code = ?", BIKE);
    jdbc.update("delete from hub where id = ?", hub);
  }

  @Requirement("RIA-97")
  @Test
  void shouldOpenTicketFromVehicleFaultDetected(Scenario scenario) {
    var messageId = UUID.randomUUID();

    scenario
        .publish(fault(messageId))
        .andWaitForStateChange(() -> tickets(messageId), count -> count == 1)
        .andVerify(count -> {
          assertThat(count).isEqualTo(1);
          var ticket =
              jdbc.queryForMap(
                  "select source, opened_at, sla_due_at from maintenance_ticket"
                      + " where fault_message_id = ?",
                  messageId);
          assertThat(ticket.get("source")).isEqualTo("TELEMETRY");
          var openedAt = ((Timestamp) ticket.get("opened_at")).toInstant();
          var dueAt = ((Timestamp) ticket.get("sla_due_at")).toInstant();
          assertThat(dueAt).isEqualTo(openedAt.plusSeconds(24 * 3600));
          assertThat(
                  jdbc.queryForObject(
                      "select status from vehicle where code = ?", String.class, BIKE))
              .isEqualTo("MAINTENANCE");
        });
  }

  @Requirement("RIA-97")
  @Test
  void shouldIgnoreRepeatedVehicleFaultDetected(Scenario scenario) {
    var messageId = UUID.randomUUID();
    scenario
        .publish(fault(messageId))
        .andWaitForStateChange(() -> tickets(messageId), count -> count == 1)
        .andVerify(count -> assertThat(count).isEqualTo(1));

    // The listener is synchronous, so the state is final when publish returns.
    scenario
        .publish(fault(messageId))
        .andWaitForStateChange(() -> tickets(messageId))
        .andVerify(count -> assertThat(count).isEqualTo(1));
  }

  private VehicleFaultDetected fault(UUID messageId) {
    return new VehicleFaultDetected(
        BIKE, messageId, Instant.now(), "BRAKES", "Reported by the test simulator");
  }

  private Integer tickets(UUID messageId) {
    return jdbc.queryForObject(
        "select count(*) from maintenance_ticket where fault_message_id = ?",
        Integer.class,
        messageId);
  }
}
