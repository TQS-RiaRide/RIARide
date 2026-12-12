package com.riaride.backoffice.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.backoffice.internal.domain.RouteHub;
import com.riaride.backoffice.internal.domain.SuggestedRoute;
import com.riaride.backoffice.internal.persistence.SuggestedRouteRepository;
import com.riaride.fleet.HubInfo;
import com.riaride.fleet.HubLookup;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): reading the suggested routes (RIA-116). A route shows its hubs in order
// and the bikes a guest can book at its first hub, as the fleet counts them (BR12). A guest sees
// every route, those from the hotel of their stay first (Product Owner, 2 December), then by name.
@ExtendWith(MockitoExtension.class)
class RouteQueryServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");

  private static final HubInfo PRAIA_HUB = new HubInfo(UUID.randomUUID(), "Marés Praia", PRAIA, 2);
  private static final HubInfo CENTRO_HUB =
      new HubInfo(UUID.randomUUID(), "Marés Centro", CENTRO, 5);
  private static final HubInfo HISTORIC =
      new HubInfo(UUID.randomUUID(), "Centro Histórico", null, 4);

  @Mock private SuggestedRouteRepository routes;

  @Mock private HubLookup hubs;

  private RouteQueryService service;

  private final SuggestedRoute fromPraia = route("Salinas ao pôr do sol", PRAIA_HUB);
  private final SuggestedRoute fromCentro = route("Arte Nova", CENTRO_HUB);
  private final SuggestedRoute alsoFromCentro = route("Canais", CENTRO_HUB);

  @BeforeEach
  void setUp() {
    service = new RouteQueryService(routes, hubs);
  }

  private static SuggestedRoute route(String name, HubInfo hotel) {
    var start = new RouteHub(hotel.id(), hotel.hotelId());
    var historic = new RouteHub(HISTORIC.id(), null);
    return SuggestedRoute.publish(name, List.of(start, historic, start), NOW);
  }

  private void givenTheRoutes() {
    when(routes.findAll()).thenReturn(List.of(fromPraia, alsoFromCentro, fromCentro));
    when(hubs.find(anyCollection())).thenReturn(List.of(PRAIA_HUB, CENTRO_HUB, HISTORIC));
  }

  @Requirement("RIA-116")
  @Test
  void shouldListTheRoutesFromTheGuestsHotelFirstThenByName() {
    givenTheRoutes();

    assertThat(service.routes(PRAIA))
        .extracting(RouteView::name)
        .containsExactly("Salinas ao pôr do sol", "Arte Nova", "Canais");
  }

  @Requirement("RIA-116")
  @Test
  void shouldListTheRoutesByNameWithoutAHotelToPutFirst() {
    givenTheRoutes();

    assertThat(service.routes(null))
        .extracting(RouteView::name)
        .containsExactly("Arte Nova", "Canais", "Salinas ao pôr do sol");
  }

  @Requirement("RIA-116")
  @Test
  void shouldShowTheHubsInOrderAndTheBikesToBookAtTheFirstHub() {
    when(routes.findById(fromCentro.getId())).thenReturn(Optional.of(fromCentro));
    when(hubs.find(anyCollection())).thenReturn(List.of(HISTORIC, CENTRO_HUB));

    var route = service.route(fromCentro.getId());

    assertThat(route.stops())
        .extracting(RouteStopView::name)
        .containsExactly("Marés Centro", "Centro Histórico", "Marés Centro");
    assertThat(route.bookableBikesAtStart()).isEqualTo(5);
  }

  @Requirement("RIA-116")
  @Test
  void shouldReportARouteThatDoesNotExist() {
    var id = UUID.randomUUID();
    when(routes.findById(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.route(id)).isInstanceOf(RouteNotFoundException.class);
  }

  @Requirement("RIA-116")
  @Test
  void shouldListNoRoutesWhenNoneIsPublished() {
    when(routes.findAll()).thenReturn(List.of());

    assertThat(service.routes(PRAIA)).isEmpty();
  }
}
