package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.FixedClockConfiguration;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

// Steps for RIA-117 (see my pass): the guest's dashboard reads the open pass through the API.
// Times are local times in Vila Ria, as the scenarios state them.
public class PassViewSteps {

  private static final DateTimeFormatter VILA_RIA_TIME =
      DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.ENGLISH);

  private final ScenarioContext context;

  public PassViewSteps(ScenarioContext context) {
    this.context = context;
  }

  private static Instant inVilaRia(String time) {
    return LocalDateTime.parse(time, VILA_RIA_TIME)
        .atZone(FixedClockConfiguration.VILA_RIA)
        .toInstant();
  }

  private static String passType(String name) {
    return switch (name) {
      case "1-day" -> "ONE_DAY";
      case "3-day" -> "THREE_DAY";
      case "stay" -> "STAY";
      default -> throw new IllegalArgumentException("Unknown pass type " + name);
    };
  }

  @When("the guest opens their pass")
  public void theGuestOpensTheirPass() {
    context.setLastResponse(
        given().auth().oauth2(context.accessToken()).when().get("/api/v1/passes/current"));
  }

  // BR2: an active pass ends at its expiry, which is never past the end of the stay.
  @Then("the guest's {string} pass is active until {string} in Vila Ria")
  public void theGuestsPassIsActiveUntil(String type, String time) {
    var pass = context.lastResponse().jsonPath();
    assertThat(pass.getString("passType")).isEqualTo(passType(type));
    assertThat(pass.getString("status")).isEqualTo("ACTIVE");
    assertThat(pass.getString("activatedAt")).isNotNull();
    assertThat(Instant.parse(pass.getString("expiresAt"))).isEqualTo(inVilaRia(time));
  }

  // BR4: an unused pass has no activation or expiry yet; it can be used until the stay ends.
  @Then("the guest's {string} pass is not active, and the stay ends at {string} in Vila Ria")
  public void theGuestsPassIsNotActiveAndTheStayEndsAt(String type, String time) {
    var pass = context.lastResponse().jsonPath();
    assertThat(pass.getString("passType")).isEqualTo(passType(type));
    assertThat(pass.getString("status")).isEqualTo("INACTIVE");
    assertThat(pass.getString("activatedAt")).isNull();
    assertThat(pass.getString("expiresAt")).isNull();
    assertThat(Instant.parse(pass.getString("stayEndsAt"))).isEqualTo(inVilaRia(time));
  }
}
