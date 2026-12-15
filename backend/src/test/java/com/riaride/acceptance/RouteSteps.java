package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-115 (create a suggested route), RIA-116 (view one) and RIA-1149 (edit and delete
// one). The hotel manager acts
// through the API with a token of their own, so the scenario's logged-in guest keeps theirs.
public class RouteSteps {

  private final ScenarioContext context;
  private final KeycloakTestUsers users;
  private final JdbcTemplate jdbc;

  public RouteSteps(ScenarioContext context, KeycloakTestUsers users, JdbcTemplate jdbc) {
    this.context = context;
    this.users = users;
    this.jdbc = jdbc;
  }

  @Given("a tourist spot hub {string}")
  public void aTouristSpotHub(String name) {
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, ?, 'TOURIST_SPOT', null, 40.6420, -8.6500, 8)
        on conflict (name) where removed_at is null do nothing
        """,
        UUID.randomUUID(),
        name);
  }

  private String managerOf(String hotelName) {
    var hotelId =
        jdbc.queryForObject("select id::text from hotel where name = ?", String.class, hotelName);
    return users.logIn("Gestor " + hotelName, "HOTEL_MANAGER", hotelId);
  }

  private static List<String> names(String hubs) {
    return Arrays.stream(hubs.split(",")).map(String::trim).toList();
  }

  private List<String> hubIds(String hubs) {
    return names(hubs).stream()
        .map(name ->
            jdbc.queryForObject("select id::text from hub where name = ?", String.class, name))
        .toList();
  }

  private Response publish(String hotelName, String route, String hubs) {
    return given()
        .auth()
        .oauth2(managerOf(hotelName))
        .contentType(ContentType.JSON)
        .body(Map.of("name", route, "hubIds", hubIds(hubs)))
        .when()
        .post("/api/v1/routes");
  }

  @When("the hotel manager of {string} publishes the route {string} through {string}")
  public void theHotelManagerPublishesTheRoute(String hotelName, String route, String hubs) {
    context.setLastResponse(publish(hotelName, route, hubs));
  }

  @Given("the hotel manager of {string} has published the route {string} through {string}")
  public void theHotelManagerHasPublishedTheRoute(String hotelName, String route, String hubs) {
    publish(hotelName, route, hubs).then().statusCode(201);
  }

  // As a guest sees it: the route list, then the route itself.
  @When("the guest opens the route {string}")
  public void theGuestOpensTheRoute(String route) {
    var id =
        given()
            .auth()
            .oauth2(context.accessToken())
            .when()
            .get("/api/v1/routes")
            .then()
            .statusCode(200)
            .extract()
            .jsonPath()
            .getString("find { it.name == '" + route + "' }.id");
    assertThat(id).as("route %s in the list", route).isNotNull();
    context.setLastResponse(
        given().auth().oauth2(context.accessToken()).when().get("/api/v1/routes/{id}", id));
  }

  @Then("the route {string} is published through {string}")
  public void theRouteIsPublishedThrough(String route, String hubs) {
    var published = context.lastResponse().jsonPath();
    assertThat(published.getString("name")).isEqualTo(route);
    assertThat(published.getList("stops.name", String.class)).isEqualTo(names(hubs));
    var stored =
        jdbc.queryForList(
            """
            select h.name from route_stop s
              join suggested_route r on r.id = s.route_id
              join hub h on h.id = s.hub_id
            where r.name = ? order by s.position
            """,
            String.class,
            route);
    assertThat(stored).isEqualTo(names(hubs));
  }

  private String routeId(String route) {
    return jdbc.queryForObject(
        "select id::text from suggested_route where name = ?", String.class, route);
  }

  @When("the hotel manager of {string} changes the route {string} into {string} through {string}")
  public void theHotelManagerChangesTheRoute(
      String hotelName, String route, String newName, String hubs) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(managerOf(hotelName))
            .contentType(ContentType.JSON)
            .body(Map.of("name", newName, "hubIds", hubIds(hubs)))
            .when()
            .put("/api/v1/routes/{id}", routeId(route)));
  }

  @When("the hotel manager of {string} deletes the route {string}")
  public void theHotelManagerDeletesTheRoute(String hotelName, String route) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(managerOf(hotelName))
            .when()
            .delete("/api/v1/routes/{id}", routeId(route)));
  }

  private io.restassured.path.json.JsonPath listedRoutes() {
    return given()
        .auth()
        .oauth2(managerOf("Marés Praia"))
        .when()
        .get("/api/v1/routes")
        .then()
        .statusCode(200)
        .extract()
        .jsonPath();
  }

  @Then("no route is listed")
  public void noRouteIsListed() {
    assertThat(listedRoutes().getList("name", String.class)).isEmpty();
  }

  @Then("the route {string} still goes through {string}")
  public void theRouteStillGoesThrough(String route, String hubs) {
    var routes = listedRoutes();
    assertThat(routes.getList("name", String.class)).containsExactly(route);
    assertThat(routes.getList("[0].stops.name", String.class)).isEqualTo(names(hubs));
  }

  @Then("no route is published")
  public void noRouteIsPublished() {
    assertThat(jdbc.queryForObject("select count(*) from suggested_route", Integer.class)).isZero();
  }

  @Then("the route goes through {string}")
  public void theRouteGoesThrough(String hubs) {
    assertThat(context.lastResponse().jsonPath().getList("stops.name", String.class))
        .isEqualTo(names(hubs));
  }

  @Then("the route has {int} bikes to book at its first hub")
  public void theRouteHasBikesToBookAtItsFirstHub(int bikes) {
    assertThat(context.lastResponse().jsonPath().getInt("bookableBikesAtStart")).isEqualTo(bikes);
  }
}
