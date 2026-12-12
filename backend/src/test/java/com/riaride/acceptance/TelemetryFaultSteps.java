package com.riaride.acceptance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.riaride.TestMosquitto;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-97 (a fault reported by a bike opens a maintenance ticket). The fault goes over
// MQTT as the simulator sends it, so the platform handles it asynchronously: the step that expects
// a ticket waits for it, and the steps that count tickets first publish a battery reading as a
// probe. The adapter handles messages in order, so once the probe's battery shows, every fault
// published before it has been handled. MaintenanceSteps removes the tickets around each scenario.
public class TelemetryFaultSteps {

  private static final Duration MQTT_DELIVERY = Duration.ofSeconds(10);
  private static final int PROBE_BATTERY = 79;

  private final JdbcTemplate jdbc;

  private String lastBike;
  private String lastFaultCode;

  public TelemetryFaultSteps(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @When("the simulator reports a {string} fault for bike {string}")
  public void theSimulatorReportsAFault(String faultCode, String code) {
    report(faultCode, code, UUID.randomUUID().toString());
  }

  @When("the simulator reports a {string} fault for bike {string} with message id {string}")
  public void theSimulatorReportsAFaultWithMessageId(
      String faultCode, String code, String messageId) {
    report(faultCode, code, messageId);
  }

  @When("the simulator reports the same fault again with message id {string}")
  public void theSimulatorReportsTheSameFaultAgain(String messageId) {
    report(lastFaultCode, lastBike, messageId);
  }

  @Then("a ticket for bike {string} is opened from telemetry, due 24 hours after it was opened")
  public void aTicketIsOpenedFromTelemetry(String code) {
    await()
        .atMost(MQTT_DELIVERY)
        .untilAsserted(() -> assertThat(count(code, "source = 'TELEMETRY'")).isPositive());
    var ticket =
        jdbc.queryForMap(
            """
            select t.opened_at, t.sla_due_at from maintenance_ticket t
            join vehicle v on v.id = t.vehicle_id
            where v.code = ? and t.source = 'TELEMETRY'
            """,
            code);
    var openedAt = ((Timestamp) ticket.get("opened_at")).toInstant();
    var dueAt = ((Timestamp) ticket.get("sla_due_at")).toInstant();
    assertThat(Duration.between(openedAt, dueAt)).isEqualTo(Duration.ofHours(24));
  }

  @Then("bike {string} has exactly one open ticket")
  public void bikeHasExactlyOneOpenTicket(String code) {
    awaitProbe(code);
    assertThat(count(code, "t.status = 'OPEN'")).isEqualTo(1);
  }

  @Then("bike {string} has exactly two open tickets")
  public void bikeHasExactlyTwoOpenTickets(String code) {
    awaitProbe(code);
    assertThat(count(code, "t.status = 'OPEN'")).isEqualTo(2);
  }

  private void report(String faultCode, String code, String messageId) {
    lastBike = code;
    lastFaultCode = faultCode;
    TestMosquitto.publishFault(code, messageId, faultCode);
  }

  private int count(String code, String condition) {
    return jdbc.queryForObject(
        "select count(*) from maintenance_ticket t join vehicle v on v.id = t.vehicle_id"
            + " where v.code = ? and "
            + condition,
        Integer.class,
        code);
  }

  private void awaitProbe(String code) {
    var hubId = jdbc.queryForObject("select hub_id from vehicle where code = ?", UUID.class, code);
    TestMosquitto.publishTelemetry(code, PROBE_BATTERY, Objects.toString(hubId, null));
    await()
        .atMost(MQTT_DELIVERY)
        .untilAsserted(() ->
            assertThat(
                    jdbc.queryForObject(
                        "select battery_pct from vehicle where code = ?", Integer.class, code))
                .isEqualTo(PROBE_BATTERY));
  }
}
