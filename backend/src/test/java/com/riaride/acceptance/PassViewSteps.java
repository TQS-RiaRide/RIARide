package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;
import java.util.Map;

// Steps for RIA-117 (view my pass): the pass as the guest's dashboard reads it from the API. Times
// are local times in Vila Ria, as the scenarios state them.
public class PassViewSteps {

  private static final Map<String, String> PASS_TYPES =
      Map.of("1-day", "ONE_DAY", "3-day", "THREE_DAY", "stay", "STAY");

  private final ScenarioContext context;

  public PassViewSteps(ScenarioContext context) {
    this.context = context;
  }

  private static String passType(String name) {
    var passType = PASS_TYPES.get(name);
    assertThat(passType).as("pass type \"%s\"", name).isNotNull();
    return passType;
  }

  private String field(String name) {
    return context.lastResponse().jsonPath().getString(name);
  }

  @When("the guest opens their pass")
  public void theGuestOpensTheirPass() {
    context.setLastResponse(
        given().auth().oauth2(context.accessToken()).when().get("/api/v1/passes/current"));
  }

  @Then("the pass shown is an active {string} pass")
  public void thePassShownIsAnActivePass(String passType) {
    assertThat(field("passType")).isEqualTo(passType(passType));
    assertThat(field("status")).isEqualTo("ACTIVE");
  }

  @Then("the pass shown is a {string} pass that is not active yet")
  public void thePassShownIsAPassThatIsNotActiveYet(String passType) {
    assertThat(field("passType")).isEqualTo(passType(passType));
    assertThat(field("status")).isEqualTo("INACTIVE");
    assertThat(field("activatedAt")).isNull();
  }

  @Then("the pass shown ends at {string} in Vila Ria")
  public void thePassShownEndsAt(String time) {
    assertThat(Instant.parse(field("expiresAt"))).isEqualTo(PassEndSteps.inVilaRia(time));
  }

  @Then("the pass shown has no end time")
  public void thePassShownHasNoEndTime() {
    assertThat(field("expiresAt")).isNull();
  }

  // An unused pass can be used until the end of the stay (BR1, BR2).
  @Then("the pass shown can be used until {string} in Vila Ria")
  public void thePassShownCanBeUsedUntil(String time) {
    assertThat(Instant.parse(field("stayEndsAt"))).isEqualTo(PassEndSteps.inVilaRia(time));
  }
}
