package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.TestClock;
import com.riaride.maintenance.internal.application.SlaBreachJob;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-95 (SLA deadline breach alert). Time moves only when a step sets the TestClock, to
// a time counted from when the ticket was opened, so a close made earlier in the scenario does not
// shift it; the job then runs at once on that clock, as the application would on its schedule. The
// mark is read from the database and from the dashboard's list (GET /api/v1/tickets) as the
// operator. The ticket is opened, assigned and closed by TicketClosingSteps.
public class SlaDeadlineSteps {

  private final JdbcTemplate jdbc;
  private final KeycloakTestUsers users;
  private final TestClock clock;
  private final SlaBreachJob slaBreachJob;

  private String operatorToken;

  public SlaDeadlineSteps(
      JdbcTemplate jdbc, KeycloakTestUsers users, TestClock clock, SlaBreachJob slaBreachJob) {
    this.jdbc = jdbc;
    this.users = users;
    this.clock = clock;
    this.slaBreachJob = slaBreachJob;
  }

  // --- Given ---------------------------------------------------------------------------------

  @Given(
      "{int} hours and {int} minute(s) have passed since the ticket for bike {string} was opened")
  public void hoursAndMinutesHavePassed(int hours, int minutes, String code) {
    passedSinceOpening(code, Duration.ofHours(hours).plusMinutes(minutes));
  }

  @Given("exactly {int} hours have passed since the ticket for bike {string} was opened")
  public void exactlyHoursHavePassed(int hours, String code) {
    passedSinceOpening(code, Duration.ofHours(hours));
  }

  @Given("{int} hours have passed since the ticket for bike {string} was opened")
  public void hoursHavePassed(int hours, String code) {
    passedSinceOpening(code, Duration.ofHours(hours));
  }

  // --- When ----------------------------------------------------------------------------------

  @When("the job that checks the SLA deadlines runs")
  public void theJobRuns() {
    slaBreachJob.markOverdue();
  }

  // --- Then ----------------------------------------------------------------------------------

  @Then("the ticket for bike {string} is marked as out of SLA")
  public void theTicketIsMarkedAsOutOfSla(String code) {
    var ticket = ticketOf(code);
    assertThat(storedMark(ticket)).as("out_of_sla_at").isNotNull();
    assertThat(listedOutOfSla(ticket)).as("outOfSla on the dashboard").containsExactly(true);
  }

  @Then("the ticket for bike {string} is not marked as out of SLA")
  public void theTicketIsNotMarkedAsOutOfSla(String code) {
    var ticket = ticketOf(code);
    assertThat(storedMark(ticket)).as("out_of_sla_at").isNull();
    // A closed ticket is not on the dashboard's list; an open one is, without the mark.
    var open =
        "OPEN"
            .equals(
                jdbc.queryForObject(
                    "select status from maintenance_ticket where id = ?", String.class, ticket));
    if (open) {
      assertThat(listedOutOfSla(ticket)).as("outOfSla on the dashboard").containsExactly(false);
    } else {
      assertThat(listedOutOfSla(ticket)).as("closed, so not on the dashboard").isEmpty();
    }
  }

  // --- Helpers -------------------------------------------------------------------------------

  private void passedSinceOpening(String code, Duration elapsed) {
    var openedAt =
        jdbc.queryForObject(
                "select opened_at from maintenance_ticket where id = ?",
                Timestamp.class,
                ticketOf(code))
            .toInstant();
    var target = openedAt.plus(elapsed);
    var step = Duration.between(clock.instant(), target);
    assertThat(step.isNegative()).as("the clock never goes back").isFalse();
    clock.advance(step);
  }

  // The scenarios open one ticket per bike.
  private UUID ticketOf(String code) {
    return jdbc.queryForObject(
        """
        select t.id from maintenance_ticket t join vehicle v on v.id = t.vehicle_id
        where v.code = ?
        """,
        UUID.class,
        code);
  }

  private Instant storedMark(UUID ticket) {
    var mark =
        jdbc.queryForObject(
            "select out_of_sla_at from maintenance_ticket where id = ?", Timestamp.class, ticket);
    return mark == null ? null : mark.toInstant();
  }

  private List<Boolean> listedOutOfSla(UUID ticket) {
    return given()
        .auth()
        .oauth2(operatorToken())
        .when()
        .get("/api/v1/tickets")
        .then()
        .statusCode(200)
        .extract()
        .jsonPath()
        .getList("findAll { it.id == '" + ticket + "' }.outOfSla", Boolean.class);
  }

  private String operatorToken() {
    if (operatorToken == null) {
      operatorToken = users.logIn("Rui Operador", "OPERATOR", null);
    }
    return operatorToken;
  }
}
