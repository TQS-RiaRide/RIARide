package com.riaride.backoffice.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.backoffice.internal.domain.InvalidRouteException;
import com.riaride.backoffice.internal.domain.RouteHub;
import com.riaride.backoffice.internal.domain.SuggestedRoute;
import com.riaride.backoffice.internal.persistence.SuggestedRouteRepository;
import com.riaride.fleet.HubInfo;
import com.riaride.fleet.HubLookup;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): editing and deleting a suggested route (RIA-1149). A hotel manager changes
// the routes of their hotel and cannot move one to another hotel; an admin, any route.
@ExtendWith(MockitoExtension.class)
class ChangeRouteServiceTest {

  private static final Instant PUBLISHED = Instant.parse("2026-12-02T10:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");

  private static final HubInfo PRAIA_HUB = new HubInfo(UUID.randomUUID(), "Marés Praia", PRAIA, 3);
  private static final HubInfo CENTRO_HUB =
      new HubInfo(UUID.randomUUID(), "Marés Centro", CENTRO, 0);
  private static final HubInfo HISTORIC =
      new HubInfo(UUID.randomUUID(), "Centro Histórico", null, 1);

  @Mock private SuggestedRouteRepository routes;
  @Mock private HubLookup hubs;

  private ChangeRouteService service;
  private SuggestedRoute route;

  @BeforeEach
  void setUp() {
    service = new ChangeRouteService(routes, hubs, Clock.fixed(NOW, ZoneOffset.UTC));
    var praia = new RouteHub(PRAIA_HUB.id(), PRAIA);
    route =
        SuggestedRoute.publish(
            "Ria em família", List.of(praia, new RouteHub(HISTORIC.id(), null), praia), PUBLISHED);
  }

  private void givenTheRoute() {
    when(routes.findByIdForUpdate(route.getId())).thenReturn(Optional.of(route));
  }

  private static PublishRouteCommand through(String name, HubInfo... stops) {
    return new PublishRouteCommand(name, Arrays.stream(stops).map(HubInfo::id).toList());
  }

  @Requirement("RIA-1149")
  @Test
  void shouldChangeTheNameAndStopsKeepingThePublicationTime() {
    givenTheRoute();
    when(hubs.findAndLock(anyCollection())).thenReturn(List.of(PRAIA_HUB, HISTORIC));

    var changed =
        service.change(
            route.getId(),
            through("Volta", PRAIA_HUB, HISTORIC, PRAIA_HUB),
            RoutePublisher.managerOf(PRAIA));

    assertThat(changed.name()).isEqualTo("Volta");
    assertThat(changed.publishedAt()).isEqualTo(PUBLISHED);
    assertThat(changed.stops()).extracting(RouteStopView::name).hasSize(3);
    assertThat(route.getName()).isEqualTo("Volta");
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseToChangeAnotherHotelsRouteBeforeReadingTheNewStops() {
    givenTheRoute();

    assertThatThrownBy(() ->
            service.change(route.getId(), through("", PRAIA_HUB), RoutePublisher.managerOf(CENTRO)))
        .isInstanceOf(RouteHotelNotManagedException.class);
    verifyNoInteractions(hubs);
    assertThat(route.getName()).isEqualTo("Ria em família");
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseAManagerMovingTheirRouteToAnotherHotel() {
    givenTheRoute();
    when(hubs.findAndLock(anyCollection())).thenReturn(List.of(CENTRO_HUB, HISTORIC));

    assertThatThrownBy(() ->
            service.change(
                route.getId(),
                through("Volta", CENTRO_HUB, HISTORIC, CENTRO_HUB),
                RoutePublisher.managerOf(PRAIA)))
        .isInstanceOf(RouteHotelNotManagedException.class);
    assertThat(route.getHotelId()).isEqualTo(PRAIA);
  }

  @Requirement("RIA-1149")
  @Test
  void shouldKeepTheRouteWhenTheNewStopsBreakARule() {
    givenTheRoute();
    when(hubs.findAndLock(anyCollection())).thenReturn(List.of(PRAIA_HUB, HISTORIC));

    assertThatThrownBy(() ->
            service.change(
                route.getId(), through("Volta", PRAIA_HUB, HISTORIC), RoutePublisher.admin()))
        .isInstanceOf(InvalidRouteException.class);
    assertThat(route.getHubIds()).hasSize(3);
    assertThat(route.getName()).isEqualTo("Ria em família");
  }

  @Requirement("RIA-1149")
  @Test
  void shouldDeleteARouteOfTheManagersHotel() {
    givenTheRoute();

    service.remove(route.getId(), RoutePublisher.managerOf(PRAIA));

    assertThat(route.getRemovedAt()).isEqualTo(NOW);
  }

  @Requirement("RIA-1149")
  @Test
  void shouldNotDeleteAnotherHotelsRoute() {
    givenTheRoute();

    assertThatThrownBy(() -> service.remove(route.getId(), RoutePublisher.managerOf(CENTRO)))
        .isInstanceOf(RouteHotelNotManagedException.class);
    assertThat(route.getRemovedAt()).isNull();
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseAnUnknownRoute() {
    var id = UUID.randomUUID();
    when(routes.findByIdForUpdate(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.remove(id, RoutePublisher.admin()))
        .isInstanceOf(RouteNotFoundException.class);
  }
}
