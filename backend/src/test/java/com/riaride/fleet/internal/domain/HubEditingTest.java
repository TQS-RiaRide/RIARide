package com.riaride.fleet.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Unit test (Surefire): renaming, moving and removing a hub (RIA-1149). The new name and position
// follow the rules of registration (HubTest).
class HubEditingTest {

  private static Hub hub() {
    return Hub.register("Centro Histórico", HubKind.TOURIST_SPOT, null, 40.6412, -8.6538, 8);
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRenameAndMoveTheHubKeepingItsCapacity() {
    var hub = hub();

    hub.revise("  Praça da Ria ", 40.65, -8.66);

    assertThat(hub.getName()).isEqualTo("Praça da Ria");
    assertThat(hub.getLatitude()).isEqualTo(40.65);
    assertThat(hub.getLongitude()).isEqualTo(-8.66);
    assertThat(hub.getCapacity()).isEqualTo(8);
  }

  @Requirement("RIA-1149")
  @ParameterizedTest
  @CsvSource({
    "'   ', 40.65, -8.66, name",
    "Praça, 90.01, -8.66, latitude",
    "Praça, 40.65, -180.01, longitude"
  })
  void shouldRefuseAnInvalidChangeAndKeepTheHubAsItWas(
      String name, double latitude, double longitude, String field) {
    var hub = hub();

    assertThatThrownBy(() -> hub.revise(name, latitude, longitude))
        .isInstanceOfSatisfying(
            InvalidHubException.class, invalid -> assertThat(invalid.getField()).isEqualTo(field));
    assertThat(hub.getName()).isEqualTo("Centro Histórico");
    assertThat(hub.getLatitude()).isEqualTo(40.6412);
    assertThat(hub.getLongitude()).isEqualTo(-8.6538);
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRememberWhenItWasRemoved() {
    var hub = hub();
    var at = Instant.parse("2026-12-11T10:00:00Z");

    hub.remove(at);

    assertThat(hub.getRemovedAt()).isEqualTo(at);
  }
}
