package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.HubOccupancyLevel;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the occupancy view of every hub keeps the hub list's order and adds the
// level and the free slots (RIA-120).
@Requirement("RIA-120")
@ExtendWith(MockitoExtension.class)
class HubOccupancyServiceTest {

  private static final UUID MARES_CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Mock private ListHubsService hubs;

  @InjectMocks private HubOccupancyService service;

  @Test
  void shouldListEveryHubWithItsOccupancyLevelInTheListsOrder() {
    var centro = Hub.register("Marés Centro", HubKind.HOTEL, MARES_CENTRO, 40.64, -8.65, 10);
    var miradouro = Hub.register("Miradouro", HubKind.TOURIST_SPOT, null, 40.64, -8.65, 10);
    when(hubs.list())
        .thenReturn(
            List.of(new ListedHub(centro, "Marés Centro", 10), new ListedHub(miradouro, null, 2)));

    var views = service.all();

    assertThat(views)
        .extracting(
            v -> v.hubId(),
            v -> v.name(),
            v -> v.hotelName(),
            v -> v.capacity(),
            v -> v.dockedBikes(),
            v -> v.level(),
            v -> v.freeSlots())
        .containsExactly(
            tuple(
                centro.getId(), "Marés Centro", "Marés Centro", 10, 10, HubOccupancyLevel.FULL, 0),
            tuple(miradouro.getId(), "Miradouro", null, 10, 2, HubOccupancyLevel.ALMOST_EMPTY, 8));
  }

  @Test
  void shouldGiveNoFreeSlotWhenMoreBikesThanCapacity() {
    var centro = Hub.register("Marés Centro", HubKind.HOTEL, MARES_CENTRO, 40.64, -8.65, 10);
    when(hubs.list()).thenReturn(List.of(new ListedHub(centro, "Marés Centro", 11)));

    var view = service.all().get(0);

    assertThat(view.freeSlots()).isZero();
    assertThat(view.level()).isEqualTo(HubOccupancyLevel.FULL);
  }
}
