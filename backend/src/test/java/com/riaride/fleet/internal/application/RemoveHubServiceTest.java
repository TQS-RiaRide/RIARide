package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.HubRouteUsage;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): removing a hub (RIA-1149). Only a hub with no bikes docked and on no route
// is removed, and it is marked, not deleted, so the past trips keep it.
@ExtendWith(MockitoExtension.class)
class RemoveHubServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

  @Mock private HubRepository hubs;
  @Mock private VehicleRepository vehicles;
  @Mock private HubRouteUsage routes;

  private RemoveHubService service;
  private Hub hub;

  @BeforeEach
  void setUp() {
    service = new RemoveHubService(hubs, vehicles, routes, Clock.fixed(NOW, ZoneOffset.UTC));
    hub = Hub.register("Farol da Ria", HubKind.TOURIST_SPOT, null, 40.643, -8.748, 6);
  }

  private void givenTheHub() {
    when(hubs.findByIdForUpdate(hub.getId())).thenReturn(Optional.of(hub));
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRemoveAnEmptyHubOnNoRoute() {
    givenTheHub();

    service.remove(hub.getId());

    assertThat(hub.getRemovedAt()).isEqualTo(NOW);
  }

  @Requirement("RIA-1149")
  @Test
  void shouldKeepAHubWithABikeDocked() {
    givenTheHub();
    when(vehicles.countByHubId(hub.getId())).thenReturn(1L);

    assertThatThrownBy(() -> service.remove(hub.getId())).isInstanceOf(HubHasBikesException.class);
    assertThat(hub.getRemovedAt()).isNull();
  }

  @Requirement("RIA-1149")
  @Test
  void shouldKeepAHubOnASuggestedRoute() {
    givenTheHub();
    when(routes.isOnRoute(hub.getId())).thenReturn(true);

    assertThatThrownBy(() -> service.remove(hub.getId())).isInstanceOf(HubOnRouteException.class);
    assertThat(hub.getRemovedAt()).isNull();
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseAnUnknownHub() {
    var id = UUID.randomUUID();
    when(hubs.findByIdForUpdate(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.remove(id)).isInstanceOf(HubNotFoundException.class);
  }
}
