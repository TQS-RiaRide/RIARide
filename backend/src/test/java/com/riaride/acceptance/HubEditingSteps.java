package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-1149 (rename, move and remove a hub).
public class HubEditingSteps {

  private final ScenarioContext context;
  private final JdbcTemplate jdbc;

  public HubEditingSteps(ScenarioContext context, JdbcTemplate jdbc) {
    this.context = context;
    this.jdbc = jdbc;
  }

  private String hubId(String name) {
    return jdbc.queryForObject("select id::text from hub where name = ?", String.class, name);
  }

  @When("the user changes hub {string} to {string} at {double}, {double}")
  public void theUserChangesTheHub(String name, String newName, double latitude, double longitude) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(context.accessToken())
            .contentType(ContentType.JSON)
            .body(Map.of("name", newName, "latitude", latitude, "longitude", longitude))
            .when()
            .put("/api/v1/hubs/{id}", hubId(name)));
  }

  @When("the user removes hub {string}")
  public void theUserRemovesTheHub(String name) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(context.accessToken())
            .when()
            .delete("/api/v1/hubs/{id}", hubId(name)));
  }

  private List<Map<String, Object>> listedHubs() {
    return given()
        .auth()
        .oauth2(context.accessToken())
        .when()
        .get("/api/v1/hubs")
        .then()
        .statusCode(200)
        .extract()
        .jsonPath()
        .getList("$");
  }

  @Then("the hub list shows {string} at {double}, {double}")
  public void theHubListShowsAt(String name, double latitude, double longitude) {
    assertThat(listedHubs())
        .filteredOn(hub -> name.equals(hub.get("name")))
        .singleElement()
        .satisfies(hub -> {
          // REST Assured reads JSON numbers as floats.
          assertThat(((Number) hub.get("latitude")).doubleValue())
              .isCloseTo(latitude, within(1e-4));
          assertThat(((Number) hub.get("longitude")).doubleValue())
              .isCloseTo(longitude, within(1e-4));
        });
  }

  @Then("the hub list does not show {string}")
  public void theHubListDoesNotShow(String name) {
    assertThat(listedHubs()).noneMatch(hub -> name.equals(hub.get("name")));
  }

  @Then("the hub list still shows {string}")
  public void theHubListStillShows(String name) {
    assertThat(listedHubs()).anyMatch(hub -> name.equals(hub.get("name")));
  }
}
