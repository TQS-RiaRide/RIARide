package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.FixedClockConfiguration;
import com.riaride.TestRows;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-122 (service KPIs). Bikes, trips and tickets are inserted with plain SQL, as they
// happened in a month the clock has already left; FleetSteps, TripSteps and MaintenanceSteps
// remove them around each scenario. Months are written as "November 2026", times in Vila Ria.
public class KpiSteps {

  private static final DateTimeFormatter MONTH =
      DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

  // The JSON field and the unit the scenarios write after each value.
  private static final Map<String, String> FIELDS =
      Map.of(
          "utilization", "utilizationPct",
          "availability against the SLA", "availabilityPct",
          "trips per day", "tripsPerDay",
          "average time to repair", "avgHoursToRepair");

  private final ScenarioContext context;
  private final JdbcTemplate jdbc;
  private UUID passId;
  private UUID rider;
  private int vehicles;

  public KpiSteps(ScenarioContext context, JdbcTemplate jdbc) {
    this.context = context;
    this.jdbc = jdbc;
  }

  private static YearMonth month(String name, int year) {
    return YearMonth.parse(name + " " + year, MONTH);
  }

  private static Instant startOf(YearMonth month) {
    return month.atDay(1).atStartOfDay(FixedClockConfiguration.VILA_RIA).toInstant();
  }

  private UUID hubId(String hubName) {
    return jdbc.queryForObject("select id from hub where name = ?", UUID.class, hubName);
  }

  private String nextCode() {
    vehicles++;
    return "KPI-" + vehicles;
  }

  // One guest and pass ride every trip; the bike being ridden has no hub, so it counts for no
  // hotel's fleet.
  private void ensureRider() {
    if (passId == null) {
      var guestId = TestRows.guest(jdbc, "KPIBDD22", "kpi.rider@example.test");
      passId = TestRows.pass(jdbc, guestId, "INACTIVE");
      rider = TestRows.vehicle(jdbc, nextCode(), "IN_USE", null);
    }
  }

  private void tripStartedAt(UUID hubId, Instant startedAt, Duration length) {
    ensureRider();
    TestRows.endedTrip(jdbc, passId, rider, hubId, startedAt, startedAt.plus(length));
  }

  @Given("hub {string} had {int} bikes in the fleet for the whole of {word} {int}")
  public void hubHadBikesInTheFleet(String hubName, int bikes, String monthName, int year) {
    var registeredAt = startOf(month(monthName, year)).minus(Duration.ofDays(1));
    var hubId = hubId(hubName);
    for (int i = 0; i < bikes; i++) {
      TestRows.vehicle(jdbc, nextCode(), "AVAILABLE", hubId, registeredAt);
    }
  }

  // The trips start one after the other, every few hours from the first day of the month.
  @Given("{int} trips of {int} hour(s) started at hub {string} in {word} {int}")
  public void tripsStartedAtHubIn(
      int trips, int hours, String hubName, String monthName, int year) {
    var month = month(monthName, year);
    var hubId = hubId(hubName);
    var spacing = Duration.ofHours(month.lengthOfMonth() * 24L).dividedBy(trips + 1L);
    var first = startOf(month).plus(Duration.ofMinutes(30));
    for (int i = 0; i < trips; i++) {
      tripStartedAt(hubId, first.plus(spacing.multipliedBy(i)), Duration.ofHours(hours));
    }
  }

  @Given("a trip of {int} hours started at hub {string} at {string}")
  public void aTripStartedAtHubAt(int hours, String hubName, String time) {
    tripStartedAt(hubId(hubName), PassEndSteps.inVilaRia(time), Duration.ofHours(hours));
  }

  // Each ticket is for a bike docked at the hub; its deadline is 24 hours after it opened.
  @Given("these tickets for bikes of hub {string} were closed in {word} {int}:")
  public void theseTicketsWereClosed(
      String hubName, String monthName, int year, DataTable tickets) {
    var month = month(monthName, year);
    var bike =
        jdbc.queryForObject(
            "select id from vehicle where hub_id = ? order by code limit 1",
            UUID.class,
            hubId(hubName));
    for (Map<String, String> ticket : tickets.asMaps()) {
      var closed = PassEndSteps.inVilaRia(ticket.get("closed"));
      // The step names the month: a row closed outside it would test another month's KPIs.
      assertThat(closed)
          .as("ticket closed at %s, in %s", ticket.get("closed"), month)
          .isAfterOrEqualTo(startOf(month))
          .isBefore(startOf(month.plusMonths(1)));
      TestRows.ticket(jdbc, bike, PassEndSteps.inVilaRia(ticket.get("opened")), closed);
    }
  }

  @When("the manager opens the service KPIs")
  public void theManagerOpensTheServiceKpis() {
    openTheServiceKpis();
  }

  @When("the manager opens the service KPIs of {word} {int}")
  public void theManagerOpensTheServiceKpisOf(String monthName, int year) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(context.accessToken())
            .queryParam("month", month(monthName, year).toString())
            .when()
            .get("/api/v1/kpis"));
  }

  @When("the user opens the service KPIs")
  public void theUserOpensTheServiceKpis() {
    openTheServiceKpis();
  }

  private void openTheServiceKpis() {
    context.setLastResponse(
        given().auth().oauth2(context.accessToken()).when().get("/api/v1/kpis"));
  }

  private Map<String, Object> kpisOf(String hotelName, String monthName, int year) {
    var body = context.lastResponse().jsonPath();
    assertThat(body.getString("month")).isEqualTo(month(monthName, year).toString());
    List<Map<String, Object>> hotels = body.getList("hotels");
    assertThat(hotels).extracting(hotel -> hotel.get("hotelName")).containsExactly(hotelName);
    return hotels.getFirst();
  }

  // Values as the scenario writes them: "10.0 %", "2.4" or "10.5 h".
  @Then("the KPIs of {string} for {word} {int} are:")
  public void theKpisAre(String hotelName, String monthName, int year, Map<String, String> kpis) {
    var hotel = kpisOf(hotelName, monthName, year);
    kpis.forEach((name, expected) -> {
      var field = FIELDS.get(name);
      assertThat(field).as("a KPI called %s", name).isNotNull();
      var number = new BigDecimal(expected.replace("%", "").replace("h", "").trim());
      assertThat(new BigDecimal(hotel.get(field).toString())).as(name).isEqualByComparingTo(number);
    });
  }

  @Then("the KPIs of {string} for {word} {int} count {int} trip(s)")
  public void theKpisCountTrips(String hotelName, String monthName, int year, int trips) {
    assertThat(kpisOf(hotelName, monthName, year).get("trips")).isEqualTo(trips);
  }
}
