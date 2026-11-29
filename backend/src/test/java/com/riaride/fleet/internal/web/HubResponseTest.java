package com.riaride.fleet.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.internal.application.ListedHub;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Unit test: the free slots of a listed hub (RIA-107). A hotel can lower a hub's capacity below the
// bikes docked there (RIA-96), and the hub then has no free slot, never a negative number.
class HubResponseTest {

  @Requirement("RIA-107")
  @ParameterizedTest(name = "capacity {0}, {1} docked: {2} free slots")
  @CsvSource({"10, 3, 7", "10, 9, 1", "10, 10, 0", "10, 11, 0", "2, 5, 0"})
  void shouldNeverListANegativeNumberOfFreeSlots(int capacity, long docked, int freeSlots) {
    var hub = Hub.register("Miradouro da Ria", HubKind.TOURIST_SPOT, null, 40.64, -8.65, capacity);

    var response = HubResponse.from(new ListedHub(hub, null, docked));

    assertThat(response.dockedBikes()).isEqualTo((int) docked);
    assertThat(response.freeSlots()).isEqualTo(freeSlots);
  }
}
