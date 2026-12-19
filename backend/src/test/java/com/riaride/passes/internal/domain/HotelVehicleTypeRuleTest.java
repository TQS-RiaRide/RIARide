package com.riaride.passes.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.VehicleType;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): per-hotel allowed vehicle types rule (RIA-3823, BR14).
class HotelVehicleTypeRuleTest {

  private static final UUID HOTEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

  @Requirement("RIA-3823")
  @Test
  void shouldCreateRuleWithAtLeastOneAllowedType() {
    var rule = HotelVehicleTypeRule.create(HOTEL, Set.of(VehicleType.E_BIKE), NOW);

    assertThat(rule.getHotelId()).isEqualTo(HOTEL);
    assertThat(rule.getAllowedTypes()).containsExactly(VehicleType.E_BIKE);
    assertThat(rule.allows(VehicleType.E_BIKE)).isTrue();
    assertThat(rule.allows(VehicleType.E_SCOOTER)).isFalse();
    assertThat(rule.allows(null)).isFalse();
    assertThat(rule.getUpdatedAt()).isEqualTo(NOW);
    assertThat(rule.isNew()).isTrue();
  }

  @Requirement("RIA-3823")
  @Test
  void shouldRejectEmptyOrNullAllowedTypes() {
    assertThatThrownBy(() -> HotelVehicleTypeRule.create(HOTEL, Set.of(), NOW))
        .isInstanceOf(InvalidUsageRuleException.class);
    assertThatThrownBy(() -> HotelVehicleTypeRule.create(HOTEL, null, NOW))
        .isInstanceOf(InvalidUsageRuleException.class);
    var withNull = new HashSet<VehicleType>();
    withNull.add(null);
    assertThatThrownBy(() -> HotelVehicleTypeRule.create(HOTEL, withNull, NOW))
        .isInstanceOf(InvalidUsageRuleException.class);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldUpdateAllowedTypes() {
    var rule = HotelVehicleTypeRule.create(HOTEL, Set.of(VehicleType.E_BIKE), NOW);
    var later = NOW.plusSeconds(60);

    rule.update(EnumSet.of(VehicleType.E_SCOOTER), later);

    assertThat(rule.getAllowedTypes()).containsExactly(VehicleType.E_SCOOTER);
    assertThat(rule.allows(VehicleType.E_BIKE)).isFalse();
    assertThat(rule.allows(VehicleType.E_SCOOTER)).isTrue();
    assertThat(rule.getUpdatedAt()).isEqualTo(later);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldRejectInvalidUpdateAndKeepPreviousTypes() {
    var rule = HotelVehicleTypeRule.create(HOTEL, Set.of(VehicleType.E_BIKE), NOW);

    assertThatThrownBy(() -> rule.update(Collections.emptySet(), NOW.plusSeconds(60)))
        .isInstanceOf(InvalidUsageRuleException.class);
    assertThat(rule.getAllowedTypes()).containsExactly(VehicleType.E_BIKE);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldRejectNullHotelIdOrTimestamp() {
    assertThatThrownBy(() -> HotelVehicleTypeRule.create(null, Set.of(VehicleType.E_BIKE), NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> HotelVehicleTypeRule.create(HOTEL, Set.of(VehicleType.E_BIKE), null))
        .isInstanceOf(IllegalArgumentException.class);
    var rule = HotelVehicleTypeRule.create(HOTEL, Set.of(VehicleType.E_BIKE), NOW);
    assertThatThrownBy(() -> rule.update(Set.of(VehicleType.E_SCOOTER), null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
