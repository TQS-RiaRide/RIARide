package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

// Steps for RIA-120 (fleet dashboard): the operator reads the hubs' occupancy and the open
// tickets through GET /api/v1/fleet-dashboard. The hubs, bikes and tickets are set up by the
// steps of RIA-91, RIA-94 and RIA-95.
public class FleetDashboardSteps {

  private final ScenarioContext context;

  public FleetDashboardSteps(ScenarioContext context) {
    this.context = context;
  }

  @When("the operator opens the fleet dashboard")
  public void theOperatorOpensTheFleetDashboard() {
    openDashboard();
  }

  @When("the user opens the fleet dashboard")
  public void theUserOpensTheFleetDashboard() {
    openDashboard();
  }

  // BR10: a hub's occupancy is its docked bikes against its capacity.
  @Then("the dashboard shows hub {string} with {int} of {int} slots taken")
  public void theDashboardShowsHub(String name, int docked, int capacity) {
    List<Map<String, Object>> hubs = context.lastResponse().jsonPath().getList("hubs");
    var hub = hubs.stream().filter(h -> name.equals(h.get("name"))).findFirst();
    assertThat(hub).as("hub %s on the dashboard", name).isPresent();
    assertThat(hub.get().get("dockedBikes")).as("dockedBikes").isEqualTo(docked);
    assertThat(hub.get().get("capacity")).as("capacity").isEqualTo(capacity);
  }

  @Then("the dashboard lists exactly the open tickets for bikes {string}")
  public void theDashboardListsExactlyTheOpenTickets(String codes) {
    List<String> listed = context.lastResponse().jsonPath().getList("openTickets.vehicleCode");
    var expected = Arrays.stream(codes.split(",")).map(String::trim).toList();
    assertThat(listed).containsExactlyInAnyOrderElementsOf(expected);
  }

  @Then("the dashboard lists no open ticket")
  public void theDashboardListsNoOpenTicket() {
    List<Object> tickets = context.lastResponse().jsonPath().getList("openTickets");
    assertThat(tickets).isEmpty();
  }

  private void openDashboard() {
    context.setLastResponse(
        given().auth().oauth2(context.accessToken()).when().get("/api/v1/fleet-dashboard"));
  }
}
