package com.riaride.backoffice.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.backoffice.internal.domain.InvalidRouteException;
import com.riaride.backoffice.internal.domain.SuggestedRoute;
import com.riaride.backoffice.internal.persistence.SuggestedRouteRepository;
import com.riaride.fleet.HubInfo;
import com.riaride.fleet.HubLookup;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): publishing a suggested route (RIA-115). Every stop must be a hub of the
// network; a hotel manager publishes routes from their own hotel and an admin from any hotel
// (Product Owner, 2 December). The route's own rules are in SuggestedRouteTest.
@ExtendWith(MockitoExtension.class)
class PublishRouteServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");

  private static final HubInfo PRAIA_HUB = new HubInfo(UUID.randomUUID(), "Marés Praia", PRAIA, 3);
  private static final HubInfo HISTORIC =
      new HubInfo(UUID.randomUUID(), "Centro Histórico", null, 1);

  @Mock private SuggestedRouteRepository routes;

  @Mock private HubLookup hubs;

  private PublishRouteService service;

  @BeforeEach
  void setUp() {
    service = new PublishRouteService(routes, hubs, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private static PublishRouteCommand praiaRoute() {
    return new PublishRouteCommand(
        "Ria em família", List.of(PRAIA_HUB.id(), HISTORIC.id(), PRAIA_HUB.id()));
  }

  private void givenTheHubsExist() {
    when(hubs.findAndLock(anyCollection())).thenReturn(List.of(HISTORIC, PRAIA_HUB));
  }

  @Requirement("RIA-115")
  @Test
  void shouldPublishARouteFromTheManagersHotelWithItsStopsInOrder() {
    givenTheHubsExist();
    when(routes.save(any(SuggestedRoute.class))).thenAnswer(saved -> saved.getArgument(0));

    var route = service.publish(praiaRoute(), RoutePublisher.managerOf(PRAIA));

    assertThat(route.name()).isEqualTo("Ria em família");
    assertThat(route.hotelId()).isEqualTo(PRAIA);
    assertThat(route.publishedAt()).isEqualTo(NOW);
    assertThat(route.stops())
        .extracting(RouteStopView::name)
        .containsExactly("Marés Praia", "Centro Histórico", "Marés Praia");
    assertThat(route.bookableBikesAtStart()).isEqualTo(3);
  }

  @Requirement("RIA-115")
  @Test
  void shouldLetAnAdminPublishARouteFromAnyHotel() {
    givenTheHubsExist();
    when(routes.save(any(SuggestedRoute.class))).thenAnswer(saved -> saved.getArgument(0));

    assertThat(service.publish(praiaRoute(), RoutePublisher.admin()).hotelId()).isEqualTo(PRAIA);
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseARouteFromAnotherHotelThanTheManagers() {
    givenTheHubsExist();

    assertThatThrownBy(() -> service.publish(praiaRoute(), RoutePublisher.managerOf(CENTRO)))
        .isInstanceOf(RouteHotelNotManagedException.class);
    verify(routes, never()).save(any(SuggestedRoute.class));
  }

  // A manager whose token names no hotel manages none.
  @Requirement("RIA-115")
  @Test
  void shouldRefuseAManagerWithoutAHotel() {
    givenTheHubsExist();

    assertThatThrownBy(() -> service.publish(praiaRoute(), RoutePublisher.managerOf(null)))
        .isInstanceOf(RouteHotelNotManagedException.class);
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseAStopThatIsNotAHubOfTheNetwork() {
    when(hubs.findAndLock(anyCollection())).thenReturn(List.of(PRAIA_HUB));

    assertThatThrownBy(() -> service.publish(praiaRoute(), RoutePublisher.admin()))
        .isInstanceOf(InvalidRouteException.class)
        .hasMessage("Every stop must be a hub of the network.")
        .extracting("field")
        .isEqualTo("hubIds");
    verify(routes, never()).save(any(SuggestedRoute.class));
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseARouteThatBreaksItsRulesBeforeCheckingTheHotel() {
    when(hubs.findAndLock(anyCollection())).thenReturn(List.of(HISTORIC, PRAIA_HUB));
    var command = new PublishRouteCommand("Volta", List.of(PRAIA_HUB.id(), HISTORIC.id()));

    assertThatThrownBy(() -> service.publish(command, RoutePublisher.managerOf(CENTRO)))
        .isInstanceOf(InvalidRouteException.class);
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseNoStopsWithoutLookingUpHubs() {
    assertThatThrownBy(
            () -> service.publish(new PublishRouteCommand("Volta", null), RoutePublisher.admin()))
        .isInstanceOf(InvalidRouteException.class)
        .hasMessage("A route has from 3 to 12 stops.");
  }
}
