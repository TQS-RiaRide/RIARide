package com.riaride.acceptance;

import static com.riaride.acceptance.PassEndSteps.inVilaRia;
import static com.riaride.acceptance.PassSteps.passType;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;

// Steps for RIA-117 (see my pass): the guest's dashboard reads the open pass through the API.
// Times are local times in Vila Ria, as the scenarios state them (PassEndSteps.inVilaRia).
public class PassViewSteps {

  private final ScenarioContext context;

  public PassViewSteps(ScenarioContext context) {
    this.context = context;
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
