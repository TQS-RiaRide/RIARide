package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.TestRows;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-1142 (a returning guest adds a new stay). The earlier stay and what the guest did
// during it are inserted directly: a stay that has already ended cannot be registered through the
// API.
public class ReturningGuestSteps {

  private static final String EARLIER_CODE = "EARL2345";

  private final ScenarioContext context;
  private final KeycloakTestUsers users;
  private final JdbcTemplate jdbc;
  private final GuestSignUpSteps stays;

  private UUID guestId;
  private String earlierStayId;

  public ReturningGuestSteps(
      ScenarioContext context, KeycloakTestUsers users, JdbcTemplate jdbc, GuestSignUpSteps stays) {
    this.context = context;
    this.users = users;
    this.jdbc = jdbc;
    this.stays = stays;
  }

  @Given("a guest {string} whose stay at {string} from {string} to {string} has ended is logged in")
  public void aGuestWhoseStayHasEndedIsLoggedIn(
      String fullName, String hotelName, String checkIn, String checkOut) {
    var token = users.logIn(fullName, "GUEST", null);
    var keycloakId = subjectOf(token);
    var stayId = UUID.randomUUID();
    jdbc.update(
        """
        insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
        select ?, id, ?, ?, ?::date, ?::date, 'ACTIVE' from hotel where name = ?
        """,
        stayId,
        fullName,
        EARLIER_CODE,
        checkIn,
        checkOut,
        hotelName);
    guestId = UUID.randomUUID();
    jdbc.update(
        "insert into guest (id, keycloak_id, stay_id, email, locale) values (?, ?, ?, ?, 'pt')",
        guestId,
        keycloakId,
        stayId,
        keycloakId + "@example.test");
    earlierStayId = stayId.toString();
    context.setAccessToken(token);
  }

  private static String subjectOf(String token) {
    var payload =
        new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
    var start = payload.indexOf("\"sub\":\"") + 7;
    return payload.substring(start, payload.indexOf('"', start));
  }

  // A closed pass of the earlier stay and one trip on it, ended the same day.
  @Given("the guest rode bike {string} for {int} h {int} min during their earlier stay")
  public void theGuestRodeDuringTheirEarlierStay(String code, int hours, int minutes) {
    var pass = TestRows.pass(jdbc, guestId, "CLOSED");
    var hub = TestRows.touristSpot(jdbc, "Farol da Barra", 10);
    var bike = TestRows.vehicle(jdbc, code, "AVAILABLE", hub);
    var startedAt = Instant.parse("2026-11-11T09:00:00Z");
    var endedAt = startedAt.plus(Duration.ofHours(hours).plusMinutes(minutes));
    TestRows.endedTrip(jdbc, pass, bike, hub, startedAt, endedAt);
  }

  @Given("another guest signed up with that stay code")
  public void anotherGuestSignedUpWithThatStayCode() {
    jdbc.update(
        """
        insert into guest (id, keycloak_id, stay_id, email, locale)
        values (?, ?, ?::uuid, 'tomas.ferreira@example.test', 'pt')
        """,
        UUID.randomUUID(),
        UUID.randomUUID().toString(),
        stays.stayId());
  }

  @Given("the guest's stay only ends on {string}")
  public void theGuestsStayOnlyEndsOn(String checkOut) {
    jdbc.update("update stay set check_out = ?::date where id = ?::uuid", checkOut, earlierStayId);
  }

  @When("the guest adds that stay to their account")
  public void theGuestAddsThatStay() {
    add(stays.stayCode());
  }

  @When("the guest adds the stay code {string} to their account")
  public void theGuestAddsTheStayCode(String code) {
    add(code);
  }

  private void add(String code) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(context.accessToken())
            .contentType(ContentType.JSON)
            .body(Map.of("stayCode", code))
            .when()
            .post("/api/v1/guests/me/stays"));
  }

  private String linkedStay() {
    return jdbc.queryForObject(
        "select stay_id::text from guest where id = ?", String.class, guestId);
  }

  @Then("the guest's account is linked to that stay")
  public void theAccountIsLinkedToThatStay() {
    assertThat(linkedStay()).isEqualTo(stays.stayId());
  }

  @Then("the guest's account is still linked to the earlier stay")
  public void theAccountIsStillLinkedToTheEarlierStay() {
    assertThat(linkedStay()).isEqualTo(earlierStayId);
  }

  @Then("the problem detail title is {string}")
  public void theProblemDetailTitleIs(String title) {
    assertThat(context.lastResponse().jsonPath().getString("title")).isEqualTo(title);
  }

  @Then("the guest still sees the trip with bike {string} and its overtime of {word} EUR")
  public void theGuestStillSeesTheTrip(String code, String euros) {
    var list = context.lastResponse().jsonPath();
    var prefix = "find { it.vehicleCode == '" + code + "' }";
    assertThat(list.getString(prefix + ".status")).isEqualTo("ENDED");
    assertThat(list.getInt(prefix + ".overtime.amountCents"))
        .isEqualTo(new BigDecimal(euros).movePointRight(2).intValueExact());
  }
}
