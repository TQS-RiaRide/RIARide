package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-1147 (early check-out and cancellation of a stay).
public class StayChangeSteps {

  private final ScenarioContext context;
  private final KeycloakTestUsers users;
  private final JdbcTemplate jdbc;

  public StayChangeSteps(ScenarioContext context, KeycloakTestUsers users, JdbcTemplate jdbc) {
    this.context = context;
    this.users = users;
    this.jdbc = jdbc;
  }

  private String stayIdOf(String guestName) {
    return jdbc.queryForObject(
        "select id::text from stay where guest_name = ?", String.class, guestName);
  }

  private void change(String guestName, String action) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(context.accessToken())
            .when()
            .post("/api/v1/stays/{id}/" + action, stayIdOf(guestName)));
  }

  @When("they check {string} out early")
  public void theyCheckOutEarly(String guestName) {
    change(guestName, "check-out");
  }

  @When("they cancel the stay of {string}")
  public void theyCancelTheStayOf(String guestName) {
    change(guestName, "cancel");
  }

  @When("^they try to (check out|cancel) the stay of \"([^\"]*)\"$")
  public void theyTryToChangeTheStay(String action, String guestName) {
    change(guestName, action.replace(' ', '-'));
  }

  // The manager acts while the guest stays logged in: the guest's token is put back afterwards.
  @Given("the hotel manager of {string} checks {string} out early")
  public void theManagerChecksOutEarly(String hotelName, String guestName) {
    var hotelId =
        jdbc.queryForObject("select id::text from hotel where name = ?", String.class, hotelName);
    final var guestToken = context.accessToken();
    context.setAccessToken(users.logIn("Gestor " + hotelName, "HOTEL_MANAGER", hotelId));
    change(guestName, "check-out");
    assertThat(context.lastResponse().statusCode()).isEqualTo(200);
    context.setAccessToken(guestToken);
  }

  // A pass bought before the check-in day, as the API allowed until BR1 was tightened (RIA-1141).
  @Given(
      "a guest {string} with a stay at {string} from {string} to {string} has bought "
          + "a {string} pass")
  public void aGuestWithAFutureStayHasBoughtAPass(
      String guestName, String hotelName, String checkIn, String checkOut, String passType) {
    var stayId = UUID.randomUUID().toString();
    var guestId = UUID.randomUUID().toString();
    jdbc.update(
        """
        insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
        select ?::uuid, id, ?, 'FUTR2345', ?::date, ?::date, 'ACTIVE' from hotel where name = ?
        """,
        stayId,
        guestName,
        checkIn,
        checkOut,
        hotelName);
    jdbc.update(
        """
        insert into guest (id, keycloak_id, stay_id, email, locale)
        values (?::uuid, ?, ?::uuid, ?, 'pt')
        """,
        guestId,
        guestId,
        stayId,
        guestId + "@example.test");
    jdbc.update(
        """
        insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents,
          deposit_status, stay_ends_at)
        select ?::uuid, ?::uuid, pass_type, 'INACTIVE', price_cents, deposit_cents, 'HELD',
               (?::date + 1)::timestamp at time zone 'Europe/Lisbon'
        from pass_price where pass_type = ?
        """,
        UUID.randomUUID().toString(),
        guestId,
        checkOut,
        PassSteps.passType(passType));
  }

  @Then("the pass of {string} ends with the stay at {string} in Vila Ria")
  public void thePassEndsWithTheStayAt(String guestName, String time) {
    var endsAt =
        jdbc.queryForObject(
            "select p.stay_ends_at from pass p join guest g on g.id = p.guest_id "
                + "where g.stay_id = ?::uuid",
            Timestamp.class,
            stayIdOf(guestName));
    assertThat(endsAt.toInstant()).isEqualTo(PassEndSteps.inVilaRia(time));
  }

  @Then("the stay of {string} is still {string}")
  public void theStayIsStill(String guestName, String status) {
    assertThat(
            jdbc.queryForObject(
                "select status from stay where guest_name = ?", String.class, guestName))
        .isEqualTo(status);
  }

  @Then("the stay of {string} still checks out on {string}")
  public void theStayStillChecksOutOn(String guestName, String checkOut) {
    assertThat(
            jdbc.queryForObject(
                "select check_out::text from stay where guest_name = ?", String.class, guestName))
        .isEqualTo(checkOut);
  }
}
