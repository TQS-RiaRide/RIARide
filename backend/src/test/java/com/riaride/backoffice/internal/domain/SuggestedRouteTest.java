package com.riaride.backoffice.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// Unit test (Surefire): a suggested route (RIA-115), an ordered list of hubs that starts at a
// hotel's hub and comes back to the same hotel (Product Owner, 2 December): from 3 to 12 stops,
// never the same hub twice in a row, with a name of up to 80 characters.
class SuggestedRouteTest {

  private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");

  private static final RouteHub PRAIA_HUB = new RouteHub(UUID.randomUUID(), PRAIA);
  private static final RouteHub PRAIA_SECOND_HUB = new RouteHub(UUID.randomUUID(), PRAIA);
  private static final RouteHub CENTRO_HUB = new RouteHub(UUID.randomUUID(), CENTRO);
  private static final RouteHub HISTORIC = new RouteHub(UUID.randomUUID(), null);
  private static final RouteHub SALT_PANS = new RouteHub(UUID.randomUUID(), null);

  private static void assertRefused(
      String name, List<RouteHub> stops, String field, String reason) {
    assertThatThrownBy(() -> SuggestedRoute.publish(name, stops, NOW))
        .isInstanceOf(InvalidRouteException.class)
        .hasMessage(reason)
        .extracting("field")
        .isEqualTo(field);
  }

  @Requirement("RIA-115")
  @Test
  void shouldPublishARouteThatStartsAndEndsAtTheSameHotelAndKeepTheOrder() {
    var route =
        SuggestedRoute.publish(
            "Ria em família", List.of(PRAIA_HUB, HISTORIC, SALT_PANS, PRAIA_HUB), NOW);

    assertThat(route.getName()).isEqualTo("Ria em família");
    assertThat(route.getHotelId()).isEqualTo(PRAIA);
    assertThat(route.getPublishedAt()).isEqualTo(NOW);
    assertThat(route.getHubIds())
        .containsExactly(PRAIA_HUB.hubId(), HISTORIC.hubId(), SALT_PANS.hubId(), PRAIA_HUB.hubId());
  }

  // The same hotel, at another of its hubs.
  @Requirement("RIA-115")
  @Test
  void shouldAcceptARouteThatEndsAtAnotherHubOfTheSameHotel() {
    var route =
        SuggestedRoute.publish("Volta", List.of(PRAIA_HUB, HISTORIC, PRAIA_SECOND_HUB), NOW);

    assertThat(route.getHubIds()).hasSize(3);
  }

  @Requirement("RIA-115")
  @Test
  void shouldTrimTheName() {
    var route = SuggestedRoute.publish("  Volta  ", List.of(PRAIA_HUB, HISTORIC, PRAIA_HUB), NOW);

    assertThat(route.getName()).isEqualTo("Volta");
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseARouteThatDoesNotStartAtAHotel() {
    assertRefused(
        "Volta",
        List.of(HISTORIC, PRAIA_HUB, HISTORIC),
        "hubIds",
        "A route starts at a hotel's hub.");
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseARouteThatDoesNotEndAtAHotel() {
    assertRefused(
        "Volta",
        List.of(PRAIA_HUB, HISTORIC, SALT_PANS),
        "hubIds",
        "A route ends at the hotel it starts from.");
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseARouteThatEndsAtAnotherHotel() {
    assertRefused(
        "Volta",
        List.of(PRAIA_HUB, HISTORIC, CENTRO_HUB),
        "hubIds",
        "A route ends at the hotel it starts from.");
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseTheSameHubTwiceInARow() {
    assertRefused(
        "Volta",
        List.of(PRAIA_HUB, HISTORIC, HISTORIC, PRAIA_HUB),
        "hubIds",
        "Two stops in a row cannot be the same hub.");
  }

  // Boundaries: 2 and 13 stops are refused, 3 and 12 accepted.
  @Requirement("RIA-115")
  @ParameterizedTest
  @ValueSource(ints = {0, 1, 2, 13})
  void shouldRefuseFewerThan3OrMoreThan12Stops(int count) {
    assertRefused("Volta", stops(count), "hubIds", "A route has from 3 to 12 stops.");
  }

  @Requirement("RIA-115")
  @ParameterizedTest
  @ValueSource(ints = {3, 12})
  void shouldAcceptFrom3To12Stops(int count) {
    assertThat(SuggestedRoute.publish("Volta", stops(count), NOW).getHubIds()).hasSize(count);
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseNoStops() {
    assertRefused("Volta", null, "hubIds", "A route has from 3 to 12 stops.");
  }

  @Requirement("RIA-115")
  @ParameterizedTest
  @ValueSource(strings = {"", "   "})
  void shouldRefuseABlankName(String name) {
    assertRefused(
        name,
        List.of(PRAIA_HUB, HISTORIC, PRAIA_HUB),
        "name",
        "Give the route a name of up to 80 characters.");
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseNoName() {
    assertRefused(
        null,
        List.of(PRAIA_HUB, HISTORIC, PRAIA_HUB),
        "name",
        "Give the route a name of up to 80 characters.");
  }

  @Requirement("RIA-115")
  @Test
  void shouldAcceptANameOf80CharactersAndRefuse81() {
    var stops = List.of(PRAIA_HUB, HISTORIC, PRAIA_HUB);

    assertThat(SuggestedRoute.publish("a".repeat(80), stops, NOW).getName()).hasSize(80);
    assertRefused("a".repeat(81), stops, "name", "Give the route a name of up to 80 characters.");
  }

  // Hotel, then tourist spots alternating, then the hotel again.
  private static List<RouteHub> stops(int count) {
    var stops = new ArrayList<RouteHub>();
    for (var i = 0; i < count; i++) {
      if (i == 0 || i == count - 1) {
        stops.add(PRAIA_HUB);
      } else {
        stops.add(i % 2 == 0 ? HISTORIC : SALT_PANS);
      }
    }
    return stops;
  }
}
